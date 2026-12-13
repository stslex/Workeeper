// The Xcode runner enables this condition only for the dedicated simulator build.
#if WORKKEEPER_REPLACEMENT_FIXTURE && targetEnvironment(simulator)
import UIKit
import WorkeeperKit

final class ReplacementFixtureWindow: UIWindow {
    override func sendEvent(_ event: UIEvent) {
        super.sendEvent(event)
        guard event.type == .touches,
              let touch = event.touches(for: self)?.first(where: { $0.phase == .cancelled && $0.type == .direct })
        else { return }
        let point = convert(touch.location(in: self), to: screen.coordinateSpace)
        accessibilityValue = "cancelled \(touch.timestamp) \(point.x) \(point.y)"
    }
}

final class ReplacementFixtureInstallation {
    private let bundle = Bundle.main.bundleIdentifier!
    private let data = URL(fileURLWithPath: NSHomeDirectory(), isDirectory: true)
    private var receipts: URL { data.appendingPathComponent("Library/Caches/PhaseNine", isDirectory: true) }
    private var manifest: URL { receipts.appendingPathComponent("installation.json") }
    private let environment = ProcessInfo.processInfo.environment
    private let launch = UUID().uuidString.lowercased()
    private var nonce = ""
    private var caseNonce = ""
    private var source = ""
    private var fixture: PhaseNineFixture?

    func makeHost(media: AppleMedia) -> WorkeeperHost {
        do {
            let point = environment["PHASE_NINE_POINT"]
            if let point {
                guard ["Prepared", "Renamed", "Committed", "Delivered", "Warm"].contains(point),
                      let requestedNonce = environment["PHASE_NINE_NONCE"], UUID(uuidString: requestedNonce) != nil,
                      let requestedCase = environment["PHASE_NINE_CASE"], UUID(uuidString: requestedCase) != nil,
                      let tree = environment["PHASE_NINE_SOURCE"], tree.count == 40,
                      !FileManager.default.fileExists(atPath: manifest.path) else { throw FixtureError.invalid }
                nonce = requestedNonce
                caseNonce = requestedCase
                source = tree
                try FileManager.default.createDirectory(at: receipts, withIntermediateDirectories: true)
                try write(["nonce": nonce, "case_nonce": caseNonce, "source_tree": source], to: manifest)
                let driver = makeDriver(media: media, point: point)
                record(barrier: "Launch", owner: "", prior: "", phase: "Fixture")
                Task { @MainActor in
                    let release = receipts.appendingPathComponent("start-" + caseNonce)
                    for _ in 0..<1200 {
                        if (try? String(contentsOf: release, encoding: .utf8)) == launch {
                            driver.start()
                            return
                        }
                        try await Task.sleep(nanoseconds: 100_000_000)
                    }
                    record(barrier: "Error", owner: "", prior: "", phase: "Deployment handshake timed out")
                }
                return driver.host
            }
            if FileManager.default.fileExists(atPath: manifest.path) {
                guard let stored = try JSONSerialization.jsonObject(with: Data(contentsOf: manifest)) as? [String: String],
                      let token = stored["nonce"], let recordedCase = stored["case_nonce"],
                      let revision = stored["source_tree"] else { throw FixtureError.invalid }
                nonce = token
                caseNonce = recordedCase
                source = revision
                record(barrier: "Launch", owner: "", prior: "", phase: "Normal")
                let driver = makeDriver(media: media, point: "Observe")
                driver.start()
                return driver.host
            }
            return WorkeeperHost(media: media)
        } catch {
            fatalError("Invalid isolated fixture installation: \(error)")
        }
    }

    private func makeDriver(media: AppleMedia, point: String) -> PhaseNineFixture {
        let driver = PhaseNineFixture(media: media, barrierName: point, nonce: nonce) { [self] barrier, owner, prior, phase in
            record(barrier: barrier, owner: owner, prior: prior, phase: phase)
        }
        fixture = driver
        return driver
    }

    private enum FixtureError: Error { case invalid }

    private func write(_ json: [String: Any], to url: URL) throws {
        try JSONSerialization.data(withJSONObject: json, options: [.sortedKeys]).write(to: url, options: .atomic)
    }

    private func record(barrier: String, owner: String, prior: String, phase: String) {
        if barrier == "Serving" {
            let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
            (scene?.delegate as? SceneDelegate)?.window?.accessibilityIdentifier = "PhaseNineServing-" + nonce
        }
        let receipt = UUID().uuidString.lowercased()
        let record: [String: Any] = [
            "barrier": barrier, "owner": owner, "prior_undo": prior, "phase": phase,
            "nonce": nonce, "case_nonce": caseNonce, "source_tree": source, "receipt": receipt, "launch": launch,
            "pid": ProcessInfo.processInfo.processIdentifier, "bundle": bundle, "container": data.path,
            "udid": environment["SIMULATOR_UDID"] ?? ""
        ]
        let file = environment["PHASE_NINE_POINT"] != nil && barrier != "Launch" ? barrier : "\(launch)-\(barrier)"
        do {
            try write(record, to: receipts.appendingPathComponent(file + ".json"))
        } catch {
            fatalError("Cannot persist fixture observation: \(error)")
        }
    }
}
#endif
