// =========================================================
// Ivaruta: importar los Caminos de Santiago oficiales, etapa a etapa: los de España y los de Francia y Portugal que llegan a ella
// Fuente: «Caminos de Santiago en Europa», del IGN (https://nco.ign.es/CaminoSantiago/), con las etapas que aportan la
// Federación Española de Asociaciones de Amigos del Camino de Santiago (FEAACS) y las asociaciones de cada país. CC BY 4.0.
//
//   ?modo=lista          -> lee la lista oficial de caminos y apunta en caminos_queue los nuevos y los que han cambiado
//   ?modo=caminos&lote=3 -> importa los siguientes caminos pendientes, cada uno con todas sus etapas
// Todas las llamadas necesitan la cabecera x-import-token.
//
// Códigos: ES03a es el camino y 07a la etapa. Las que acaban en «a» son el recorrido principal; b, c, d… son variantes.
// =========================================================
import { createClient } from "jsr:@supabase/supabase-js@2";
import { iso1A2Code } from "npm:@rapideditor/country-coder@5.3.1";

const CAPA = "https://nco.ign.es/server/rest/services/ccsseu/CaminoSantiagoEuropa/MapServer/0/query";
const WEB = "https://nco.ign.es/CaminoSantiago/";
const ATRIB = "Caminos de Santiago © FEAACS y asociaciones jacobeas europeas, datos del IGN, CC BY 4.0. Trazado simplificado";
const UA = "Ivaruta (importador de los Caminos de Santiago; https://ivaruta.app)";
const MAX_PUNTOS = 400;
const TOLERANCIA_M = 8;
const T = "sde.datos_nco.";

type Pt = { lat: number; lon: number; ele: number };
type SB = ReturnType<typeof createClient>;

const json = (o: unknown, status = 200) =>
  new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });

function dist(a: { lat: number; lon: number }, b: { lat: number; lon: number }): number {
  const R = 6371000, r = Math.PI / 180;
  const dLat = (b.lat - a.lat) * r, dLon = (b.lon - a.lon) * r;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(h));
}
function longitud(pts: Pt[]): number {
  let d = 0;
  for (let i = 1; i < pts.length; i++) d += dist(pts[i - 1], pts[i]);
  return d;
}
/** Douglas-Peucker en metros planos: quita puntos que se desvían menos de «tol» metros del trazado. */
function simplificar(pts: Pt[], tol: number): Pt[] {
  if (pts.length < 3) return pts;
  const k = Math.cos(pts[pts.length >> 1].lat * Math.PI / 180) * 111320;
  const x = Float64Array.from(pts, (p) => p.lon * k), y = Float64Array.from(pts, (p) => p.lat * 110540);
  const keep = new Uint8Array(pts.length);
  keep[0] = keep[pts.length - 1] = 1;
  const pila: number[] = [0, pts.length - 1];
  const tol2 = tol * tol;
  while (pila.length) {
    const j = pila.pop()!, i = pila.pop()!;
    const bx = x[j] - x[i], by = y[j] - y[i], l2 = bx * bx + by * by;
    let dMax = 0, idx = -1;
    for (let q = i + 1; q < j; q++) {
      const px = x[q] - x[i], py = y[q] - y[i];
      const t = l2 ? Math.max(0, Math.min(1, (px * bx + py * by) / l2)) : 0;
      const dx = px - t * bx, dy = py - t * by, d = dx * dx + dy * dy;
      if (d > dMax) { dMax = d; idx = q; }
    }
    if (dMax > tol2 && idx > 0) { keep[idx] = 1; pila.push(i, idx, idx, j); }
  }
  return pts.filter((_, q) => keep[q]);
}
function aligerar(entrada: Pt[], metros: number): Pt[] {
  const max = Math.min(3000, Math.max(MAX_PUNTOS, Math.round(metros / 100)));
  let pts = simplificar(entrada, TOLERANCIA_M);
  for (let tol = TOLERANCIA_M * 2; pts.length > max && tol < 2000; tol *= 2) pts = simplificar(pts, tol);
  return pts;
}
function dificultad(km: number, desnivel: number): number {
  const s = km + desnivel / 100;
  return s < 10 ? 1 : s < 18 ? 2 : s < 28 ? 3 : s < 40 ? 4 : 5;
}
function tiempo(km: number, sube: number, baja: number): number {
  const h = km / 4, v = sube / 400 + baja / 600; // método MIDE simplificado
  return Math.round((Math.max(h, v) + Math.min(h, v) / 2) * 3600);
}

/**
 * Altitudes imposibles (el dato oficial trae rellenos como -9999, -227 o 5112, y ceros sueltos tierra adentro):
 * se sustituyen por las de los puntos vecinos. Devuelve false si faltan demasiadas para fiarse.
 */
function arreglaAltitud(pts: Pt[]): boolean {
  const orden = pts.map((p) => p.ele).filter((e) => e > -30 && e < 3500).sort((a, b) => a - b);
  if (!orden.length) return false;
  const mediana = orden[orden.length >> 1];
  const mala = pts.map((p) => !(p.ele > -30 && p.ele < 3500) || (p.ele === 0 && mediana > 50));
  const malas = mala.filter(Boolean).length;
  if (pts.every((p, i) => mala[i] || p.ele === 0) || malas > pts.length * 0.3) return false;
  if (malas) {
    let i = 0;
    while (i < pts.length) {
      if (!mala[i]) { i++; continue; }
      let j = i;
      while (j < pts.length && mala[j]) j++;
      const a = i > 0 ? pts[i - 1].ele : pts[j].ele, b = j < pts.length ? pts[j].ele : a;
      for (let q = i; q < j; q++) pts[q].ele = a + (b - a) * (q - i + 1) / (j - i + 1);
      i = j;
    }
  }
  return true;
}

// ---------- Nombres ----------
/** Nombres que se entienden mejor que los de la lista oficial (que trae alguna errata). El resto se deja como viene. */
const NOMBRES: Record<string, string> = {
  ES04a: "Vía de la Plata - Camino Mozárabe", ES20a: "Camino Vasco del Interior", ES21a: "Camino Castellano-Aragonés", ES40a: "Ruta del Mar de Arousa y Río Ulla",
  FR01a: "Via Turonensis París - Tours por Chartres", FR01b: "Via Turonensis París - Tours por Orleans", FR01c: "Via Turonensis Tours - Saint-Jean-Pied-de-Port",
  FR02a: "Via Lemovicensis Vézelay - Gargilesse por Bourges", FR02b: "Via Lemovicensis Vézelay - Gargilesse por Nevers", FR02c: "Via Lemovicensis Gargilesse - Ostabat",
  FR03a: "Via Podiensis Le Puy - Saint-Jean-Pied-de-Port", FR04a: "Via Tolosana Arles - Somport", FR05a: "Voie des Piémonts", FR12a: "Voie du Littoral Royan - Irun", FR45a: "Voie d'Arudy - Somport",
  PT01a: "Caminho Português Central Lisboa - Tui", PT03a: "Caminho Português da Costa",
};
const limpia = (s: string): string => (s ?? "").replace(/\s+/g, " ").trim();
const nombreCamino = (id: string, n: string): string => NOMBRES[id] ?? limpia(n);
/** «Variante-Pradela», «variante - Opcao Alpriate», «variant-Seyssel»… → «Variante Pradela». */
function nombreEtapa(n: string): { nombre: string; variante: boolean } {
  let t = limpia(n);
  const m = t.match(/^(variante?|alternativa)(?=[\s-])\s*-?\s*/i);
  if (m) { t = t.slice(m[0].length); return { nombre: ("Variante " + t).trim(), variante: true }; }
  return { nombre: t.charAt(0).toUpperCase() + t.slice(1), variante: false };
}

/**
 * Los caminos que entran: todos los de España y, de Francia y Portugal, los que llegan hasta ella y empalman con uno de aquí,
 * más las cuatro vías históricas francesas enteras (París, Vézelay, Le Puy y Arles). El servicio del IGN trae además el resto de Europa.
 */
const DE_FUERA = new Set(["FR01a", "FR01b", "FR01c", "FR02a", "FR02b", "FR02c", "FR03a", "FR04a", "FR05a", "FR12a", "FR45a", "FR66a", "PT01a", "PT02a", "PT03a", "PT06a", "PT07a"]);
const entra = (camino: string) => camino.startsWith("ES") || DE_FUERA.has(camino);

const paises = new Intl.DisplayNames(["es"], { type: "region" });

// ---------- Servicio del IGN ----------
async function consulta(p: Record<string, string>): Promise<any[]> {
  const r = await fetch(CAPA, {
    method: "POST", body: new URLSearchParams({ f: "json", ...p }),
    headers: { "User-Agent": UA }, signal: AbortSignal.timeout(60000),
  });
  if (!r.ok) throw new Error("El IGN respondió " + r.status);
  const j = await r.json();
  if (j.error) throw new Error("El IGN respondió: " + JSON.stringify(j.error).slice(0, 200));
  return j.features ?? [];
}

/** Paso 1: qué caminos hay y cuáles han cambiado. */
async function lista(sb: SB) {
  const campos = ["CST.id_camino", "CST.id_etapa", "CST.nombre", "CST.longitud", "CST.fecha_edi", "cst_camino.nombre", "cst_camino.validado"].map((c) => T + c);
  const filas = (await consulta({ where: "1=1", outFields: campos.join(","), returnGeometry: "false", orderByFields: T + "CST.objectid" })).map((f) => campos.map((c) => f.attributes[c]));
  const caminos = new Map<string, any[]>();
  for (const f of filas) if (f[0] && f[6] === 1 && entra(f[0])) caminos.set(f[0], [...(caminos.get(f[0]) ?? []), f]); // los que el IGN aún no ha validado no entran
  if (filas.length < 1500 || caminos.size < 60) throw new Error(`lista incompleta (${filas.length} etapas): no se cambia nada`);
  const firma = async (l: any[]) => {
    const h = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(JSON.stringify(l.map((f) => f.slice(1, 6)))));
    return [...new Uint8Array(h)].slice(0, 10).map((b) => b.toString(16).padStart(2, "0")).join("");
  };
  const { data: ya, error } = await sb.from("caminos_queue").select("camino, firma");
  if (error) throw new Error(error.message);
  const prev = new Map((ya ?? []).map((x: any) => [x.camino, x.firma]));
  const cambios: any[] = [];
  for (const [camino, l] of caminos) {
    const s = await firma(l);
    if (prev.get(camino) !== s) cambios.push({ camino, nombre: nombreCamino(camino, l[0][5]), etapas: l.length, firma: s, status: "pending", info: null, updated_at: new Date().toISOString() });
  }
  if (cambios.length) { const { error: e } = await sb.from("caminos_queue").upsert(cambios, { onConflict: "camino" }); if (e) throw new Error(e.message); }
  const retirados = [...prev.keys()].filter((c) => !caminos.has(c));
  for (const c of retirados) {
    await sb.from("trails").delete().eq("source", "camino").like("external_id", `camino:${c}-%`);
    await sb.from("caminos_queue").delete().eq("camino", c);
  }
  return { caminos: caminos.size, etapas: [...caminos.values()].reduce((n, l) => n + l.length, 0), nuevosOActualizados: cambios.length, retirados: retirados.length };
}

type Etapa = { codigo: string; num: number; principal: boolean; nombre: string; variante: boolean; km: number; pts: Pt[]; recortada?: boolean };

/** Algunas etapas están dibujadas al revés de como se andan. Se elige el sentido con el que cada una empieza donde acaba la anterior. */
function orienta(etapas: Etapa[]): number {
  const p = etapas.filter((e) => e.principal);
  let vueltas = 0;
  const gira = (e: Etapa) => { e.pts.reverse(); vueltas++; };
  if (p.length > 1) {
    const ini = (e: Etapa, r: number) => r ? e.pts[e.pts.length - 1] : e.pts[0];
    const fin = (e: Etapa, r: number) => r ? e.pts[0] : e.pts[e.pts.length - 1];
    // Dar la vuelta cuesta 300 m: solo se hace si de verdad encaja mejor. Un salto de más de 60 km cuenta como 60
    let coste = [0, 300];
    const de: number[][] = [];
    for (let i = 1; i < p.length; i++) {
      const sig = [0, 0], d = [0, 0];
      for (const r of [0, 1]) {
        const c = [0, 1].map((a) => coste[a] + Math.min(60000, dist(fin(p[i - 1], a), ini(p[i], r))));
        d[r] = c[1] < c[0] ? 1 : 0; sig[r] = c[d[r]] + (r ? 300 : 0);
      }
      de.push(d); coste = sig;
    }
    let r = coste[1] < coste[0] ? 1 : 0;
    for (let i = p.length - 1; i >= 0; i--) { const este = r; if (i > 0) r = de[i - 1][este]; if (este) gira(p[i]); }
  }
  // Las variantes, en el mismo sentido que su etapa
  for (const v of etapas.filter((e) => !e.principal)) {
    const m = p.find((e) => e.num === v.num);
    if (!m) continue;
    const a = m.pts[0], b = m.pts[m.pts.length - 1], i = v.pts[0], f = v.pts[v.pts.length - 1];
    if (dist(f, a) + dist(i, b) + 300 < dist(i, a) + dist(f, b)) gira(v);
  }
  return vueltas;
}

/** «Lubian-A Gudiña» → [«Lubian», «A Gudiña»]. El guion separa pueblos solo si va igual por los dos lados. */
const tramos = (nombre: string) => nombre.split(/ - |(?<! )-(?! )/).map((s) => s.trim());

/** Lo que «orienta» no puede saber (variantes sueltas, la última etapa): si los pueblos del nombre están justo en el otro extremo, se gira. */
async function orientaPorPueblos(sb: SB, etapas: Etapa[]): Promise<number> {
  const conDos = etapas.filter((e) => !e.variante && tramos(e.nombre).length === 2);
  const nombres = [...new Set(conDos.flatMap((e) => tramos(e.nombre)))];
  if (!nombres.length) return 0;
  const { data } = await sb.from("places").select("name, lat, lon").in("name", nombres).limit(1000);
  let vueltas = 0;
  for (const e of conDos) {
    const ini = e.pts[0], fin = e.pts[e.pts.length - 1], [a, z] = tramos(e.nombre);
    const cerca = (n: string, p: Pt) => Math.min(Infinity, ...(data ?? []).filter((l: any) => l.name === n).map((l: any) => dist(p, l)));
    // Un pueblo a menos de 3 km del extremo contrario y bastante más lejos del suyo
    const mal = (cerca(a, fin) < 3000 && cerca(a, fin) + 1500 < cerca(a, ini)) || (cerca(z, ini) < 3000 && cerca(z, ini) + 1500 < cerca(z, fin));
    const bien = (cerca(a, ini) < 3000 && cerca(a, ini) + 1500 < cerca(a, fin)) || (cerca(z, fin) < 3000 && cerca(z, fin) + 1500 < cerca(z, ini));
    if (mal && !bien) { e.pts.reverse(); vueltas++; }
  }
  return vueltas;
}

/** Alguna etapa trae pegado un trozo de más antes de su salida (va, vuelve y entonces empieza). Si pasa justo por donde acaba la anterior, se corta ahí. */
function recorta(etapas: Etapa[]): number {
  const p = etapas.filter((e) => e.principal);
  let cortes = 0;
  for (let i = 1; i < p.length; i++) {
    const e = p[i], sitio = p[i - 1].pts[p[i - 1].pts.length - 1];
    if (dist(sitio, e.pts[0]) < 1500) continue;
    let k = 0;
    for (let q = 1; q < e.pts.length; q++) if (dist(sitio, e.pts[q]) < dist(sitio, e.pts[k])) k = q;
    if (dist(sitio, e.pts[k]) < 150 && k < e.pts.length - 1) { e.pts = e.pts.slice(k); e.recortada = true; cortes++; }
  }
  return cortes;
}

async function importa(sb: SB, camino: string): Promise<string> {
  const campos = ["CST.id_etapa", "CST.nombre", "CST.longitud", "cst_camino.nombre", "cst_camino.t_camino"].map((c) => T + c);
  const crudas = await consulta({
    where: `${T}CST.id_camino='${camino.replace(/'/g, "")}'`, outFields: campos.join(","), returnGeometry: "true", returnZ: "true",
    outSR: "4326", geometryPrecision: "6", orderByFields: T + "CST.objectid",
  });
  if (!crudas.length) throw new Error("sin etapas");
  const porMar = crudas[0].attributes[campos[4]] === "M";
  const ref = nombreCamino(camino, crudas[0].attributes[campos[3]]);
  const vistos = new Map<string, number>();
  const etapas: Etapa[] = [];
  for (const f of crudas) {
    const [cod, nom, km] = campos.map((c) => f.attributes[c]);
    const pts: Pt[] = [];
    for (const l of f.geometry?.paths ?? []) for (const [lon, lat, z] of l) {
      const u = pts[pts.length - 1];
      if (!u || u.lat !== lat || u.lon !== lon) pts.push({ lat, lon, ele: porMar ? 0 : Number.isFinite(z) ? z : NaN });
    }
    if (pts.length < 2) continue;
    const n = (vistos.get(cod) ?? 0) + 1; vistos.set(cod, n);
    etapas.push({ codigo: n > 1 ? `${cod}-${n}` : cod, num: parseInt(cod), principal: /a$/.test(cod), ...nombreEtapa(nom), km, pts });
  }
  etapas.sort((a, b) => a.codigo < b.codigo ? -1 : 1); // el servicio no las da en orden, y «orienta» compara cada una con la anterior
  const vueltas = orienta(etapas) + await orientaPorPueblos(sb, etapas), cortes = recorta(etapas);
  const filas: any[] = [];
  let sinAltitud = 0;
  for (const e of etapas) {
    const conAltitud = !porMar && arreglaAltitud(e.pts);
    if (!conAltitud) { for (const p of e.pts) p.ele = 0; if (!porMar) sinAltitud++; }
    const metros = longitud(e.pts);
    let sube = 0, baja = 0, r = e.pts[0].ele, alto = -Infinity, bajo = Infinity;
    for (const p of e.pts) {
      if (p.ele > alto) alto = p.ele; if (p.ele < bajo) bajo = p.ele;
      if (p.ele - r >= 5) { sube += p.ele - r; r = p.ele; } else if (r - p.ele >= 5) { baja += r - p.ele; r = p.ele; }
    }
    const pts = aligerar(e.pts, metros), ini = pts[0], fin = pts[pts.length - 1], km = metros / 1000;
    // Dónde empieza: provincia y pueblo si es en España; si no, el país
    const pais = iso1A2Code([ini.lon, ini.lat], { level: "country" }) as string | null;
    const partes = tramos(e.nombre);
    let pueblo: string | null = e.variante || partes.length !== 2 ? null : partes[0], provincia: string | null = null, comunidad: string | null = null;
    if (pais === "ES") {
      let l: any = null, d = Infinity;
      for (const r of [0.15, 0.6]) { // en Cáceres y en Lorca hay huecos grandes en la lista de pueblos
        const { data: cerca } = await sb.from("places").select("name, lat, lon, province, community")
          .gte("lat", ini.lat - r).lte("lat", ini.lat + r).gte("lon", ini.lon - r * 1.3).lte("lon", ini.lon + r * 1.3).limit(400);
        for (const x of cerca ?? []) { const y = dist(ini, x); if (y < d) { d = y; l = x; } }
        if (l) break;
      }
      provincia = l?.province ?? null; comunidad = l?.community ?? null; pueblo ??= d < 15000 ? l?.name : null;
    } else { provincia = pais ? paises.of(pais) ?? null : null; comunidad = provincia; }
    const etapa = `${e.num}${e.codigo.replace(/^\d+/, "").replace(/^a$/, "").replace(/-.*$/, "")}`;
    const sola = etapas.length === 1;
    const largo = `${e.recortada ? "Longitud" : "Longitud oficial"}: ${(e.recortada ? km : +e.km).toLocaleString("es-ES", { maximumFractionDigits: 1 })} km`;
    filas.push({
      user_id: null,
      name: (sola ? e.nombre : `Etapa ${etapa}. ${e.nombre}`).slice(0, 120),
      description: porMar
        ? `${ref}. Camino de Santiago por mar: es una travesía en barco, no se hace a pie. ${largo}.`
        : `${ref}${sola ? "" : `, etapa ${etapa}`}. Camino de Santiago oficial. ${largo}. El trazado es una ayuda: sigue siempre las flechas y la señalización sobre el terreno.`,
      activity: porMar ? "boat" : "hiking",
      difficulty: porMar ? 1 : dificultad(km, sube),
      distance_m: Math.round(metros), elev_gain_m: Math.round(sube), elev_loss_m: Math.round(baja),
      max_ele_m: conAltitud ? Math.round(alto) : 0, min_ele_m: conAltitud ? Math.round(bajo) : 0,
      moving_time_s: porMar ? 0 : tiempo(km, sube, baja), total_time_s: porMar ? 0 : tiempo(km, sube, baja),
      circular: dist(ini, fin) < 300 && metros > 2000,
      start_lat: ini.lat, start_lon: ini.lon, is_public: true,
      points: pts.map((p) => ({ lat: +p.lat.toFixed(5), lon: +p.lon.toFixed(5), ele: Math.round(p.ele), time: 0 })),
      waypoints: [],
      source: "camino", trail_type: "CS", ref: ref.slice(0, 80), province: provincia, community: comunidad, town: pueblo,
      operator: "FEAACS", source_url: WEB, attribution: ATRIB, external_id: `camino:${camino}-${e.codigo}`,
      needs_elevation: !conAltitud && !porMar, updated_at: new Date().toISOString(),
    });
  }
  for (let i = 0; i < filas.length; i += 15) {
    const { error } = await sb.from("trails").upsert(filas.slice(i, i + 15), { onConflict: "external_id" });
    if (error) throw new Error(error.message);
  }
  // Etapas que ya no están en el dato oficial
  const { data: ya } = await sb.from("trails").select("id, external_id").eq("source", "camino").like("external_id", `camino:${camino}-%`);
  const actuales = new Set(filas.map((f) => f.external_id));
  const sobran = (ya ?? []).filter((x: any) => !actuales.has(x.external_id)).map((x: any) => x.id);
  if (sobran.length) await sb.from("trails").delete().in("id", sobran);
  return `${filas.length} etapas, ${vueltas} giradas, ${cortes} recortadas, ${sinAltitud} sin altitud, ${sobran.length} retiradas`;
}

/** Paso 2: los siguientes caminos pendientes. */
async function caminos(sb: SB, lote: number) {
  const { data: cola, error } = await sb.from("caminos_queue").select("camino").eq("status", "pending").order("camino").limit(lote);
  if (error) throw new Error(error.message);
  const hechos: string[] = [];
  for (const { camino } of cola ?? []) {
    let status = "done", info = "";
    try { info = await importa(sb, camino); } catch (e) { status = "error"; info = String(e).slice(0, 300); }
    await sb.from("caminos_queue").update({ status, info, updated_at: new Date().toISOString() }).eq("camino", camino);
    hechos.push(`${camino}: ${info}`);
  }
  const { count } = await sb.from("caminos_queue").select("camino", { count: "exact", head: true }).eq("status", "pending");
  return { hechos, pendientes: count ?? 0 };
}

Deno.serve(async (req) => {
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data: tok } = await sb.from("app_secrets").select("value").eq("name", "import_token").maybeSingle();
  if (!tok?.value || req.headers.get("x-import-token") !== tok.value) return json({ error: "no autorizado" }, 401);
  const u = new URL(req.url);
  const modo = u.searchParams.get("modo") ?? "";
  const lote = Math.max(1, Math.min(10, Number(u.searchParams.get("lote") ?? "3")));
  try {
    if (modo === "lista") return json(await lista(sb));
    if (modo === "caminos") return json(await caminos(sb, lote));
    return json({ error: "modo desconocido (lista, caminos)" }, 400);
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});
