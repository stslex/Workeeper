"""Validate installed-app XCTest evidence."""
import re

HOST = "WorkeeperTests/HostWindowTests/testSharedRootIsAttachedToKeyWindow"
PERSISTENCE = "WorkeeperUITests/TrainingPersistenceTests/testTemplateSurvivesProcessRelaunch"
PHOTO = "WorkeeperUITests/WorkeeperMediaUITests/testPickedImageSurvivesRelaunchInPreviewAndViewer"
RECOVERY = "WorkeeperUITests/TrainingPersistenceTests/testStartupOpensExpectedSurface"
REQUIRED = {
    HOST,
    PERSISTENCE,
    PHOTO,
    RECOVERY,
    "WorkeeperUITests/WorkeeperMediaUITests/testDeniedCameraCanOpenAppSettings",
    "WorkeeperUITests/WorkeeperMediaUITests/testSettingsHandsPrivacyLinkToSafari",
    "WorkeeperTests/HostWindowTests/testInstalledSharedAndFeatureResources",
    "WorkeeperTests/HostWindowTests/testImageReplacementAndSandboxRelocation",
    "WorkeeperTests/HostWindowTests/testUnavailableCameraAndRetiredPresenterFinishOnce",
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def cases(nodes):
    for node in nodes:
        if node["nodeType"] == "Test Case":
            prefix = "test://com.apple.xcode/Workeeper/"
            identity = node["nodeIdentifierURL"]
            require(identity.startswith(prefix), "test belongs to another product")
            yield identity[len(prefix):], node["result"]
        yield from cases(node.get("children", []))


def validate(summary, hierarchy, device, required=REQUIRED):
    configs = summary["devicesAndConfigurations"]
    require(len(configs) == 1 and hierarchy["devices"] == [configs[0]["device"]], "unexpected test destinations")
    actual = configs[0]["device"]
    require(
        actual["deviceId"] == device and actual["architecture"] == "arm64" and actual["platform"] == "iOS Simulator",
        "wrong app simulator",
    )
    observed = list(cases(hierarchy["testNodes"]))
    require(len(dict(observed)) == len(observed) == summary["totalTestCount"], "XCTest count/identity mismatch")
    require(summary["skippedTests"] == summary["expectedFailures"] == 0, "skipped or expected failures")
    require(
        summary["result"] == "Passed"
        and summary["failedTests"] == 0
        and len(observed) == summary["passedTests"]
        and required <= dict(observed).keys()
        and all(result == "Passed" for _, result in observed),
        "installed suite did not pass all identities",
    )
    return dict(observed)


def validate_embed(log):
    require(
        "Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode -PciVerification=true --build-cache --console=plain"
        in log,
        "wrong Xcode Gradle invocation",
    )
    for task in (
        "linkDebugFrameworkIosSimulatorArm64",
        "assembleDebugAppleFrameworkForXcodeIosSimulatorArm64",
        "syncComposeResourcesForIos",
    ):
        require(
            re.search(r"^> Task :app:ios:" + task + r"(?: (?:UP-TO-DATE|FROM-CACHE))?$", log, re.MULTILINE),
            f"missing framework or resources task: {task}",
        )
    require(re.search(r"^BUILD SUCCESSFUL\b", log, re.MULTILINE), "Gradle embed build did not succeed")
    summaries = re.findall(r"^(\d+ actionable tasks: [^\n]+)$", log, re.MULTILINE)
    require(len(summaries) == 1, "missing or ambiguous Gradle summary")
    return summaries[0]
