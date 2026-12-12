"""Resolve the assigned case simulator for its generated test plan before XCTest deploys."""
import json
import os
import subprocess
import time


SIMCTL_TIMEOUT_SECONDS = 45
XCODEBUILD_TIMEOUT_SECONDS = 120


def eligible_destination(inventory, udid):
    eligible = False
    for line in inventory.splitlines():
        line = line.strip()
        if line.endswith(":"):
            eligible = line.startswith(("Available destinations for ", "Destinations compatible with "))
        elif eligible and line.startswith("{") and line.endswith("}"):
            attributes = line[1:-1].partition(", name:")[0]
            fields = dict(field.strip().split(":", 1) for field in attributes.split(",") if ":" in field)
            if fields.get("platform", "").strip() == "iOS Simulator" and fields.get("id", "").strip() == udid:
                return True
    return False


def wait_for_destination(udid, plan, directory, deadline):
    simctl = ["xcrun", "simctl", "list", "devices", udid, "-j"]
    xcode = ["xcodebuild", "-xctestrun", str(plan), "-destination", f"platform=iOS Simulator,id={udid}",
             "-showdestinations", "test-without-building"]
    # showdestinations emits human-readable sections even with -json.
    env = {**os.environ, "LC_ALL": "C"}
    with (directory / "destination.jsonl").open("x") as log:
        def capture(args, limit):
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                return None
            try:
                result = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                        text=True, timeout=min(limit, remaining), env=env)
                code, output = result.returncode, result.stdout
            except subprocess.TimeoutExpired as failure:
                raw = failure.stdout
                if isinstance(raw, bytes):
                    output = raw.decode(errors="replace")
                else:
                    output = raw or ""
                code = None
            print(json.dumps({"command": args, "time": time.time(), "exit": code, "output": output}), file=log, flush=True)
            return output if code == 0 else None

        while time.monotonic() < deadline:
            inventory = capture(simctl, SIMCTL_TIMEOUT_SECONDS)
            destinations = capture(xcode, XCODEBUILD_TIMEOUT_SECONDS)
            if inventory and destinations:
                booted = any(device["udid"] == udid and device["state"] == "Booted" and device["isAvailable"]
                             for devices in json.loads(inventory)["devices"].values() for device in devices)
                if booted and eligible_destination(destinations, udid):
                    return
            time.sleep(min(2, max(0, deadline - time.monotonic())))
    raise RuntimeError(f"Unresolved XCTest destination {udid} for {plan.name}; see destination.jsonl")
