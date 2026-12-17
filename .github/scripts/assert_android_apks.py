"""Check the merged debug manifests shipped in the phone and watch APKs."""

import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[2]
ANDROID = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "io.github.stslex.workeeper"
CAMERA = "android.hardware.camera"
WATCH = "android.hardware.type.watch"


def check_manifest(manifest, package, *, watch=False):
    if manifest.tag != "manifest" or manifest.get("package") != package:
        raise ValueError(f"expected {package}, got {manifest.get('package')}")
    features = [(node.get(ANDROID + "name", ""), node.get(ANDROID + "required", "true"))
                for node in manifest.findall("uses-feature")]
    if [required for name, required in features if name == WATCH] != (["true"] if watch else []):
        raise ValueError(f"unexpected watch feature for watch={watch}")
    if not watch:
        # CAMERA permission can imply a hardware requirement without an explicit opt-out.
        if (CAMERA, "false") not in features or any(
            required != "false" for name, required in features
            if name == CAMERA or name.startswith(CAMERA + ".")
        ):
            raise ValueError("the phone must declare camera hardware optional")


def main():
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    analyzer = sdk / "cmdline-tools/latest/bin/apkanalyzer"
    for artifact, package, watch in (
        ("dev/build/outputs/apk/debug/dev-debug.apk", PACKAGE + ".dev", False),
        ("wear/build/outputs/apk/dev/debug/wear-dev-debug.apk", PACKAGE + ".dev", True),
        ("store/build/outputs/apk/debug/store-debug.apk", PACKAGE, False),
    ):
        apk = ROOT / "app" / artifact
        xml = subprocess.check_output([analyzer, "manifest", "print", apk])
        check_manifest(ET.fromstring(xml), package, watch=watch)
        print(f"{apk.name} verified for {package}")


if __name__ == "__main__":
    main()
