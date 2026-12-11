// SPDX-License-Identifier: GPL-3.0-only
import XCTest

@MainActor
class WorkeeperUITestCase: XCTestCase {
    let app = XCUIApplication()

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any)[identifier].firstMatch
    }

    @discardableResult
    func ready(_ element: XCUIElement, _ message: String, file: StaticString = #filePath,
                       line: UInt = #line) -> XCUIElement {
        if !element.waitForExistence(timeout: 15) {
            XCTFail(message + "\n" + app.debugDescription, file: file, line: line)
        }
        return element
    }

    func tap(_ identifier: String) {
        ready(element(identifier), "Missing " + identifier).tap()
    }

    func enter(_ text: String, in identifier: String) {
        tap(identifier)
        app.typeText(text)
        if app.keyboards.firstMatch.exists { app.typeText("\n") }
    }

    private func waitForEditor(_ message: String, until condition: @escaping () -> Bool) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in condition() }, object: nil)
        if XCTWaiter.wait(for: [expectation], timeout: 15) == .completed { return true }
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = message
        screenshot.lifetime = .keepAlways
        add(screenshot)
        XCTFail(message + "\n" + app.debugDescription)
        return false
    }

    func enterExerciseName(_ name: String) {
        let field = ready(element("ExerciseEditNameField"), "Exercise editor did not open")
        let keyboard = app.keyboards.firstMatch
        let introduction = app.otherElements["UIContinuousPathIntroductionView"]
        let continueButton = introduction.buttons["Continue"]
        let returnKey = keyboard.buttons.matching(NSPredicate(
            format: "label IN[c] %@ OR identifier IN[c] %@", ["Done", "Return"], ["Done", "Return"])).firstMatch

        func keyboardReady() -> Bool {
            !introduction.exists && returnKey.exists && returnKey.isHittable
        }
        func canContinue() -> Bool { continueButton.exists && continueButton.isHittable }
        func dismissIntroduction() -> Bool {
            continueButton.tap()
            return waitForEditor("Keyboard unavailable after Continue", until: keyboardReady)
        }

        field.tap()
        guard waitForEditor("Exercise keyboard did not open", until: { canContinue() || keyboardReady() }) else { return }
        if canContinue() && !dismissIntroduction() { return }
        field.typeText(name)
        guard waitForEditor("Exercise name did not reach the field", until: {
            field.value as? String == name || canContinue()
        }) else { return }
        if canContinue() {
            guard dismissIntroduction() else { return }
            if field.value as? String != name {
                // A first-use tutorial can interrupt an in-flight key sequence.
                field.typeKey("a", modifierFlags: .command)
                field.typeText(name)
            }
        }
        guard waitForEditor("Exercise field value differs from the typed name", until: {
            field.value as? String == name
        }) else { return }
        returnKey.tap()
        XCTAssertTrue(keyboard.waitForNonExistence(timeout: 15), "Exercise keyboard still covers the editor")
    }

    func tapExerciseSave() {
        let save = element("ExerciseEditSaveButton")
        guard waitForEditor("Exercise Save is not hittable", until: { save.exists && save.isHittable }) else { return }
        save.tap()
    }

    func saveNewExercise(named name: String) {
        enterExerciseName(name)
        tapExerciseSave()
    }

    func exerciseRows(named name: String) -> XCUIElementQuery {
        app.descendants(matching: .any).matching(NSPredicate(
            format: "identifier BEGINSWITH %@ AND label == %@", "AllExercisesItemName_", name))
    }

}

@MainActor
final class TrainingPersistenceTests: WorkeeperUITestCase {
    private func trainings() {
        tap("BottomAppBarItem_TRAININGS")
        ready(element("AllTrainingsFab"), "Trainings did not open")
    }

    private func rows(_ name: String) -> XCUIElementQuery {
        app.descendants(matching: .any).matching(NSPredicate(
            format: "identifier BEGINSWITH %@ AND label == %@", "AllTrainingsItemName_", name))
    }

    func testStartupOpensExpectedSurface() {
        app.launch()
        if ProcessInfo.processInfo.environment["EXPECTED_RECOVERY"] == "YES" {
            ready(app.staticTexts["Workeeper recovery"], "Unsupported database did not open recovery")
            ready(app.buttons["Retry"], "Recovery is missing Retry").tap()
            ready(app.staticTexts["Retry failed. Your workouts are still on this device."], "Recovery retry did not finish safely")
            XCTAssertFalse(element("HomeGraph").exists)
        } else {
            ready(element("HomeGraph"), "Healthy database did not reach Home")
            ready(app.staticTexts["Ready when you are"], "Home feature string missing")
            XCTAssertEqual(element("BottomAppBarItem_TRAININGS").label, "Trainings")
        }
    }

    func testTemplateSurvivesProcessRelaunch() {
        let suffix = String(UUID().uuidString.prefix(8))
        let template = "Training " + suffix
        let exercise = "Exercise " + suffix
        app.launch()
        ready(element("HomeGraph"), "Shared Home missing")
        trainings()
        XCTAssertEqual(rows(template).count, 0)
        tap("BottomAppBarItem_EXERCISES")
        tap("AllExercisesFab")
        saveNewExercise(named: exercise)
        ready(exerciseRows(named: exercise).firstMatch, "Created exercise missing from Exercises")
        XCTAssertEqual(exerciseRows(named: exercise).count, 1)
        trainings()
        tap("AllTrainingsFab")
        enter(template, in: "TrainingEditNameField")
        tap("TrainingEditAddExerciseButton")
        ready(app.staticTexts[exercise].firstMatch, "Created exercise missing from picker").tap()
        tap("ExercisePickerConfirm")
        tap("TrainingEditSaveButton")
        ready(rows(template).firstMatch, "Initial template save missing from Trainings")
        XCTAssertEqual(rows(template).count, 1)
        XCTContext.runActivity(named: "Initial unique template row saved") { _ in }
        app.terminate()
        XCTAssertTrue(app.wait(for: .notRunning, timeout: 15))
        app.launch()
        ready(element("HomeGraph"), "Shared Home missing after relaunch")
        trainings()
        ready(rows(template).firstMatch, "Post-relaunch template missing from Trainings")
        XCTAssertEqual(rows(template).count, 1)
        rows(template).element.tap()
        ready(app.staticTexts[exercise].firstMatch, "Saved exercise missing from reopened template")
    }
}

@MainActor
final class WorkeeperMediaUITests: WorkeeperUITestCase {
    func testDeniedCameraCanOpenAppSettings() {
        app.launch()
        tap("BottomAppBarItem_EXERCISES")
        tap("AllExercisesFab")
        tap("ExerciseDescriptionImage")
        tap("ExerciseImageSourceCamera")
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let deny = system.alerts.buttons.matching(NSPredicate(format: "label IN %@", ["Don’t Allow", "Don't Allow"])).firstMatch
        if deny.waitForExistence(timeout: 5) { deny.tap() }
        ready(app.staticTexts["Camera permission denied"], "Camera denial missing")
        ready(app.buttons["Open settings"].firstMatch, "App Settings action missing").tap()
        XCTAssertTrue(XCUIApplication(bundleIdentifier: "com.apple.Preferences").wait(for: .runningForeground, timeout: 10))
    }

    func testSettingsHandsPrivacyLinkToSafari() {
        app.launch()
        tap("HomeSettingsButton")
        let privacy = app.staticTexts["Privacy Policy"].firstMatch
        for _ in 0..<4 {
            if privacy.exists && privacy.isHittable { break }
            app.swipeUp()
        }
        ready(privacy, "Privacy policy link missing").tap()
        XCTAssertTrue(XCUIApplication(bundleIdentifier: "com.apple.mobilesafari").wait(for: .runningForeground, timeout: 10))
    }

    func testPickedImageSurvivesRelaunchInPreviewAndViewer() async throws {
        let exercise = "Photo " + String(UUID().uuidString.prefix(8))
        app.launch()
        ready(element("HomeGraph"), "Shared Home missing")
        tap("BottomAppBarItem_EXERCISES")
        tap("AllExercisesFab")
        enterExerciseName(exercise)
        tap("ExerciseDescriptionImage")
        tap("ExerciseImageSourceGallery")
        let photos = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Photos")).firstMatch
        ready(photos, "System photo picker did not expose Photos")
        let cancel = app.buttons.matching(NSPredicate(format: "identifier == %@", "Cancel")).firstMatch
        ready(cancel, "System photo picker missing").tap()
        tap("ExerciseDescriptionImage")
        tap("ExerciseImageSourceGallery")
        let photo = app.images.matching(identifier: "PXGGridLayout-Info").firstMatch
        ready(photo, "Fixture photo missing from system picker")
        photo.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        let preview = app.buttons.matching(identifier: "ExerciseDescriptionImage")
            .matching(NSPredicate(format: "label == %@", "Attached exercise photo")).firstMatch
        try await assertPhoto(preview)
        tapExerciseSave()
        ready(app.staticTexts[exercise].firstMatch, "Saved exercise missing")
        app.terminate()
        XCTAssertTrue(app.wait(for: .notRunning, timeout: 15))
        app.launch()
        ready(element("HomeGraph"), "Shared Home missing after relaunch")
        tap("BottomAppBarItem_EXERCISES")
        ready(app.staticTexts[exercise].firstMatch, "Saved exercise missing on relaunch").tap()
        try await assertPhoto(preview)
        tap("ExerciseDescriptionImage")
        let fullSize = ready(element("ImageViewerImage"), "Full-size exercise image missing")
        XCTAssertEqual(fullSize.label, "Exercise image, full size")
        try await assertPhoto(fullSize)
    }

    private func assertPhoto(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) async throws {
        ready(element, "Photo region missing", file: file, line: line)
        let clock = ContinuousClock()
        let deadline = clock.now + .seconds(12)
        var crop: XCUIScreenshot
        repeat {
            crop = element.screenshot()
            if let image = crop.image.cgImage, showsFixtureColors(image) { return }
            try await clock.sleep(until: min(deadline, clock.now + .milliseconds(200)))
        } while clock.now < deadline

        let attachment = XCTAttachment(screenshot: crop)
        attachment.name = "Last photo pixel sample"
        attachment.lifetime = .keepAlways
        add(attachment)
        XCTFail("Expected red left and blue right in the loaded image\n" + app.debugDescription, file: file, line: line)
    }

    private func showsFixtureColors(_ image: CGImage) -> Bool {
        var rgba = [UInt8](repeating: 0, count: 16 * 16 * 4)
        let drawn = rgba.withUnsafeMutableBytes { bytes in
            guard let context = CGContext(data: bytes.baseAddress, width: 16, height: 16, bitsPerComponent: 8,
                                          bytesPerRow: 64, space: CGColorSpaceCreateDeviceRGB(),
                                          bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: 16, height: 16))
            return true
        }
        guard drawn else { return false }
        let left = (8 * 16 + 4) * 4
        let right = (8 * 16 + 11) * 4
        return rgba[left] > 180 && rgba[left + 2] < 70 && rgba[right] < 70 && rgba[right + 2] > 180
    }
}
