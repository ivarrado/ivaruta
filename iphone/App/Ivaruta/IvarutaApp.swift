import Compartido
import UIKit

/// Lo único que está en Swift: abrir la ventana y pasar a la app lo que llega de fuera (un GPX, un enlace, el atajo del icono).
/// Las pantallas y todo lo demás están en Kotlin, compartidas con Android.
@main
final class Arranque: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions opciones: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        App.shared.arranca()
        return true
    }

    func application(_ application: UIApplication, configurationForConnecting sesion: UISceneSession, options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let c = UISceneConfiguration(name: "Ivaruta", sessionRole: sesion.role)
        c.delegateClass = Escena.self
        return c
    }
}

final class Escena: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let escena = scene as? UIWindowScene else { return }
        let v = UIWindow(windowScene: escena)
        v.rootViewController = Marco()
        v.makeKeyAndVisible()
        window = v
        if options.shortcutItem != nil { App.shared.atajoGrabar() }
        self.scene(scene, openURLContexts: options.urlContexts)
    }

    func sceneWillEnterForeground(_ scene: UIScene) { App.shared.alFrente() }

    func scene(_ scene: UIScene, openURLContexts: Set<UIOpenURLContext>) {
        for c in openURLContexts { App.shared.abreUrl(u: c.url) }
    }

    func windowScene(_ windowScene: UIWindowScene, performActionFor atajo: UIApplicationShortcutItem, completionHandler: @escaping (Bool) -> Void) {
        App.shared.atajoGrabar()
        completionHandler(true)
    }
}

/// Contiene la pantalla de Kotlin y pone la hora y la batería en blanco o en negro, según la pantalla que se ve.
final class Marco: UIViewController {
    private var oscuras = false
    override var preferredStatusBarStyle: UIStatusBarStyle { oscuras ? .darkContent : .lightContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(named: "Pinsapo")
        let p = App.shared.pantalla { [weak self] si in
            self?.oscuras = si.boolValue
            self?.setNeedsStatusBarAppearanceUpdate()
        }
        addChild(p)
        p.view.frame = view.bounds
        p.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(p.view)
        p.didMove(toParent: self)
    }
}
