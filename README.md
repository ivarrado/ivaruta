<p align="center"><img src="docs/img/portada.png" alt="Ivaruta" width="720"></p>

# Ivaruta

App para Android e iPhone, gratis y sin anuncios, para encontrar, planificar, grabar y seguir rutas por España, también sin cobertura. Si te sales del camino, el móvil vibra y te dice hacia dónde volver.

**[ivaruta.app](https://ivaruta.app)** | [Descargar para Android](https://github.com/ivarrado/ivaruta-descargas/raw/main/Ivaruta.apk) | [Instalar en iPhone](https://ivaruta.app/iphone/) | [Privacidad](https://ivaruta.app/privacidad/)

Es un proyecto de clase de [ivarrado](https://github.com/ivarrado). Requiere Android 8.0 o iOS 16.4, o superior. El código de la versión para iPhone está en la rama [`iphone`](../../tree/iphone).

## Qué hace

| | Función | Cómo |
|---|---|---|
| **Encontrar** | Más de 3.400 senderos GR, PR y SL homologados y 70 Caminos de Santiago etapa a etapa, con filtros por zona, distancia, desnivel, tiempo y dificultad | Datos oficiales de la FEDME (CNIG) y de la FEAACS (IGN), revisados cada semana |
| | Rutas que pasan por un sitio, aunque empiecen lejos: se mantiene pulsado el mapa | Índice de casillas de 500 m dentro de la app |
| | Todos los GR, etapa a etapa, con lo que llevas hecho | |
| **Preparar** | Planificador: se toca el mapa y la ruta sigue los caminos. Ida y vuelta, cerrar vuelta, deshacer y circulares automáticas de los km que se pidan | BRouter, con Valhalla de reserva |
| | Vista 3D y vuelo por encima de la ruta | MapLibre, relieve de Terrain Tiles (o Mapterhorn si no llega) y foto del PNOA |
| | Tiempo por horas a lo largo de la ruta, según a qué hora se pasa por cada punto y a qué altitud | MET Norway, a través de una función propia |
| | Reparto en jornadas de esfuerzo parecido, acabando en refugios | |
| | Fuentes, refugios, miradores y cimas del camino | 181.000 puntos de OpenStreetMap dentro de la app |
| | Hoja de ruta en PDF, imagen para compartir y envío a relojes en GPX, TCX (con avisos de giro) y KML | |
| | Aviso de si da tiempo a volver con luz | |
| **En la montaña** | Mapas sin conexión de una ruta o de una zona: foto aérea y topográfico del IGN | Teselas guardadas en el móvil |
| | Grabación con la pantalla apagada, a prueba de cierres | Servicio en primer plano y diario en disco |
| | Avisos por despistes: andar con la grabación en pausa, volver en coche sin pararla o quedarse con poca batería | |
| | Mapa que gira hacia donde andas y el siguiente giro en pantalla | |
| | Aviso al salirse de la ruta: vibración, voz y notificación, a la distancia que se elija (15 a 200 m) | Distancia al trazado, no a sus puntos |
| | Voz en cada giro, en cada kilómetro y en cada punto de interés | |
| | Compartir por dónde vas con un enlace que caduca | Funciones de Postgres y [una página web](docs/vivo) |
| | Identificador de cimas con la cámara o dibujado | Relieve, curvatura de la Tierra y refracción |
| | Botón de emergencia con las coordenadas y el 112 | |
| **Después** | Parciales por kilómetro, marcas personales, metas, semanas y mapa de todo lo andado | |
| | Editor: recortar, partir, unir, invertir y limpiar saltos del GPS | |
| | Copia de todas las rutas en un ZIP de archivos GPX, que se puede volver a importar | |
| | Publicar ocultando el principio, el final y las horas; comentar, valorar y decir cómo está el camino | Supabase, con reglas de acceso por fila |

Capas de mapa: foto aérea con caminos y nombres (la de serie), topográfico del IGN, OpenTopoMap, OpenStreetMap y Google Maps. Encima se pueden poner los senderos señalizados, las rutas de BTT y de bici y las zonas de mucha pendiente.

**Lo que no tiene:** app para relojes, mapa de calor de toda la comunidad ni reconocimiento de plantas.

## Cómo está hecha

Kotlin y Jetpack Compose. Sin servicios de Google para el GPS. Los mapas de Google son opcionales.

```
app/src/main/java/com/iparsan/maprog/
├── data/        Base de datos del móvil (Room): rutas, puntos, listas y etapas hechas
├── recording/   Grabación: servicio, estado, diario en disco, voz y ajustes
├── remote/      Servidor, tiempo, rutas por caminos y seguimiento en directo
├── util/        Cálculos sin pantalla: seguimiento, desnivel, altímetro, cimas, giros, exportar, PDF
└── ui/          Pantallas
app/src/test/    Pruebas de cálculo, base de datos y capturas de pantalla
supabase/        Migración, pruebas de permisos y funciones del servidor
docs/            La web ivaruta.app
```

Algunas decisiones:

- **Salirse de la ruta** se mide hasta la línea, no hasta sus puntos: en los senderos oficiales están a unos 95 m unos de otros y el móvil avisaba sin motivo. Hacen falta tres posiciones seguidas fuera, para que no salte por un error del GPS.
- **El desnivel** solo cuenta cambios de más de 4 m. Sumando cada variación del GPS saldría el doble.
- **La grabación** se escribe en disco punto a punto. Si Android cierra la app, se recupera al abrirla.
- **La posición** solo sale del móvil si se comparte en directo. Para buscar rutas cerca se redondea a un kilómetro.
- **El APK** pasa por R8, que quita lo que no se usa: ocupa un tercio que sin él. No cambia los nombres del código, para que los errores se entiendan.
- **La clave de Supabase** del repositorio es la pública. Lo que puede hacer cada persona lo deciden las reglas de la base de datos, que se prueban en `supabase/tests`.

## Compilar

Con JDK 17 y el SDK 36 de Android:

```
./gradlew assembleWebDebug          # la app
./gradlew testWebDebugUnitTest      # las pruebas
node supabase/tests/migracion.test.mjs   # las reglas del servidor (npm i @electric-sql/pglite)
```

Para usar un servidor propio hay que crear un proyecto en Supabase, aplicar `supabase/schema.sql` y después lo que hay en `supabase/migrations`, y poner la dirección y la clave pública en `supabase.properties`. Sin servidor, la app funciona solo con las rutas del móvil. Los mapas de Google necesitan una clave en `MAPS_API_KEY`.

Cada cambio en `main` pasa las pruebas, se compila, se firma y se guarda en las [versiones](../../releases) de este repositorio, que es privado.

## Publicar una versión

El código está aquí, en `ivarrado/ivaruta` (privado). Las descargas están en [`ivarrado/ivaruta-descargas`](https://github.com/ivarrado/ivaruta-descargas) (público), que es donde las buscan la web, la app, AltStore y SideStore. **Allí no se sube nunca código.** Para que una versión le llegue a la gente hay que copiarla allí:

- **Android:** cambiar en su rama `main` los archivos `Ivaruta.apk` y `version.json` por los de la versión nueva, y añadir a este último `fecha` y `bytes`, que usa la web.
- **iPhone:** cambiar en su rama `iphone` el archivo `tienda/fuente.json` y subir la app a `tienda/iphone-X.Y.Z-N/Ivaruta.ipa`. Las direcciones de la ficha tienen que apuntar allí, no a este repositorio.

Las versiones de Android hasta la 2.4.0 buscaban las novedades aquí, así que ya no avisan: hay que bajarse la siguiente desde la web.

La web sale de la carpeta `docs` de este repositorio.

## Datos y licencias

© 2026 ivarrado. Todos los derechos reservados: ver [LICENSE](LICENSE).

- Senderos homologados: © FEDME, del Centro de Descargas del CNIG (CC BY 4.0). Ivaruta no usa sus logotipos ni sus marcas.
- Caminos de Santiago: © FEAACS y asociaciones jacobeas europeas, datos de «Caminos de Santiago en Europa» del IGN (CC BY 4.0), con el trazado simplificado. Están todos los de España y, de Francia y Portugal, los que llegan hasta ella.
- Mapas: Instituto Geográfico Nacional y PNOA (CC BY 4.0 ign.es, scne.es), colaboradores de OpenStreetMap (ODbL), OpenTopoMap (CC BY-SA) y waymarkedtrails.org (CC BY-SA).
- Cimas, fuentes y refugios: colaboradores de OpenStreetMap (ODbL).
- Relieve: Terrain Tiles, en AWS Open Data; en el 3D, Mapterhorn como respaldo. Algunas altitudes: Copernicus DEM, a través de Open-Meteo (CC BY 4.0).
- Previsión: MET Norway (CC BY 4.0).
- Fotos de los senderos: Wikimedia Commons, con su autor y su licencia en cada ficha.
- Letra: Barlow, de Jeremy Tribby (OFL). Vista 3D: MapLibre GL JS (BSD).

Los datos son orientativos. Antes de salir, consulta la información oficial y respeta la señalización.
