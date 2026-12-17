// SPDX-License-Identifier: GPL-3.0-only
#if WORKKEEPER_REPLACEMENT_FIXTURE
import XCTest

@MainActor
final class ReplacementRowsTests: WorkeeperUITestCase {
    private func rows(_ name: String) -> XCUIElementQuery {
        app.descendants(matching: .any).matching(NSPredicate(
            format: "identifier BEGINSWITH %@ AND label == %@", "AllTrainingsItemName_", name))
    }

    @discardableResult
    private func signalCheckpoint(_ stage: String) throws -> (URL, String) {
        let token = try XCTUnwrap(ProcessInfo.processInfo.environment["PHASE_NINE_CASE"])
        let directory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("PhaseNine-" + token, isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try token.write(to: directory.appendingPathComponent(stage + ".ready"), atomically: true, encoding: .utf8)
        return (directory, token)
    }

    private func checkpoint(_ stage: String) throws {
        let (directory, token) = try signalCheckpoint(stage)
        let reply = directory.appendingPathComponent(stage + ".continue")
        let released = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            (try? String(contentsOf: reply, encoding: .utf8)) == token
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [released], timeout: 180), .completed, "Missing runner checkpoint " + stage)
    }

    private func launchFixture() throws {
        try signalCheckpoint("runner-started")
        for key in ["PHASE_NINE_POINT", "PHASE_NINE_CASE", "PHASE_NINE_NONCE", "PHASE_NINE_SOURCE"] {
            app.launchEnvironment[key] = try XCTUnwrap(ProcessInfo.processInfo.environment[key])
        }
        app.launch()
        try checkpoint("deployed")
    }

    private func relaunch(_ stage: String) throws {
        app.terminate()
        XCTAssertTrue(app.wait(for: .notRunning, timeout: 15))
        try checkpoint(stage)
    }

    private func acknowledgeTerminal(_ title: String, file: StaticString = #filePath, line: UInt = #line) {
        let terminal = ready(app.staticTexts[title], "Missing " + title, file: file, line: line)
        let window = app.windows.containing(.staticText, identifier: title).element
        let ok = window.buttons["OK"]
        for attempt in 0..<2 {
            guard ok.wait(for: \.isHittable, toEqual: true, timeout: 15) else { break }
            let frame = ok.frame
            let previous = window.value as? String
            ok.tap()
            if terminal.waitForNonExistence(timeout: 15) { return }

            // A delivered tap that leaves the dialog up must fail on the first attempt.
            guard attempt == 0, window.exists, let receipt = window.value as? String, receipt != previous else { break }
            let fields = receipt.split(separator: " ")
            guard fields.count == 4, fields[0] == "cancelled", let x = Double(fields[2]), let y = Double(fields[3]),
                  frame.contains(CGPoint(x: x, y: y)) else { break }
            XCTContext.runActivity(named: "Retry OK after UIKit cancelled the touch: " + receipt) { _ in }
        }
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "Restore terminal after acknowledgement"
        screenshot.lifetime = .keepAlways
        add(screenshot)
        XCTFail(title + " did not dismiss after OK\n" + app.debugDescription, file: file, line: line)
    }

    func testWarmSwapShowsOnlyIncomingRows() throws {
        let nonce = try XCTUnwrap(ProcessInfo.processInfo.environment["PHASE_NINE_NONCE"])
        try launchFixture()
        XCTAssertTrue(app.windows["PhaseNineServing-" + nonce].waitForExistence(timeout: 90),
                      "Fixture did not complete its warm transaction")
        acknowledgeTerminal("Restore complete")
        ready(element("HomeGraph"), "Warm replacement did not admit Home")
        tap("BottomAppBarItem_TRAININGS")
        ready(rows("B training " + nonce).firstMatch, "Warm generation did not show the incoming training")
        XCTAssertEqual(rows("A training " + nonce).count, 0)
        XCTAssertEqual(rows("Late A training " + nonce).count, 0)
        rows("B training " + nonce).firstMatch.tap()
        ready(app.staticTexts["B exercise " + nonce].firstMatch, "Warm generation did not show the incoming exercise")
        XCTAssertFalse(app.staticTexts["A exercise " + nonce].firstMatch.exists)
    }

    func testNormalLaunchRecoversExactTrainingAndExercise() throws {
        let settings = ProcessInfo.processInfo.environment
        let expected = try XCTUnwrap(settings["EXPECTED_DATASET"])
        let nonce = try XCTUnwrap(settings["PHASE_NINE_NONCE"])
        let other = expected == "A" ? "B" : "A"
        let terminal = expected == "A" ? "Restore failed" : "Restore complete"
        XCTAssertTrue(["A", "B"].contains(expected))
        try launchFixture()
        ready(app.staticTexts[terminal], "Terminal not shown before process exit")
        try relaunch("before-acknowledgement")
        acknowledgeTerminal(terminal)
        ready(element("HomeGraph"), "Recovered installation did not admit Home")
        tap("BottomAppBarItem_TRAININGS")
        ready(element("AllTrainingsFab"), "Recovered Trainings did not open")
        let label = expected + " training " + nonce
        ready(rows(label).firstMatch, "Expected recovered training row missing")
        XCTAssertEqual(rows(label).count, 1)
        XCTAssertEqual(rows(other + " training " + nonce).count, 0)
        XCTAssertEqual(rows("P training " + nonce).count, 0)
        XCTAssertEqual(rows("Late A training " + nonce).count, expected == "A" ? 1 : 0)
        rows(label).element.tap()
        ready(app.staticTexts[expected + " exercise " + nonce].firstMatch, "Expected linked recovered exercise missing")
        XCTAssertFalse(app.staticTexts[other + " exercise " + nonce].firstMatch.exists)
        try relaunch("post-acknowledgement")
        ready(element("HomeGraph"), "Post-recovery Home missing")
        XCTAssertFalse(app.staticTexts[terminal].exists)
        tap("BottomAppBarItem_EXERCISES")
        tap("AllExercisesFab")
        let fresh = "After recovery " + nonce
        saveNewExercise(named: fresh)
        let savedRows = exerciseRows(named: fresh)
        ready(savedRows.firstMatch, "Post-recovery write was not acknowledged")
        XCTAssertEqual(savedRows.count, 1)
        try relaunch("post-write")
        ready(element("HomeGraph"), "Post-write Home missing")
        XCTAssertFalse(app.staticTexts[terminal].exists)
        tap("BottomAppBarItem_EXERCISES")
        ready(savedRows.firstMatch, "Post-recovery write disappeared on relaunch")
        XCTAssertEqual(savedRows.count, 1)
    }
}
#endif
