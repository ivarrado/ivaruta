// Vista 3D de una ruta y vuelo por encima de ella. La usan la app (dentro de un WebView) y la web.
// Relieve: Terrain Tiles (AWS Open Data) y, si no llega, Mapterhorn. Foto: PNOA, CC BY 4.0 scne.es, de dos servidores del IGN.
(function () {
  "use strict";
  const R = Math.PI / 180;
  const dist = (a, b) => { const x = Math.sin((b[0] - a[0]) * R / 2) ** 2 + Math.cos(a[0] * R) * Math.cos(b[0] * R) * Math.sin((b[1] - a[1]) * R / 2) ** 2; return 12742000 * Math.asin(Math.sqrt(x)); };
  const rumbo = (a, b) => { const y = Math.sin((b[1] - a[1]) * R) * Math.cos(b[0] * R), x = Math.cos(a[0] * R) * Math.sin(b[0] * R) - Math.sin(a[0] * R) * Math.cos(b[0] * R) * Math.cos((b[1] - a[1]) * R); return Math.atan2(y, x) / R; };

  // De dónde sale cada cosa, por orden. Si una no llega (un servidor caído, una red que lo bloquea), se prueba con la siguiente
  const FUENTES = {
    foto: [
      { type: "raster", tileSize: 256, minzoom: 4, maxzoom: 19, tiles: ["https://www.ign.es/wmts/pnoa-ma?service=WMTS&request=GetTile&version=1.0.0&layer=OI.OrthoimageCoverage&style=default&tilematrixset=GoogleMapsCompatible&format=image/jpeg&TileMatrix={z}&TileCol={x}&TileRow={y}"] },
      { type: "raster", scheme: "tms", tileSize: 256, minzoom: 4, maxzoom: 19, tiles: ["https://tms-pnoa-ma.idee.es/1.0.0/pnoa-ma/{z}/{x}/{y}.jpeg"] },
    ],
    relieve: [
      { type: "raster-dem", encoding: "terrarium", tileSize: 256, maxzoom: 14, tiles: ["https://elevation-tiles-prod.s3.amazonaws.com/terrarium/{z}/{x}/{y}.png"] },
      { type: "raster-dem", encoding: "terrarium", tileSize: 512, maxzoom: 12, tiles: ["https://tiles.mapterhorn.com/{z}/{x}/{y}.webp"] },
    ],
  };
  const RELIEVE = { source: "relieve", exaggeration: 1.25 }, FOTO = { id: "foto", type: "raster", source: "foto", paint: { "raster-fade-duration": 150 } };
  const ESPERA = 6000;

  /**
   * puntos: [[lat, lon, altitud], …]. avisa(metros, altitud, volando) se llama al avanzar.
   * falla(qué): «relieve» o «foto» si se sigue sin eso; «red» si no llega nada; cualquier otra cosa, que aquí no se puede ver.
   */
  window.Vuelo = function (caja, puntos, { avisa = () => {}, listo = () => {}, falla = () => {} } = {}) {
    const ac = [0]; for (let i = 1; i < puntos.length; i++) ac.push(ac[i - 1] + dist(puntos[i - 1], puntos[i]));
    const total = ac[ac.length - 1];
    const en = (m) => { m = Math.max(0, Math.min(total, m)); let a = 0, b = ac.length - 1; while (b - a > 1) { const c = (a + b) >> 1; ac[c] <= m ? (a = c) : (b = c); } const t = ac[b] > ac[a] ? (m - ac[a]) / (ac[b] - ac[a]) : 0; return [0, 1, 2].map((k) => (puntos[a][k] ?? 0) + ((puntos[b][k] ?? 0) - (puntos[a][k] ?? 0)) * t); };
    const lados = puntos.reduce((c, p) => [Math.min(c[0], p[1]), Math.min(c[1], p[0]), Math.max(c[2], p[1]), Math.max(c[3], p[0])], [180, 90, -180, -90]);
    const linea = { type: "Feature", geometry: { type: "LineString", coordinates: puntos.map((p) => [p[1], p[0]]) } };
    const extremo = (p, c) => ({ type: "Feature", properties: { c }, geometry: { type: "Point", coordinates: [p[1], p[0]] } });
    let mapa;
    try {
      mapa = new maplibregl.Map({
        container: caja, attributionControl: false, maxPitch: 80, pitch: 62, bearing: -20, bounds: [[lados[0], lados[1]], [lados[2], lados[3]]], fitBoundsOptions: { padding: 50 }, maxZoom: 17.5,
        style: {
          version: 8,
          sources: {
            foto: FUENTES.foto[0], relieve: FUENTES.relieve[0],
            ruta: { type: "geojson", data: linea }, puntas: { type: "geojson", data: { type: "FeatureCollection", features: [extremo(puntos[puntos.length - 1], "#14211F"), extremo(puntos[0], "#1C7C3C")] } },
            yo: { type: "geojson", data: extremo(puntos[0], "#FFC42E") },
          },
          layers: [
            { id: "fondo", type: "background", paint: { "background-color": "#3b5a45" } },
            FOTO,
            { id: "borde", type: "line", source: "ruta", layout: { "line-join": "round", "line-cap": "round" }, paint: { "line-color": "#fff", "line-width": 9, "line-opacity": 0.9 } },
            { id: "ruta", type: "line", source: "ruta", layout: { "line-join": "round", "line-cap": "round" }, paint: { "line-color": "#C21858", "line-width": 5 } },
            { id: "puntas", type: "circle", source: "puntas", paint: { "circle-radius": 8, "circle-color": ["get", "c"], "circle-stroke-color": "#fff", "circle-stroke-width": 3 } },
            { id: "yo", type: "circle", source: "yo", paint: { "circle-radius": 9, "circle-color": "#FFC42E", "circle-stroke-color": "#14211F", "circle-stroke-width": 3 } },
          ],
          terrain: RELIEVE,
          sky: { "sky-color": "#7fb2d6", "horizon-color": "#dfeaf0", "fog-color": "#d5e2e6", "sky-horizon-blend": 0.6, "horizon-fog-blend": 0.7, "fog-ground-blend": 0.85 },
        },
      });
    } catch (e) { falla(String(e)); return null; }
    // El mapa solo dice «load» cuando ha llegado todo: si algo se atasca, no lo dice nunca. Así que se vigila cada fuente por separado
    const f = { foto: { n: 0, llegan: 0, fallan: 0, desde: performance.now() }, relieve: { n: 0, llegan: 0, fallan: 0, desde: performance.now() } };
    const inicio = performance.now(); let acabado = false;
    const resuelta = (x) => x.llegan > 0 || x.n < 0;
    const acaba = (e) => { if (acabado) return; acabado = true; clearInterval(vigila); e ? falla(e) : listo(); };
    const cambia = (id) => {
      const x = f[id]; if (x.n < 0 || x.llegan || !mapa.style || !mapa.style._loaded) return;
      x.n = x.n + 1 < FUENTES[id].length ? x.n + 1 : -1; x.fallan = 0; x.desde = performance.now();
      // Quitar la que no contesta corta además lo que tenía pedido, que si no hace cola delante de lo demás
      if (id === "foto") { mapa.removeLayer("foto"); mapa.removeSource("foto"); if (x.n > 0) { mapa.addSource("foto", FUENTES.foto[x.n]); mapa.addLayer(FOTO, "borde"); } }
      else { mapa.setTerrain(null); mapa.removeSource("relieve"); if (x.n > 0) { mapa.addSource("relieve", FUENTES.relieve[x.n]); mapa.setTerrain(RELIEVE); } }
      if (x.n < 0) f.foto.n < 0 && f.relieve.n < 0 ? acaba("red") : falla(id);
    };
    mapa.on("sourcedata", (e) => { const x = f[e.sourceId]; if (x && e.tile && e.tile.state === "loaded") x.llegan++; });
    mapa.on("error", (e) => {
      if (/WebGL/i.test(String(e.error && e.error.message))) return acaba("WebGL");
      const x = f[e.sourceId]; if (!x || x.llegan || ++x.fallan !== 3) return;
      const n = x.n; setTimeout(() => { if (x.n === n) cambia(e.sourceId); });
    });
    mapa.on("load", () => { if (resuelta(f.foto) || resuelta(f.relieve)) acaba(); });
    const vigila = setInterval(() => {
      const t = performance.now(); for (const id in f) if (!resuelta(f[id]) && t - f[id].desde > ESPERA) cambia(id);
      if (t - inicio > ESPERA && resuelta(f.foto) && resuelta(f.relieve)) acaba();
    }, 500);

    let m = 0, volando = false, anterior = 0, gira = null, ritmo = 1;
    // Vuelo entero en un minuto y pico para una ruta normal, algo más si es larga
    const base = total / Math.max(35, Math.min(150, 20 + total / 260));
    const cerca = Math.max(13.2, Math.min(15.6, 15.9 - Math.log2(Math.max(1, total / 5000)) * 0.45));
    const coloca = (camara) => {
      const p = en(m); mapa.getSource("yo") && mapa.getSource("yo").setData(extremo(p, "#FFC42E"));
      if (camara) {
        const hacia = rumbo(en(m - total * 0.004 - 60), en(m + total * 0.02 + 260));
        gira = gira == null ? hacia : gira + ((((hacia - gira) % 360) + 540) % 360 - 180) * 0.03;
        mapa.jumpTo({ center: [p[1], p[0]], zoom: cerca, bearing: gira, pitch: 66 });
      }
      avisa(m, p[2], volando);
    };
    const cuadro = (t) => { if (!volando) return; const dt = Math.min(0.1, (t - anterior) / 1000); anterior = t; m += base * ritmo * dt; if (m >= total) { m = total; volando = false; } coloca(true); if (volando) requestAnimationFrame(cuadro); };
    const api = {
      mapa, total,
      vuela() { if (volando) return; if (m >= total - 1) m = 0; volando = true; anterior = performance.now(); requestAnimationFrame(cuadro); },
      para() { volando = false; avisa(m, en(m)[2], false); },
      alterna() { volando ? api.para() : api.vuela(); },
      ve(f) { m = total * f; coloca(volando); },
      ritmo(x) { ritmo = x; },
      entera() { volando = false; gira = null; mapa.fitBounds([[lados[0], lados[1]], [lados[2], lados[3]]], { padding: 50, pitch: 62, bearing: -20, duration: 1200 }); avisa(m, en(m)[2], false); },
      arriba() { mapa.easeTo({ pitch: mapa.getPitch() > 25 ? 0 : 65, duration: 700 }); },
    };
    mapa.on("dragstart", () => { if (volando) api.para(); });
    return api;
  };
})();
