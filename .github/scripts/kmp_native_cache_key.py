#!/usr/bin/env python3
"""Compute the CI cache key before Gradle resolves the Native toolchain."""

import os
from pathlib import Path
import re
import subprocess
import tomllib

XCODE_BUILD_RE = re.compile(r"^[A-Za-z0-9]+$")


def read_xcode_build() -> str:
    output = subprocess.check_output(["xcodebuild", "-version"], text=True)
    for line in output.splitlines():
        match = re.match(r"^Build version\s+(\S+)\s*$", line.strip())
        if match:
            token = match.group(1)
            if not XCODE_BUILD_RE.fullmatch(token):
                raise ValueError(f"invalid Xcode build token: {token!r}")
            return token
    raise ValueError("missing Xcode Build version in xcodebuild -version output")


def cache_key(
    gradle_dir: Path,
    runner_os: str,
    xcode_build: str | None = None,
) -> tuple[str, str, str]:
    if runner_os not in {"Linux", "macOS", "Windows"}:
        raise ValueError(f"invalid RUNNER_OS: {runner_os!r}")
    with (gradle_dir / "libs.versions.toml").open("rb") as catalog:
        version = tomllib.load(catalog)["versions"]["kotlin"]
    if not isinstance(version, str) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9.+-]*", version):
        raise ValueError("expected one pinned Kotlin version in libs.versions.toml")
    targets = (gradle_dir / "kmp-native-targets.txt").read_text(encoding="utf-8").splitlines()
    targets = [name.strip() for name in targets if name.strip()]
    if not targets or len(set(targets)) != len(targets):
        raise ValueError("kmp-native-targets.txt must contain a nonempty, unique target list")
    if any(not re.fullmatch(r"[a-z][A-Za-z0-9]*", target) for target in targets):
        raise ValueError("kmp-native-targets.txt contains an invalid target identifier")

    kotlin_prefix = f"konan-{runner_os}-kotlin-{version}-"
    if runner_os == "macOS":
        if not isinstance(xcode_build, str) or not XCODE_BUILD_RE.fullmatch(xcode_build):
            raise ValueError(f"invalid or missing Xcode build token for macOS: {xcode_build!r}")
        prefix = f"{kotlin_prefix}xcode-{xcode_build}-"
    else:
        prefix = kotlin_prefix
    return prefix + "-".join(sorted(targets)), prefix, kotlin_prefix


def main() -> None:
    try:
        runner_os = os.environ["RUNNER_OS"]
        xcode_build = read_xcode_build() if runner_os == "macOS" else None
        key, prefix, kotlin_prefix = cache_key(Path("gradle"), runner_os, xcode_build=xcode_build)
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            output.write(f"key={key}\nprefix={prefix}\nkotlin_prefix={kotlin_prefix}\n")
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"Cannot compute Kotlin/Native cache key: {error}") from error
    print(f"key={key}")


if __name__ == "__main__":
    main()
