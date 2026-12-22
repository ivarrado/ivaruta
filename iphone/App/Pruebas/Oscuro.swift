import XCTest

/// Con el iPhone en modo oscuro (lo pone iphone.yml antes de empezar)
final class Oscuro: XCTestCase {
    func test_oscuro() {
        let app = XCUIApplication(); let carpeta = ProcessInfo.processInfo.environment["CAPTURAS"] ?? NSTemporaryDirectory()
        for (r, s) in [("explore", 9.0), ("ajustes", 4), ("plan", 8)] {
            app.launchEnvironment["IVARUTA_RUTA"] = r; app.launch(); Thread.sleep(forTimeInterval: s)
            try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: carpeta).appendingPathComponent("20-oscuro-\(r).png")); app.terminate()
        }
    }
}
