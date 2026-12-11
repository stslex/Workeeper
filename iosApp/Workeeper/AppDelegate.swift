// SPDX-License-Identifier: GPL-3.0-only
import UIKit
import WorkeeperKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    let media = AppleMedia()
    #if WORKKEEPER_REPLACEMENT_FIXTURE && targetEnvironment(simulator)
    private let installation = ReplacementFixtureInstallation()
    lazy var host = installation.makeHost(media: media)
    #else
    lazy var host = WorkeeperHost(media: media)
    #endif
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private(set) weak var sharedController: UIViewController?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession,
               options connectionOptions: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene,
              let app = UIApplication.shared.delegate as? AppDelegate else { return }
        #if WORKKEEPER_REPLACEMENT_FIXTURE && targetEnvironment(simulator)
        let window = ReplacementFixtureWindow(windowScene: scene)
        #else
        let window = UIWindow(windowScene: scene)
        #endif
        let controller = app.host.makeController()
        app.media.presenter = controller
        sharedController = controller
        window.rootViewController = controller
        self.window = window
        window.makeKeyAndVisible()
    }
}
