import CoreLocation
import XCTest

/// Recorre la app en un iPhone simulado, comprueba que cada pantalla enseña lo que tiene que enseñar y guarda una captura.
/// Las capturas van a la carpeta de la variable TEST_RUNNER_CAPTURAS.
final class Recorrido: XCTestCase {
    private var app: XCUIApplication!
    private let carpeta = ProcessInfo.processInfo.environment["CAPTURAS"] ?? NSTemporaryDirectory()

    override func setUp() {
        continueAfterFailure = true
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 37.1773, longitude: -3.5986))
        app = XCUIApplication()
    }

    private func abre(_ ruta: String? = nil, oscuro: Bool = false) {
        XCUIDevice.shared.appearance = oscuro ? .dark : .light
        if let r = ruta { app.launchEnvironment["IVARUTA_RUTA"] = r }
        app.launch()
    }
    private func espera(_ s: Double) { Thread.sleep(forTimeInterval: s) }
    private func foto(_ n: String) {
        let d = XCUIScreen.main.screenshot().pngRepresentation
        try? d.write(to: URL(fileURLWithPath: carpeta).appendingPathComponent(n + ".png"))
    }
    private func hay(_ t: String) -> XCUIElement { app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", t, t)).firstMatch }
    @discardableResult private func ve(_ t: String, _ s: Double = 20, linea: UInt = #line) -> Bool {
        let si = hay(t).waitForExistence(timeout: s)
        XCTAssertTrue(si, "No se ve «\(t)»", line: linea)
        return si
    }
    private func toca(_ t: String, _ s: Double = 15, linea: UInt = #line) { if ve(t, s, linea: linea) { hay(t).tap() } }
    /// Contesta a los permisos de iOS (ubicación, avisos, cámara…)
    private func permite(_ veces: Int = 1) {
        let s = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<veces {
            for t in ["Permitir al usarse la app", "Permitir mientras se usa la app", "Allow While Using App", "Permitir", "Allow", "OK", "Aceptar"] {
                let b = s.buttons[t]
                if b.waitForExistence(timeout: t.hasPrefix("Permitir al") ? 6 : 0.3) { b.tap(); espera(1); break }
            }
        }
    }

    func test01_bienvenida() {
        abre()
        ve("Encuentra tu próxima ruta"); foto("01-bienvenida")
        toca("Siguiente"); espera(1.5); foto("01-bienvenida-2"); toca("Siguiente"); espera(1.5); foto("01-bienvenida-3")
    }

    func test02_explora() {
        abre("explore"); permite()
        ve("Explora"); espera(12); foto("02-explora")
        app.swipeUp(); espera(3); foto("02-explora-abajo")
    }

    func test03_ficha() {
        abre("explore"); permite(); espera(10)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.62)).tap(); espera(9); foto("03-ficha")
        for i in 1...4 { app.swipeUp(); espera(2); foto("03-ficha-\(i)") }
    }

    func test04_pestanas() {
        abre("explore"); permite(); espera(4)
        toca("Planificar"); espera(6); foto("04-planificar")
        toca("Grabar"); espera(6); foto("04-grabar")
        toca("Perfil"); espera(5); foto("04-perfil")
        toca("Cimas"); espera(15); foto("04-cimas")
    }

    func test05_pantallas() {
        for (r, n, s) in [("ajustes", "ajustes", 3.0), ("numeros", "numeros", 3), ("gr", "gr", 9), ("zonas", "zonas", 3), ("cimas/37.0559/-3.3658", "cimas-veleta", 20), ("importar", "importar", 3)] {
            abre(r); permite(); espera(s); foto("05-\(n)"); app.terminate()
        }
    }

    func test06_oscuro() {
        abre("explore", oscuro: true); permite(); espera(9); foto("06-explora-oscuro")
        toca("Perfil"); espera(4); foto("06-perfil-oscuro")
        XCUIDevice.shared.appearance = .light
    }
}
