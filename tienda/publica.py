#!/usr/bin/env python3
"""Apunta una versión nueva en fuente.json, que es lo que leen AltStore y SideStore.

    python3 tienda/publica.py Ivaruta.ipa ["Qué cambia"]

Si no se dice qué cambia, se coge de novedades.txt, como en Android.

Los datos salen del propio .ipa: si no coinciden, AltStore se niega a instalarla. Imprime la etiqueta de la publicación.
"""
import datetime, hashlib, json, pathlib, plistlib, sys, zipfile

AQUI = pathlib.Path(__file__).parent
RAIZ = "https://raw.githubusercontent.com/ivarrado/ivaruta/iphone/tienda"

ipa = pathlib.Path(sys.argv[1]); cambios = sys.argv[2] if len(sys.argv) > 2 else (AQUI.parent / "novedades.txt").read_text().strip()
with zipfile.ZipFile(ipa) as z:
    info = plistlib.loads(z.read("Payload/Ivaruta.app/Info.plist"))
version, compilacion = info["CFBundleShortVersionString"], info["CFBundleVersion"]
etiqueta = f"iphone-{version}-{compilacion}"
enlace = f"https://github.com/ivarrado/ivaruta/releases/download/{etiqueta}/Ivaruta.ipa"
hoy = datetime.datetime.now(datetime.timezone.utc).replace(microsecond=0).isoformat()

fuente = AQUI / "fuente.json"
antes = json.loads(fuente.read_text())["apps"][0]["versions"] if fuente.exists() else []
versiones = [{
    "version": version, "buildVersion": compilacion, "date": hoy, "localizedDescription": cambios,
    "downloadURL": enlace, "size": ipa.stat().st_size, "sha256": hashlib.sha256(ipa.read_bytes()).hexdigest(),
    "minOSVersion": info["MinimumOSVersion"],
}] + [v for v in antes if (v["version"], v["buildVersion"]) != (version, compilacion)][:9]

app = {
    "name": "Ivaruta", "bundleIdentifier": info["CFBundleIdentifier"], "developerName": "ivarrado",
    "subtitle": "Rutas de senderismo por España, también sin cobertura",
    "localizedDescription": (AQUI / "descripcion.txt").read_text().strip(),
    "iconURL": f"{RAIZ}/icono.png", "tintColor": "#C21858", "category": "lifestyle",
    "screenshots": [f"{RAIZ}/capturas/{f.name}" for f in sorted((AQUI / "capturas").glob("*.jpg"))],
    "versions": versiones,
    # Las que usa la app, ni más ni menos: AltStore lo comprueba
    "appPermissions": {"entitlements": [], "privacy": {k: v for k, v in info.items() if k.endswith("UsageDescription")}},
    # Esto lo piden las versiones viejas de AltStore y SideStore
    "version": version, "versionDate": hoy, "versionDescription": cambios, "downloadURL": enlace, "size": ipa.stat().st_size,
}
fuente.write_text(json.dumps({
    "name": "Ivaruta", "identifier": "app.ivaruta.fuente", "sourceURL": f"{RAIZ}/fuente.json",
    "subtitle": "La app de rutas, libre y sin anuncios", "description": "Aquí salen todas las versiones de Ivaruta para iPhone.",
    "iconURL": f"{RAIZ}/icono.png", "website": "https://ivaruta.app", "tintColor": "#C21858",
    "featuredApps": [info["CFBundleIdentifier"]], "apps": [app], "news": [],
}, ensure_ascii=False, indent=2) + "\n")
print(etiqueta)
