// Genera las páginas de senderos por provincia con lo que hay en el servidor. Uso: node docs/senderos/genera.mjs
import { mkdirSync, writeFileSync, readFileSync, existsSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
const aqui = dirname(fileURLToPath(import.meta.url)), docs = join(aqui, "..");
const { pide, nombre, km, metros, tiempo, DIFICULTAD } = await import("data:text/javascript;base64," + readFileSync(join(docs, "js/comun.js")).toString("base64"));

const MINIMO = 6; // con menos senderos no da para una página
const OTRO = { Gipuzkoa: "Guipúzcoa", Bizkaia: "Vizcaya", Lleida: "Lérida", Girona: "Gerona", "Illes Balears": "Baleares", Alicante: "Alacant", Castellón: "Castelló" };
const h = (s) => String(s ?? "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const slug = (s) => s.normalize("NFD").replace(/\p{Mn}/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, "-");
const n0 = (n) => new Intl.NumberFormat("es-ES", { maximumFractionDigits: 0, useGrouping: "always" }).format(n);
const hoy = new Date().toISOString().slice(0, 10);
const TIPO = { GR: ["Gran Recorrido", "#D32F2F"], PR: ["Pequeño Recorrido", "#F2B800"], SL: ["Sendero Local", "#2E8B57"] };

let todas = [];
for (let o = 0; ; o += 1000) {
  const p = await pide(`trail_feed?source=eq.fedme&select=id,name,ref,trail_type,town,province,community,difficulty,distance_m,elev_gain_m,elev_loss_m,circular,start_lat,start_lon&order=id&limit=1000&offset=${o}`);
  todas.push(...p); if (p.length < 1000) break;
}
const rutas = todas.map((t) => {
  const n = nombre(t.name, t.ref), a = t.distance_m / 4000, v = t.elev_gain_m / 400 + t.elev_loss_m / 600;
  return { ...t, ...n, seg: (Math.max(a, v) + Math.min(a, v) / 2) * 3600, tipo: t.trail_type in TIPO ? t.trail_type : (/^(GR|PR|SL)/.exec(t.ref ?? "")?.[1] ?? "PR") };
});
const provincias = [...Map.groupBy(rutas.filter((r) => r.province), (r) => r.province)].map(([p, l]) => ({ p, l, s: slug(p) })).sort((a, b) => a.p.localeCompare(b.p, "es"));
const con = provincias.filter((x) => x.l.length >= MINIMO), sin = provincias.filter((x) => x.l.length < MINIMO);

const APK = "https://github.com/ivarrado/ivaruta/releases/latest/download/Ivaruta.apk";
const pie = /<footer[\s\S]*?<\/footer>/.exec(readFileSync(join(docs, "ruta/index.html"), "utf8"))[0];
const pagina = ({ url, titulo, desc, h1, entrada, cuerpo, migas, extra = "", fin = "" }) => `<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${h(titulo)}</title>
<meta name="description" content="${h(desc)}">
<meta name="theme-color" content="#0F3D3A">
<link rel="canonical" href="https://ivaruta.app${url}">
<meta property="og:type" content="website">
<meta property="og:title" content="${h(h1)}">
<meta property="og:description" content="${h(desc)}">
<meta property="og:url" content="https://ivaruta.app${url}">
<meta property="og:image" content="https://ivaruta.app/img/portada.png">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" type="image/png" href="/icons/icon-192.png">
<link rel="apple-touch-icon" href="/icons/apple-touch-icon.png">
<link rel="stylesheet" href="/estilo.css">
<link rel="stylesheet" href="/senderos/senderos.css">
${extra}<script type="application/ld+json">${JSON.stringify({ "@context": "https://schema.org", "@type": "BreadcrumbList", itemListElement: migas.map(([name, u], i) => ({ "@type": "ListItem", position: i + 1, name, item: "https://ivaruta.app" + u })) }).replaceAll("<", "\\u003c")}</script>
</head>
<body>
<header class="marca-fondo cabeza">
  <div class="ancho">
    <nav class="barra" aria-label="Principal">
      <a class="logo" href="/"><img src="/img/logotipo-claro.svg" alt="Ivaruta" width="163" height="40"></a>
      <a href="/#rutas">Buscar rutas</a>
      <a href="/senderos/">Por provincias</a>
      <a class="boton" href="/#instalar">Descargar la app</a>
    </nav>
    <h1>${h(h1)}</h1>
    <p class="entrada">${entrada}</p>
  </div>
</header>
<main class="ancho">
${cuerpo}
</main>
${pie}
${fin}</body>
</html>
`;

const enlace = (r) => `<a href="/ruta/?id=${r.id}">${h(r.titulo)}</a>`;
const cifra = (par) => `${par[0]}&nbsp;${par[1]}`;
const fila = (r) => `<li><span class="mat" style="--c:${TIPO[r.tipo][1]}">${h(r.matricula ?? r.ref ?? r.tipo)}</span><div>${enlace(r)}<small>${h([r.etapa, r.town].filter(Boolean).join(". "))}</small></div><span class="d">${cifra(km(r.distance_m))}</span><span class="d">↑&nbsp;${cifra(metros(r.elev_gain_m))}</span><span class="d t">${tiempo(r.seg)}</span><span class="dif">${DIFICULTAD[r.difficulty - 1] ?? ""}</span></li>`;
const lista = (l) => `<ul class="lista">\n${l.map(fila).join("\n")}\n</ul>`;
const natural = new Intl.Collator("es", { numeric: true });
const orden = (a, b) => natural.compare(a.matricula ?? "", b.matricula ?? "") || natural.compare(a.name, b.name);
const cuantos = (n, uno, varios) => `${n0(n)} ${n === 1 ? uno : varios}`;
const PROMO = `<aside class="promo"><div><h2>Hazlas sin perderte</h2><p>Ivaruta es una app gratuita y sin anuncios. Descargas el mapa en casa, sigues la ruta sin cobertura y el móvil te avisa si te sales del camino.</p></div><a class="boton" href="${APK}">Descargar para Android</a></aside>`;

for (const { p, l, s } of con) {
  const g = { GR: [], PR: [], SL: [] }; l.forEach((r) => g[r.tipo].push(r)); Object.values(g).forEach((x) => x.sort(orden));
  const faciles = l.filter((r) => r.difficulty === 1 && r.distance_m >= 1500).sort((a, b) => a.distance_m - b.distance_m).slice(0, 8);
  const circulares = l.filter((r) => r.circular && r.difficulty <= 3 && r.distance_m >= 3000).sort((a, b) => a.distance_m - b.distance_m).slice(0, 8);
  const total = l.reduce((m, r) => m + r.distance_m, 0), dura = l.reduce((a, b) => (b.elev_gain_m > a.elev_gain_m ? b : a));
  const donde = OTRO[p] ? `${p} (${OTRO[p]})` : p;
  const tipos = [["GR", "de Gran Recorrido (GR)"], ["PR", "de Pequeño Recorrido (PR)"], ["SL", "locales (SL)"]].filter(([k]) => g[k].length).map(([k, t]) => `${n0(g[k].length)} ${t}`);
  const juntos = tipos.length > 1 ? tipos.slice(0, -1).join(", ") + " y " + tipos.at(-1) : tipos[0];
  const puntos = l.map((r) => [+r.start_lat.toFixed(5), +r.start_lon.toFixed(5), r.tipo, r.id, [r.matricula, r.titulo].filter(Boolean).join(", "), km(r.distance_m).join(" ")]);
  const cuerpo = `<nav class="migas" aria-label="Estás en"><a href="/">Ivaruta</a> <span>/</span> <a href="/senderos/">Senderos</a> <span>/</span> ${h(p)}</nav>
<ul class="cifras">
<li><b>${n0(l.length)}</b><span>${l.length === 1 ? "Sendero o etapa" : "Senderos y etapas"}</span></li>
<li><b>${n0(total / 1000)}<small>km</small></b><span>En total</span></li>
<li><b>${n0(l.filter((r) => r.circular).length)}</b><span>Circulares</span></li>
<li><b>${n0(l.filter((r) => r.difficulty === 1).length)}</b><span>Fáciles</span></li>
</ul>
<p class="texto">En ${h(donde)} hay ${juntos}, contando cada etapa por separado. El que más sube es ${enlace(dura)}, con ${metros(dura.elev_gain_m).join(" ")} de desnivel. Toca cualquiera para ver el mapa, el perfil y descargar el GPX.</p>
<div id="mapa" role="region" aria-label="Mapa con la salida de cada sendero de ${h(p)}"></div>
<p class="leyenda">${["GR", "PR", "SL"].filter((k) => g[k].length).map((k) => `<span style="--c:${TIPO[k][1]}">${k}</span>`).join(" ")}</p>
${faciles.length >= 3 ? `<section><h2>Para empezar: los más fáciles</h2>${lista(faciles)}</section>` : ""}
${circulares.length >= 3 ? `<section><h2>Circulares, para volver al coche</h2>${lista(circulares)}</section>` : ""}
${PROMO}
${["GR", "PR", "SL"].filter((k) => g[k].length).map((k) => `<section id="${k.toLowerCase()}"><h2>${{ GR: "Grandes recorridos (GR)", PR: "Pequeños recorridos (PR)", SL: "Senderos locales (SL)" }[k]}</h2>${lista(g[k])}</section>`).join("\n")}
<p class="nota">Datos de los senderos homologados © FEDME, del Centro de Descargas del CNIG (CC BY 4.0), consultados el ${hoy.split("-").reverse().map(Number).join("/")}. El tiempo es una estimación andando y sin paradas. Antes de salir, comprueba el estado del sendero en la información oficial.</p>`;
  mkdirSync(join(aqui, s), { recursive: true });
  writeFileSync(join(aqui, s, "index.html"), pagina({
    url: `/senderos/${s}/`, titulo: `Rutas de senderismo en ${p}: ${n0(l.length)} senderos homologados | Ivaruta`, h1: `Rutas de senderismo en ${p}`,
    desc: `${cuantos(l.length, "sendero homologado", "senderos homologados")} en ${donde}, con mapa, distancia, desnivel, tiempo y GPX gratis. GR, PR y SL, fáciles y circulares.`,
    entrada: `${cuantos(l.length, "sendero homologado", "senderos homologados")}, con su mapa, su perfil y el GPX para descargar gratis.`,
    migas: [["Ivaruta", "/"], ["Senderos", "/senderos/"], [p, `/senderos/${s}/`]], cuerpo,
    extra: `<link rel="stylesheet" href="/lib/leaflet/leaflet.css">\n`,
    fin: `<script src="/lib/leaflet/leaflet.js"></script>\n<script type="application/json" id="puntos">${JSON.stringify(puntos).replaceAll("<", "\\u003c")}</script>\n<script src="/senderos/mapa.js"></script>\n`,
  }));
}

const porComunidad = [...Map.groupBy(con, (x) => x.l.find((r) => r.community)?.community ?? "Otras")].sort((a, b) => a[0].localeCompare(b[0], "es"));
writeFileSync(join(aqui, "index.html"), pagina({
  url: "/senderos/", titulo: "Senderos homologados de España por provincias: GR, PR y SL | Ivaruta", h1: "Senderos de España, provincia a provincia",
  desc: `Más de ${n0(Math.floor(rutas.length / 100) * 100)} senderos homologados GR, PR y SL de España, ordenados por provincia, con mapa, desnivel, tiempo y GPX gratis.`,
  entrada: `Más de ${n0(Math.floor(rutas.length / 100) * 100)} senderos y etapas homologados. Elige dónde quieres andar.`, migas: [["Ivaruta", "/"], ["Senderos", "/senderos/"]],
  cuerpo: `<div class="comunidades">\n${porComunidad.map(([c, l]) => `<section><h2>${h(c)}</h2><ul>${l.map((x) => `<li><a href="/senderos/${x.s}/">${h(x.p)}</a> <span>${n0(x.l.length)}</span></li>`).join("")}</ul></section>`).join("\n")}\n</div>\n<section class="siglas"><h2>¿Qué significan GR, PR y SL?</h2><p><b>GR, Gran Recorrido:</b> más de 50 km, por etapas. Marcas blancas y rojas.</p><p><b>PR, Pequeño Recorrido:</b> entre 10 y 50 km. Marcas blancas y amarillas.</p><p><b>SL, Sendero Local:</b> menos de 10 km. Marcas blancas y verdes.</p></section>\n${PROMO}${sin.length ? `\n<p class="nota">También hay algún sendero en ${sin.map((x) => h(x.p)).join(", ").replace(/, ([^,]*)$/, " y $1")}. Búscalos por su nombre en <a href="/#rutas">la portada</a>.</p>` : ""}`,
}));

// Portada: los enlaces a cada provincia
const ini = "<!-- provincias -->", finp = "<!-- /provincias -->", portada = readFileSync(join(docs, "index.html"), "utf8");
if (portada.includes(ini)) writeFileSync(join(docs, "index.html"), portada.slice(0, portada.indexOf(ini) + ini.length) + con.map((x) => `<li><a href="/senderos/${x.s}/">${h(x.p)}</a></li>`).join("") + portada.slice(portada.indexOf(finp)));

const urls = ["/", "/senderos/", ...con.map((x) => `/senderos/${x.s}/`), "/privacidad/"];
writeFileSync(join(docs, "sitemap.xml"), `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls.map((u) => `  <url><loc>https://ivaruta.app${u}</loc><lastmod>${hoy}</lastmod></url>`).join("\n")}\n</urlset>\n`);
console.log(con.length, "provincias,", rutas.length, "senderos, sin página:", sin.map((x) => x.p + " " + x.l.length).join(", "), "| sin provincia:", rutas.filter((r) => !r.province).length);
