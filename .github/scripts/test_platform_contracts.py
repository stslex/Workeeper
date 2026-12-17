"""Negative controls for Android artifacts and the deliberately empty iOS telemetry sinks."""

from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

from assert_android_apks import ANDROID, CAMERA, WATCH, check_manifest


class AndroidArtifactTest(unittest.TestCase):
    def setUp(self):
        self.package = "io.github.stslex.workeeper.dev"
        self.phone = ET.Element("manifest", package=self.package)
        self.camera = ET.SubElement(self.phone, "uses-feature", {
            ANDROID + "name": CAMERA,
            ANDROID + "required": "false",
        })
        self.watch = ET.Element("manifest", package=self.package)
        ET.SubElement(self.watch, "uses-feature", {ANDROID + "name": WATCH})

    def test_rejects_mismatched_application_and_swapped_roles(self):
        check_manifest(self.phone, self.package)
        check_manifest(self.watch, self.package, watch=True)
        for manifest, watch in ((self.phone, True), (self.watch, False)):
            with self.assertRaises(ValueError):
                check_manifest(manifest, self.package, watch=watch)
        watch_feature = self.watch.find("uses-feature")
        watch_feature.set(ANDROID + "required", "false")
        with self.assertRaises(ValueError):
            check_manifest(self.watch, self.package, watch=True)
        watch_feature.set(ANDROID + "required", "true")
        self.watch.set("package", "io.github.stslex.workeeper")
        with self.assertRaises(ValueError):
            check_manifest(self.watch, self.package, watch=True)

    def test_requires_an_explicit_opt_out_and_rejects_required_camera_features(self):
        for value in ("true", None):
            if value is None:
                del self.camera.attrib[ANDROID + "required"]
            else:
                self.camera.set(ANDROID + "required", value)
            with self.assertRaises(ValueError):
                check_manifest(self.phone, self.package)
        self.phone.remove(self.camera)
        with self.assertRaises(ValueError):
            check_manifest(self.phone, self.package)
        self.camera.set(ANDROID + "required", "false")
        self.phone.append(self.camera)
        ET.SubElement(self.phone, "uses-feature", {ANDROID + "name": CAMERA + ".front"})
        with self.assertRaises(ValueError):
            check_manifest(self.phone, self.package)


class IosTelemetryTest(unittest.TestCase):
    # No injectable transport exists here. A payload probe alone cannot detect
    # a sink that forwards only the event name. Restrict the entire actual object
    # to simple Unit expressions, including any new overloads or initializers.
    def test_ios_holders_have_no_executable_sink(self):
        root = Path(__file__).resolve().parents[2] / "core/core/src/iosMain/kotlin"
        package = "io.github.stslex.workeeper.core.core.logger"
        method = r"actual\s+fun\s+\w+\s*\([\w:,\s]*\)\s*=\s*Unit\s*"
        for name in ("FirebaseAnalyticsHolder", "FirebaseCrashlyticsHolder"):
            with self.subTest(holder=name):
                source = (root / package.replace(".", "/") / f"{name}.kt").read_text()
                declarations = re.sub(r"/\*.*?\*/|//[^\n]*", "", source, flags=re.DOTALL)
                pattern = (rf"\s*package\s+{re.escape(package)}\s+"
                           rf"actual\s+object\s+{name}\s*\{{\s*(?:{method})+\}}\s*")
                self.assertIsNotNone(re.fullmatch(pattern, declarations),
                                     f"{name} must remain a no-op until an iOS sink is specified")
