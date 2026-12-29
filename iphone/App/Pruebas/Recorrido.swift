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
    /// Que la ruta se ve de verdad en el mapa: cuenta los puntos del color de la línea en la parte de la pantalla que ocupa
    private func linea(_ n: String, de y0: Double = 0.24, a y1: Double = 0.55, linea: UInt = #line) {
        let c = XCUIScreen.main.screenshot().image.cgImage!, w = c.width / 3, h = c.height / 3; var d = [UInt8](repeating: 0, count: w * h * 4)
        let x = CGContext(data: &d, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        x.draw(c, in: CGRect(x: 0, y: 0, width: w, height: h)); var k = 0
        for y in Int(Double(h) * y0)..<Int(Double(h) * y1) { for i in 0..<w { let p = (y * w + i) * 4; if abs(Int(d[p]) - 194) < 34 && abs(Int(d[p + 1]) - 24) < 40 && abs(Int(d[p + 2]) - 88) < 40 { k += 1 } } }
        print("LINEA \(n): \(k)"); XCTAssertGreaterThan(k, 120, "No se ve la línea de la ruta en \(n)", line: linea)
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
        for (r, n, s) in [("ajustes", "ajustes", 3.0), ("numeros", "numeros", 3), ("gr", "gr", 9), ("zonas", "zonas", 8), ("cimas/37.0559/-3.3658", "cimas-veleta", 20), ("importar", "importar", 3)] {
            abre(r); permite(); espera(s); foto("05-\(n)"); app.terminate()
        }
    }

    /// Pone el iPhone simulado a andar por Sierra Nevada, un paso por segundo
    private func anda(_ pasos: Int, desde n: Int = 0) {
        for i in n..<(n + pasos) {
            let l = CLLocation(coordinate: CLLocationCoordinate2D(latitude: 37.0950 + Double(i) * 0.00004, longitude: -3.3980 + Double(i % 40) * 0.00001), altitude: 2500 + Double(i), horizontalAccuracy: 5, verticalAccuracy: 4, course: 20, speed: 4.4, timestamp: Date())
            XCUIDevice.shared.location = XCUILocation(location: l); espera(1)
        }
    }
    private func punto(_ x: Double, _ y: Double) -> XCUICoordinate { app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)) }

    func test07_mapa() {
        abre("explore"); toca("Mapa"); espera(9); foto("07-mapa")
        punto(0.5, 0.55).doubleTap(); espera(1); punto(0.5, 0.55).doubleTap(); espera(6); foto("07-mapa-cerca")
        punto(0.7, 0.6).press(forDuration: 0.05, thenDragTo: punto(0.3, 0.4)); espera(5); foto("07-mapa-movido")
        toca("Elegir mapa"); espera(2); foto("07-capas"); app.terminate()
        // Cada mapa y cada forma de cerrar la hoja. Lo que se toca es la muestra, que está encima del nombre
        let fuera = { self.punto(0.12, 0.09).tap() }
        let tira = { self.hay("Mapa").coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0)).withOffset(CGVector(dx: 100, dy: -30)).press(forDuration: 0.05, thenDragTo: self.punto(0.5, 0.95)) }
        let dentro = { self.punto(0.75, 0.6).press(forDuration: 0.05, thenDragTo: self.punto(0.75, 0.9)) }
        for (n, f, forma, c) in [("", "", "fuera", fuera), ("", "", "dentro", dentro), ("Topográfico IGN", "07-topo", "tira", tira), ("Apple Maps", "07-apple", "fuera", fuera), ("Apple Satélite", "07-apple-satelite", "dentro", dentro)] {
            abre("explore"); toca("Mapa"); espera(5); toca("Elegir mapa"); espera(2)
            if !n.isEmpty { hay(n).coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0)).withOffset(CGVector(dx: 0, dy: -45)).tap(); espera(1.5); foto(f + "-hoja") }
            c(); espera(2.5); XCTAssertFalse(hay("Encima del mapa").exists, "La hoja no se cierra: \(n) \(forma)")
            if !n.isEmpty { espera(6); foto(f) }; if f == "07-apple" { hay("Acercar").tap(); espera(1); hay("Acercar").tap(); espera(5); foto(f + "-cerca") }; app.terminate()
        }
    }

    func test08_ficha_mapa() {
        abre("explore"); espera(9); punto(0.5, 0.62).tap(); espera(8); punto(0.5, 0.75).press(forDuration: 0.05, thenDragTo: punto(0.5, 0.25)); espera(2.5)
        toca("Abrir mapa"); espera(9); foto("08-ficha-mapa"); linea("ficha", de: 0.1, a: 0.6); toca("Cerrar el mapa"); espera(2)
        app.swipeUp(); espera(1.5)
        toca("Verla en 3D"); espera(30); foto("08-tresd"); punto(0.3, 0.5).press(forDuration: 0.05, thenDragTo: punto(0.7, 0.5)); espera(3); foto("08-tresd-girado"); toca("Cerrar"); espera(3)
        toca("Tiempo por horas"); espera(5); foto("08-horas"); app.terminate()
    }

    func test09_compartir() {
        abre("explore"); espera(9); punto(0.5, 0.62).tap(); espera(8); app.swipeUp(); espera(1); app.swipeUp(); espera(1.5)
        toca("Imagen para compartir"); espera(8); foto("09-imagen"); app.terminate()
        abre("explore"); espera(9); punto(0.5, 0.62).tap(); espera(8); app.swipeUp(); espera(1); app.swipeUp(); espera(1.5)
        toca("Hoja para imprimir"); espera(14); foto("09-hoja"); app.terminate()
        abre("explore"); espera(9); punto(0.5, 0.62).tap(); espera(8); toca("Guardar"); espera(3); foto("09-guardada"); toca("Compartir"); espera(4); foto("09-compartir"); app.terminate()
    }

    func test10_planificar() {
        abre("planificar/37.0950/-3.3980"); espera(12); foto("10-destino"); app.terminate()
        abre("plan"); espera(7); for _ in 0..<5 { hay("Acercar").tap(); espera(0.6) }; espera(3)
        punto(0.4, 0.4).tap(); espera(3); punto(0.5, 0.5).tap(); espera(7); punto(0.6, 0.42).tap(); espera(9); foto("10-plan"); linea("planificar")
        punto(0.35, 0.55).press(forDuration: 1.2); espera(3); foto("10-pulsacion"); app.terminate()
    }

    func test11_grabar() {
        abre("record"); espera(4); if hay("Permitir ubicación").exists { hay("Permitir ubicación").tap(); permite(2) }
        anda(4); foto("11-antes"); toca("Empezar a grabar"); espera(1); permite(); anda(45); foto("11-grabando")
        XCUIDevice.shared.press(.home); anda(25, desde: 45); foto("11-fuera"); app.activate(); espera(4); foto("11-vuelta")
        toca("Perfil"); espera(2); foto("11-perfil"); toca("Punto"); espera(3); foto("11-punto"); if hay("Guardar punto").exists { hay("Guardar punto").tap() }; espera(2)
        toca("Emergencia"); espera(2); foto("11-sos"); punto(0.5, 0.1).tap(); espera(1.5)
        toca("Terminar"); espera(4); foto("11-guardar"); app.swipeUp(); espera(1.5); foto("11-guardar-abajo"); toca("Guardar"); espera(7); foto("11-guardada"); XCTAssertEqual(app.state, .runningForeground, "La app se ha cerrado al guardar")
        app.terminate(); abre("profile"); espera(5); foto("11-mis-rutas"); app.terminate(); abre("numeros"); espera(6); foto("11-numeros"); app.terminate()
    }

    func test12_seguir() {
        abre("explore"); espera(9); punto(0.5, 0.62).tap(); espera(8); toca("Seguir ruta"); espera(8); foto("12-seguir"); linea("seguir", de: 0.08, a: 0.55); app.terminate()
    }

    func test13_cimas() {
        abre("cimas"); espera(4); if hay("Permitir ubicación").exists { hay("Permitir ubicación").tap(); permite() }; anda(2); espera(20); foto("13-cimas"); app.terminate()
    }

    /// Un GPX que llega de fuera, como al abrirlo desde Archivos, Correo o WhatsApp
    func test15_gpx() {
        app.launchEnvironment["IVARUTA_GPX"] = "<?xml version=\"1.0\"?><gpx version=\"1.1\" creator=\"prueba\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>Prueba de Monachil</name><trkseg>" + (0..<60).map { "<trkpt lat=\"\(37.13 + Double($0) * 0.0004)\" lon=\"\(-3.53 + Double($0 % 20) * 0.0003)\"><ele>\(800 + $0 * 7)</ele></trkpt>" }.joined() + "</trkseg></trk></gpx>"
        abre("profile"); espera(9); foto("15-gpx"); app.swipeUp(); espera(2); foto("15-gpx-abajo"); app.terminate(); app.launchEnvironment["IVARUTA_GPX"] = nil
    }

    func test16_caminos() {
        abre("caminos"); ve("Los más conocidos", 30); foto("16-caminos"); toca("Camino Primitivo"); ve("Oviedo – Grado"); espera(2); foto("16-primitivo")
        toca("Marcar como hecha"); espera(1.5); foto("16-hecha"); toca("Oviedo – Grado"); espera(9); ve("Camino de Santiago oficial"); foto("16-etapa"); app.terminate()
    }

    func test17_circular() {
        abre("plan"); permite(); espera(7); punto(0.5, 0.45).tap(); espera(3); toca("Proponer una ruta circular"); espera(2); foto("17-pide")
        toca("Buscar ruta"); espera(25); foto("17-circular"); linea("circular"); app.terminate()
    }

    func test19_micamino() {
        // En el simulador, «donde estoy» es Granada
        abre("micamino"); ve("Desde mi casa"); foto("19-salida"); toca("Desde mi casa"); ve("Esta es mi casa"); espera(6); foto("19-casa"); toca("Atrás")
        espera(1.5); toca("Desde donde estoy"); permite(); foto("19-busca")
        if !hay("Hacer este Camino").waitForExistence(timeout: 45) { foto("19-otra-vez"); toca("Desde donde estoy") }
        ve("Hacer este Camino", 45); espera(9); foto("19-propuesta"); toca("Ver el mapa entero"); espera(9); foto("19-mapa"); toca("Volver"); espera(2)
        toca("Hacer este Camino"); ve("Ver la etapa y seguirla"); espera(4); foto("19-empezado"); app.swipeUp(); espera(2); foto("19-dias"); app.swipeDown(); espera(1); app.swipeDown(); espera(1)
        toca("Ver la etapa y seguirla"); ve("Seguir ruta", 60); espera(9); foto("19-dia1"); app.terminate()
        // Al volver, sigue donde estaba
        abre("micamino"); ve("Ver la etapa y seguirla", 40); app.terminate()
    }

    func test18_version() {
        let s = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        // Con la app abierta: el aviso de Explora, lo que trae y la tienda. En el simulador no hay ninguna, así que sale la página
        app.launchEnvironment["IVARUTA_VERSION"] = "9.9.9"; abre()
        if hay("Siguiente").waitForExistence(timeout: 8) { toca("Siguiente"); espera(1.5); toca("Siguiente"); espera(1.5); toca("Dar permiso y empezar"); permite(2) }
        ve("Hay una versión nueva", 30); espera(6); foto("18-aviso"); toca("Hay una versión nueva"); ve("Ivaruta 9.9.9"); espera(1); foto("18-dialogo")
        toca("Abrir la tienda"); XCTAssertTrue(XCUIApplication(bundleIdentifier: "com.apple.mobilesafari").wait(for: .runningForeground, timeout: 15), "No se abre la página"); espera(4); foto("18-tienda"); app.terminate()
        // La notificación. Al tocarla se ve qué trae
        app.launchEnvironment["IVARUTA_AVISA"] = "1"; abre("ajustes")
        let n = s.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Hay una versión nueva de Ivaruta")).firstMatch
        XCTAssertTrue(n.waitForExistence(timeout: 25), "No sale la notificación"); foto("18-notificacion"); n.tap()
        ve("Ivaruta 9.9.9"); espera(1); foto("18-tocada"); toca("Ahora no")
        for _ in 0..<7 where !hay("Avisarme de las versiones nuevas").isHittable { app.swipeUp(); espera(0.6) }
        ve("Actualizar a la 9.9.9"); foto("18-ajustes"); app.terminate()
    }

    func test14_otras() {
        abre("explore"); espera(7); toca("Filtros"); espera(2); foto("14-filtros"); app.terminate()
        abre("explore"); espera(6); punto(0.5, 0.155).tap(); espera(2); app.typeText("Mulhac"); espera(6); foto("14-buscar"); app.terminate()
        abre("gr/GR%207"); espera(8); foto("14-gr7"); app.terminate()
        abre("profile"); espera(4); toca("Crea tu cuenta o entra"); espera(3); foto("14-cuenta"); app.terminate()
        abre("importar?url=https%3A%2F%2Fivaruta.app"); espera(14); foto("14-importar"); app.terminate()
    }
}
