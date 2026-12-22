// =========================================================
// Ivaruta: importar los senderos homologados oficiales (GR, PR, SL) de la FEDME
// Fuente: «Senderos FEDME», Centro de Descargas del CNIG (IGN). Licencia CC BY 4.0 FEDME.
// Cada archivo es una etapa completa (o el sendero entero si no tiene etapas), con altitudes.
//
//   ?modo=lista          -> lee la lista oficial de archivos KML y la guarda en fedme_queue
//   ?modo=kml&lote=20    -> descarga e importa los siguientes archivos pendientes
// Todas las llamadas necesitan la cabecera x-import-token.
// =========================================================
import { createClient } from "jsr:@supabase/supabase-js@2";

const LISTA_URL = "https://centrodedescargas.cnig.es/CentroDescargas/senderos-fedme-kml";
const ATRIB = "Senderos homologados © FEDME, datos del Centro de Descargas del CNIG (IGN), CC BY 4.0";
const MAX_PUNTOS = 400;
const TOLERANCIA_M = 8;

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
function distSeg(p: Pt, a: Pt, b: Pt): number {
  const k = Math.cos(a.lat * Math.PI / 180) * 111320, m = 110540;
  const ax = a.lon * k, ay = a.lat * m, bx = b.lon * k - ax, by = b.lat * m - ay, px = p.lon * k - ax, py = p.lat * m - ay;
  const l2 = bx * bx + by * by;
  const t = l2 ? Math.max(0, Math.min(1, (px * bx + py * by) / l2)) : 0;
  return Math.hypot(px - t * bx, py - t * by);
}
/** Douglas-Peucker: quita puntos que se desvían menos de «tol» metros del trazado. */
function simplificar(pts: Pt[], tol: number): Pt[] {
  if (pts.length < 3) return pts;
  const keep = new Uint8Array(pts.length);
  keep[0] = keep[pts.length - 1] = 1;
  const pila: [number, number][] = [[0, pts.length - 1]];
  while (pila.length) {
    const [i, j] = pila.pop()!;
    let dMax = 0, idx = -1;
    for (let k = i + 1; k < j; k++) { const d = distSeg(pts[k], pts[i], pts[j]); if (d > dMax) { dMax = d; idx = k; } }
    if (dMax > tol && idx > 0) { keep[idx] = 1; pila.push([i, idx], [idx, j]); }
  }
  return pts.filter((_, k) => keep[k]);
}
function aligerar(entrada: Pt[]): Pt[] {
  const max = Math.min(3000, Math.max(MAX_PUNTOS, Math.round(longitud(entrada) / 100)));
  let pts = simplificar(entrada, TOLERANCIA_M);
  for (let tol = TOLERANCIA_M * 2; pts.length > max && tol < 200; tol *= 2) pts = simplificar(entrada, tol);
  return pts;
}
/** Algunos archivos oficiales traen huecos en la altitud (0, -9999 o un valor de relleno) que dan desniveles imposibles. */
function altitudMala(pts: Pt[], sube: number, metros: number): boolean {
  const e = pts.map((p) => p.ele).sort((a, b) => a - b), mediana = e[e.length >> 1];
  return e[0] < -20 || e[e.length - 1] > 3800 || (e[0] <= 0 && mediana > 50 && pts.filter((p) => p.ele === 0).length > 0) || sube > 0.35 * metros;
}
function dificultad(km: number, desnivel: number): number {
  const s = km + desnivel / 100;
  return s < 10 ? 1 : s < 18 ? 2 : s < 28 ? 3 : s < 40 ? 4 : 5;
}
function tiempo(km: number, sube: number, baja: number): number {
  const h = km / 4, v = sube / 400 + baja / 600; // método MIDE simplificado
  return Math.round((Math.max(h, v) + Math.min(h, v) / 2) * 3600);
}
const decodeHtml = (s: string) => s.replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">")
  .replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'").replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n));

/** Paso 1: lista oficial de archivos (una etapa por archivo). */
async function lista(sb: SB) {
  const r = await fetch(LISTA_URL, { headers: { "User-Agent": "Ivaruta (importador de senderos FEDME; https://ivaruta.app)" }, signal: AbortSignal.timeout(90000) });
  if (!r.ok) throw new Error("CNIG respondió " + r.status);
  const html = await r.text();
  const re = /data-th="Archivo"[^>]*>\s*([^<]+?\.kml)\s*<\/td>[\s\S]{0,600}?href="(https:\/\/centrodedescargas\.cnig\.es\/CentroDescargasRWS\/rest\/descargarArchivo\/[^"]+)"/g;
  const filas: any[] = [];
  const vistos = new Set<string>();
  for (const m of html.matchAll(re)) {
    const file = decodeHtml(m[1].trim());
    if (vistos.has(file)) continue; // el mismo archivo no se repite
    vistos.add(file);
    filas.push({ file, url: m[2], status: "pending", updated_at: new Date().toISOString() });
  }
  if (filas.length < 1000) throw new Error(`lista incompleta (${filas.length} archivos): no se cambia nada`);
  // Nuevos: pendientes. Existentes: se vuelven a importar solo si ha cambiado el enlace (archivo actualizado)
  const { data: ya } = await sb.from("fedme_queue").select("file, url");
  const prev = new Map((ya ?? []).map((x: any) => [x.file, x.url]));
  const cambios = filas.filter((f) => prev.get(f.file) !== f.url);
  for (let i = 0; i < cambios.length; i += 500) {
    const { error } = await sb.from("fedme_queue").upsert(cambios.slice(i, i + 500), { onConflict: "file" });
    if (error) throw new Error(error.message);
  }
  // Etapas que ya no están en la lista oficial: se quitan de Ivaruta
  const actuales = new Set(filas.map((f) => f.file));
  const retiradas = [...prev.keys()].filter((f) => !actuales.has(f));
  for (const f of retiradas) {
    await sb.from("trails").delete().eq("external_id", "fedme:" + f.replace(/\.kml$/, ""));
    await sb.from("fedme_queue").delete().eq("file", f);
  }
  return { archivos: filas.length, nuevosOActualizados: cambios.length, retirados: retiradas.length };
}

function tipoYRef(file: string, nombre: string): { tipo: string; ref: string } {
  const tipo = file.slice(0, 2).toUpperCase();
  // «GR-1. Etapa 01. …» -> «GR 1»; «PR-AB 1. …» -> «PR-AB 1»
  let ref = (nombre.split(/\.\s/)[0] || "").trim();
  if (!/^(GR|PR|SL)/i.test(ref)) ref = file.split("-").slice(3, 6).join(" ").toUpperCase();
  ref = ref.replace(/^GR-(\d)/i, "GR $1").replace(/\s+/g, " ");
  return { tipo, ref };
}

/** Paso 2: descarga e importa unos pocos archivos. */
async function kml(sb: SB, lote: number) {
  const { data: cola, error } = await sb.from("fedme_queue").select("file, url").eq("status", "pending").order("file").limit(lote);
  if (error) throw new Error(error.message);
  let guardados = 0;
  for (const c of cola ?? []) {
    const marcar = (status: string, info?: string) =>
      sb.from("fedme_queue").update({ status, info: info ?? null, updated_at: new Date().toISOString() }).eq("file", c.file);
    try {
      const r = await fetch(c.url, { headers: { "User-Agent": "Ivaruta (importador de senderos FEDME; https://ivaruta.app)" }, signal: AbortSignal.timeout(30000) });
      if (!r.ok) { await marcar("error", "HTTP " + r.status); continue; }
      const txt = await r.text();
      const dato = (n: string) => decodeHtml((txt.match(new RegExp(`<SimpleData name="${n}">([^<]*)</SimpleData>`)) ?? [])[1] ?? "").trim();
      const id = dato("id") || c.file.replace(/\.kml$/, "");
      const nombre = dato("nombre") || c.file;
      // Todas las líneas del archivo, unidas en orden (normalmente es una sola)
      const lineas = [...txt.matchAll(/<coordinates>([\s\S]*?)<\/coordinates>/g)].map((m) =>
        m[1].trim().split(/\s+/).map((t) => { const [lon, lat, ele] = t.split(",").map(Number); return { lat, lon, ele: Number.isFinite(ele) ? ele : 0 }; })
          .filter((p) => Number.isFinite(p.lat) && Number.isFinite(p.lon)));
      const crudo: Pt[] = [];
      for (const l of lineas) {
        if (crudo.length && l.length && dist(crudo[crudo.length - 1], l[l.length - 1]) < dist(crudo[crudo.length - 1], l[0])) l.reverse();
        crudo.push(...l);
      }
      if (crudo.length < 2) { await marcar("skip", "sin trazado"); continue; }
      const metros = longitud(crudo);
      // Desnivel con el trazado completo (umbral de 5 m para no sumar ruido)
      let sube = 0, baja = 0, refEle = crudo[0].ele;
      let conAltitud = crudo.some((p) => p.ele !== 0);
      if (conAltitud) for (const p of crudo) {
        if (p.ele - refEle >= 5) { sube += p.ele - refEle; refEle = p.ele; } else if (refEle - p.ele >= 5) { baja += refEle - p.ele; refEle = p.ele; }
      }
      // Sin altitud fiable se guarda sin ella y el importador la calcula después con un modelo del terreno
      if (conAltitud && altitudMala(crudo, sube, metros)) { conAltitud = false; sube = 0; baja = 0; for (const p of crudo) p.ele = 0; }
      const pts = aligerar(crudo);
      const ini = pts[0], fin = pts[pts.length - 1];
      const { data: cerca } = await sb.from("places").select("name, lat, lon, province, community")
        .gte("lat", ini.lat - 0.15).lte("lat", ini.lat + 0.15).gte("lon", ini.lon - 0.2).lte("lon", ini.lon + 0.2).limit(400);
      let lugar: any = null, dLugar = Infinity;
      for (const l of cerca ?? []) { const d = dist(ini, l); if (d < dLugar) { dLugar = d; lugar = l; } }
      const km = metros / 1000;
      const { tipo, ref } = tipoYRef(c.file, nombre);
      const eles = pts.map((p) => p.ele);
      const { error: e2 } = await sb.from("trails").upsert({
        user_id: null,
        name: nombre.slice(0, 120),
        description: `${tipo === "GR" ? "Sendero de Gran Recorrido" : tipo === "PR" ? "Sendero de Pequeño Recorrido" : "Sendero Local"} homologado ${ref}. ` +
          `Longitud oficial: ${dato("longitud") || km.toFixed(2)} km. Comprueba siempre la señalización sobre el terreno.`,
        activity: "hiking",
        difficulty: dificultad(km, sube),
        distance_m: Math.round(metros),
        elev_gain_m: Math.round(sube),
        elev_loss_m: Math.round(baja),
        max_ele_m: conAltitud ? Math.max(...eles) : 0,
        min_ele_m: conAltitud ? Math.min(...eles) : 0,
        moving_time_s: tiempo(km, sube, baja),
        total_time_s: tiempo(km, sube, baja),
        circular: dist(ini, fin) < 300,
        start_lat: ini.lat,
        start_lon: ini.lon,
        is_public: true,
        points: pts.map((p) => ({ lat: +p.lat.toFixed(5), lon: +p.lon.toFixed(5), ele: Math.round(p.ele), time: 0 })),
        waypoints: [],
        source: "fedme",
        trail_type: tipo,
        ref,
        province: lugar?.province ?? null,
        community: lugar?.community ?? null,
        town: dLugar < 15000 ? lugar?.name : null,
        operator: "FEDME",
        source_url: "https://centrodedescargas.cnig.es/CentroDescargas/senderos-fedme",
        attribution: ATRIB,
        external_id: "fedme:" + id,
        needs_elevation: !conAltitud,
        updated_at: new Date().toISOString(),
      }, { onConflict: "external_id" });
      if (e2) { await marcar("error", e2.message); continue; }
      await marcar("done");
      guardados++;
    } catch (e) {
      await marcar("error", String(e).slice(0, 200));
    }
  }
  const { count } = await sb.from("fedme_queue").select("file", { count: "exact", head: true }).eq("status", "pending");
  return { procesados: cola?.length ?? 0, guardados, pendientes: count ?? 0 };
}

Deno.serve(async (req) => {
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data: tok } = await sb.from("app_secrets").select("value").eq("name", "import_token").maybeSingle();
  if (!tok?.value || req.headers.get("x-import-token") !== tok.value) return json({ error: "no autorizado" }, 401);
  const u = new URL(req.url);
  const modo = u.searchParams.get("modo") ?? "";
  const lote = Math.max(1, Math.min(40, Number(u.searchParams.get("lote") ?? "20")));
  try {
    if (modo === "lista") return json(await lista(sb));
    if (modo === "kml") return json(await kml(sb, lote));
    return json({ error: "modo desconocido (lista, kml)" }, 400);
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});
