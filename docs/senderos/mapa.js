// Mapa de una provincia: un punto en la salida de cada sendero
(function () {
  var puntos = JSON.parse(document.getElementById("puntos").textContent), COLOR = { GR: "#D32F2F", PR: "#F2B800", SL: "#2E8B57" };
  var mapa = L.map("mapa", { scrollWheelZoom: false });
  L.tileLayer("https://www.ign.es/wmts/ign-base?service=WMTS&request=GetTile&version=1.0.0&layer=IGNBaseTodo&style=default&tilematrixset=GoogleMapsCompatible&format=image/jpeg&TileMatrix={z}&TileCol={x}&TileRow={y}", { maxZoom: 18, attribution: "CC BY 4.0 <a href=\"https://www.scne.es/\">scne.es</a>" }).addTo(mapa);
  mapa.fitBounds(puntos.map(function (p) { return [p[0], p[1]]; }), { padding: [24, 24], maxZoom: 13 });
  puntos.forEach(function (p) {
    var a = document.createElement("a"); a.href = "/ruta/?id=" + p[3]; a.textContent = p[4];
    var d = document.createElement("div"); d.append(a, document.createElement("br"), p[5]);
    L.circleMarker([p[0], p[1]], { radius: 8, weight: 2, color: "#fff", fillColor: COLOR[p[2]], fillOpacity: 1 }).bindPopup(d).addTo(mapa);
  });
})();
