# Ivaruta para iPhone

<p><img src="capturas/1-explora.jpg" width="180" alt="Explora"> <img src="capturas/2-ficha.jpg" width="180" alt="Ficha de una ruta"> <img src="capturas/3-mapa.jpg" width="180" alt="Mapa"> <img src="capturas/6-3d.jpg" width="180" alt="Vista 3D"></p>

Es gratis y no está en la App Store. Se instala con **AltStore Classic** o **SideStore**, dos tiendas gratuitas que firman la app con tu propia cuenta de Apple. Hace falta un iPhone con iOS 16.4 o posterior y un ordenador, al menos la primera vez.

Los mismos pasos, con botones para añadirla de un toque, están en **[ivaruta.app/iphone](https://ivaruta.app/iphone/)**.

Dirección de la tienda de Ivaruta, que es lo que hay que añadir en cualquiera de las dos:

```
https://raw.githubusercontent.com/ivarrado/ivaruta/iphone/tienda/fuente.json
```

## Con AltStore Classic en Windows

1. Instala **iTunes** desde Microsoft Store, ábrelo y entra con tu cuenta de Apple.
2. Descarga **AltServer** de [altstore.io](https://altstore.io), descomprime `AltInstaller.zip` y ejecuta `Setup.exe`. Después abre AltServer como administrador: sale un icono abajo a la derecha.
3. Conecta el iPhone por cable, desbloquéalo y pulsa «Confiar». En iTunes, activa la sincronización por wifi.
4. Pulsa el icono de AltServer, **Install AltStore**, y elige tu iPhone.
5. En el iPhone, confía en tu cuenta en **Ajustes › General › VPN y gestión de dispositivos** y activa el **Modo de desarrollador** en **Ajustes › Privacidad y seguridad**.
6. Abre AltStore, entra en **Sources**, pulsa **+** y pega la dirección de arriba. Ya puedes instalar Ivaruta.

Para Mac, los pasos están en la [guía de AltStore](https://faq.altstore.io).

## Con SideStore

Sigue la [guía de SideStore](https://docs.sidestore.io) y, cuando lo tengas, añade la misma dirección en **Sources**. Se renueva desde el propio iPhone, sin ordenador, pero necesita una VPN local: desde que Apple retiró LocalDevVPN en diciembre de 2026 hay que usar WireGuard, y no a todo el mundo le funciona.

## Antes de instalarla

- **Caduca a los 7 días.** Es un límite de Apple para las cuentas gratuitas. AltStore la renueva si el ordenador está encendido con AltServer y en la misma wifi que el iPhone. Si caduca, la app no se abre hasta que la renueves; no la borres, porque perderías las rutas que no hayas exportado.
- Con una cuenta gratuita solo caben **3 apps** instaladas así, contando la propia tienda.
- Es la **primera versión para iPhone** y se ha probado en un iPhone 16 Pro simulado. Si algo falla, [cuéntalo aquí](https://github.com/ivarrado/ivaruta/issues). En la montaña, no dependas solo del móvil.

## Qué cambia respecto a Android

Mapas de Apple en vez de Google; al grabar sale el indicador azul de ubicación en lugar de una notificación fija; no hay botón en los ajustes rápidos, pero al mantener pulsado el icono sale «Grabar ruta»; y los enlaces de ivaruta.app se abren en el navegador.
