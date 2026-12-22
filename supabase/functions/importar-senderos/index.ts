// =========================================================
// Ivaruta: importar senderos homologados (GR, PR, SL) de toda España
// Fuente: OpenStreetMap (© colaboradores de OpenStreetMap, ODbL) vía Overpass API.
// Altitudes: Open-Meteo Elevation API (Copernicus DEM GLO-90, CC BY 4.0).
//
// Se trabaja en trozos pequeños (límites del plan gratuito):
//   ?modo=lista&provincia=ES-GR    -> guarda la lista de senderos y pueblos de la provincia (código ISO 3166-2)
//   ?modo=geom&lote=6              -> descarga el trazado de los siguientes senderos pendientes
//   ?modo=altitud&lote=6           -> calcula altitudes y desnivel de las rutas pendientes
// Todas las llamadas necesitan la cabecera x-import-token.
// =========================================================
import { createClient } from "jsr:@supabase/supabase-js@2";

// Las 52 provincias están en la tabla import_provinces (código ISO, nombre, comunidad)
// Servidores públicos de Overpass (se prueban por turnos; si uno no contesta, se pasa al siguiente)
const OVERPASS = [
  "https://overpass-api.de/api/interpreter",
  "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
  "https://overpass.private.coffee/api/interpreter",
  "https://overpass.kumi.systems/api/interpreter",
];
const ATRIB_OSM = "© colaboradores de OpenStreetMap (ODbL), altitudes: Copernicus DEM vía Open-Meteo (CC BY 4.0)";
const MAX_PUNTOS = 400;   // mínimo tras simplificar; las rutas largas tienen más (10 por km, hasta 3000)
const TOLERANCIA_M = 8;   // Douglas-Peucker: se quitan puntos que se desvían menos de 8 m

type Pt = { lat: number; lon: number; ele?: number };
type SB = ReturnType<typeof createClient>;

const json = (o: unknown, status = 200) =>
  new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });

function dist(a: Pt, b: Pt): number {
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

/** Une los tramos (ways) de la relación en una sola línea, girándolos para que encajen. */
function encadenar(tramos: Pt[][]): Pt[] {
  const resto = tramos.filter((t) => t.length >= 2).map((t) => [...t]);
  if (!resto.length) return [];
  const linea = resto.shift()!;
  if (resto.length) {
    const s = resto[0];
    const dFin = Math.min(dist(linea[linea.length - 1], s[0]), dist(linea[linea.length - 1], s[s.length - 1]));
    const dIni = Math.min(dist(linea[0], s[0]), dist(linea[0], s[s.length - 1]));
    if (dIni < dFin) linea.reverse();
  }
  while (resto.length) {
    const fin = linea[linea.length - 1];
    let mejor = 0, girar = false, dMejor = Infinity;
    for (let i = 0; i < resto.length; i++) {
      const t = resto[i];
      const a = dist(fin, t[0]), b = dist(fin, t[t.length - 1]);
      if (a < dMejor) { dMejor = a; mejor = i; girar = false; }
      if (b < dMejor) { dMejor = b; mejor = i; girar = true; }
    }
    const t = resto.splice(mejor, 1)[0];
    if (girar) t.reverse();
    for (let i = dist(fin, t[0]) < 1 ? 1 : 0; i < t.length; i++) linea.push(t[i]);
  }
  return linea;
}

/** Distancia en metros de p al segmento a-b (aproximación plana, válida a escala de sendero). */
function distSeg(p: Pt, a: Pt, b: Pt): number {
  const k = Math.cos(a.lat * Math.PI / 180) * 111320, m = 110540;
  const ax = a.lon * k, ay = a.lat * m, bx = b.lon * k - ax, by = b.lat * m - ay, px = p.lon * k - ax, py = p.lat * m - ay;
  const l2 = bx * bx + by * by;
  const t = l2 ? Math.max(0, Math.min(1, (px * bx + py * by) / l2)) : 0;
  return Math.hypot(px - t * bx, py - t * by);
}

/** Simplificación Douglas-Peucker (iterativa, sin recursión). */
function simplificar(pts: Pt[], tol: number): Pt[] {
  if (pts.length < 3) return pts;
  const keep = new Uint8Array(pts.length);
  keep[0] = keep[pts.length - 1] = 1;
  const pila: [number, number][] = [[0, pts.length - 1]];
  while (pila.length) {
    const [i, j] = pila.pop()!;
    let dMax = 0, idx = -1;
    for (let k = i + 1; k < j; k++) {
      const d = distSeg(pts[k], pts[i], pts[j]);
      if (d > dMax) { dMax = d; idx = k; }
    }
    if (dMax > tol && idx > 0) { keep[idx] = 1; pila.push([i, idx], [idx, j]); }
  }
  return pts.filter((_, k) => keep[k]);
}

function aligerar(entrada: Pt[]): Pt[] {
  const max = Math.min(3000, Math.max(MAX_PUNTOS, Math.round(longitud(entrada) / 100)));
  let pts = simplificar(entrada, TOLERANCIA_M);
  for (let tol = TOLERANCIA_M * 2; pts.length > max && tol < 200; tol *= 2) pts = simplificar(entrada, tol);
  if (pts.length <= max) return pts;
  const paso = pts.length / max;
  const out: Pt[] = [];
  for (let i = 0; i < max - 1; i++) out.push(pts[Math.floor(i * paso)]);
  out.push(pts[pts.length - 1]);
  return out;
}

/** GR, PR o SL según la referencia (o el nombre). Rutas como el Camino de Santiago, sin homologación GR/PR/SL, se descartan. */
function tipoDe(ref: string, name?: string): string | null {
  const m = ref.trim().toUpperCase().match(/^(GR|PR|SL)\b/) ?? (name ?? "").toUpperCase().match(/\b(GR|PR|SL)[ -]?[A-Z]{0,3}[ -]?\d/);
  return m ? m[1] : null;
}

function dificultad(km: number, desnivel: number): number {
  const s = km + desnivel / 100;
  if (s < 10) return 1;
  if (s < 18) return 2;
  if (s < 28) return 3;
  if (s < 40) return 4;
  return 5;
}

function tiempo(km: number, sube: number, baja: number): number {
  // Método MIDE simplificado: 4 km/h en llano, 400 m/h subiendo, 600 m/h bajando
  const h = km / 4, v = sube / 400 + baja / 600;
  return Math.round((Math.max(h, v) + Math.min(h, v) / 2) * 3600);
}

async function overpass(query: string): Promise<any> {
  const errores: string[] = [];
  const inicio = Math.floor(Date.now() / 60000) % OVERPASS.length; // cada minuto empieza por un servidor distinto
  for (let n = 0; n < OVERPASS.length; n++) {
    const url = OVERPASS[(inicio + n) % OVERPASS.length];
    try {
      const r = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded", "User-Agent": "Ivaruta/2.0 (importador de senderos)" },
        body: "data=" + encodeURIComponent(query),
        signal: AbortSignal.timeout(30000), // si un servidor no contesta en 30 s, se prueba el siguiente
      });
      if (r.ok) return await r.json();
      errores.push(`${new URL(url).host} ${r.status}`);
    } catch (e) {
      errores.push(`${new URL(url).host} ${String(e).slice(0, 40)}`);
    }
  }
  throw new Error("Overpass no responde: " + errores.join("; "));
}

/** Paso 1: lista de senderos (solo etiquetas, sin trazado) y pueblos de la provincia. */
async function lista(sb: SB, codigo: string) {
  const { data: prov } = await sb.from("import_provinces").select("name, community").eq("code", codigo).maybeSingle();
  if (!prov) throw new Error("provincia no válida: " + codigo);
  const provincia: string = prov.name, comunidad: string = prov.community;
  let data: any;
  try {
    data = await overpass(`[out:json][timeout:28];
area["ISO3166-2"="${codigo}"]->.p;
node["place"~"^(city|town|village)$"](area.p);
out qt;
(
  relation["route"="hiking"]["ref"~"^ *(GR|PR|SL)",i](area.p);
  relation["route"="hiking"]["network"~"^(nwn|rwn|lwn)$"](area.p);
);
out tags qt;`);
  } catch (e) {
    await sb.from("import_provinces").update({ last_error: String(e).slice(0, 300) }).eq("code", codigo);
    throw e;
  }
  const lugares: any[] = [];
  const cola: any[] = [];
  for (const el of data.elements ?? []) {
    if (el.type === "node" && el.tags?.name) {
      lugares.push({ id: el.id, name: el.tags.name, lat: el.lat, lon: el.lon, province: provincia, community: comunidad, kind: el.tags.place });
    } else if (el.type === "relation") {
      const ref = (el.tags?.ref ?? "").trim();
      if (!tipoDe(ref, el.tags?.name)) continue;
      cola.push({ osm_id: el.id, province: provincia, community: comunidad, ref: ref || null, status: "pending", updated_at: new Date().toISOString() });
    }
  }
  for (let i = 0; i < lugares.length; i += 500) {
    const { error } = await sb.from("places").upsert(lugares.slice(i, i + 500), { onConflict: "id" });
    if (error) throw new Error(error.message);
  }
  // Si un sendero ya está en la cola por otra provincia, no se cambia de provincia
  const { data: ya } = await sb.from("trail_import_queue").select("osm_id").in("osm_id", cola.map((c) => c.osm_id));
  const yaSet = new Set((ya ?? []).map((x: any) => x.osm_id));
  const nuevos = cola.filter((c) => !yaSet.has(c.osm_id));
  for (let i = 0; i < nuevos.length; i += 500) {
    const { error } = await sb.from("trail_import_queue").insert(nuevos.slice(i, i + 500));
    if (error) throw new Error(error.message);
  }
  // Los que ya existían se vuelven a poner pendientes para actualizar su trazado
  if (yaSet.size) {
    await sb.from("trail_import_queue").update({ status: "pending", updated_at: new Date().toISOString() })
      .in("osm_id", [...yaSet]).eq("province", provincia);
  }
  await sb.from("import_provinces").update({ listed_at: new Date().toISOString(), last_error: null, trails: cola.length }).eq("code", codigo);
  return { provincia, pueblos: lugares.length, senderos: cola.length, nuevos: nuevos.length };
}

/** Paso 2: trazado de unos pocos senderos pendientes. */
async function geom(sb: SB, lote: number) {
  const { data: cola, error } = await sb.from("trail_import_queue").select("osm_id, province, community")
    .eq("status", "pending").order("osm_id").limit(lote);
  if (error) throw new Error(error.message);
  if (!cola?.length) return { procesados: 0, pendientes: 0 };
  const data = await overpass(`[out:json][timeout:28];relation(id:${cola.map((c: any) => c.osm_id).join(",")});out geom;`); // "out geom" incluye los tramos (members) con sus coordenadas
  const porId = new Map<number, any>();
  for (const el of data.elements ?? []) if (el.type === "relation") porId.set(el.id, el);
  let guardados = 0;
  for (const c of cola) {
    const el = porId.get(c.osm_id);
    const marcar = (status: string, info?: string) =>
      sb.from("trail_import_queue").update({ status, info: info ?? null, updated_at: new Date().toISOString() }).eq("osm_id", c.osm_id);
    if (!el) { await marcar("skip", "no encontrado"); continue; }
    const tags = el.tags ?? {};
    const ref = (tags.ref ?? "").trim();
    const tipo = tipoDe(ref, tags.name);
    const tramos: Pt[][] = (el.members ?? [])
      .filter((m: any) => m.type === "way" && Array.isArray(m.geometry) &&
        !["alternative", "excursion", "approach", "connection", "platform"].includes(m.role))
      .map((m: any) => m.geometry.map((g: any) => ({ lat: g.lat, lon: g.lon })));
    if (!tipo || !tramos.length) { await marcar("skip", "sin tramos propios"); continue; }
    const pts = aligerar(encadenar(tramos));
    const metros = longitud(pts);
    if (pts.length < 2 || metros < 300) { await marcar("skip", "demasiado corto"); continue; }
    const ini = pts[0], fin = pts[pts.length - 1];
    // Pueblo más cercano al inicio (caja de ±0,15° alrededor)
    const { data: cerca } = await sb.from("places").select("name, lat, lon")
      .gte("lat", ini.lat - 0.15).lte("lat", ini.lat + 0.15).gte("lon", ini.lon - 0.15).lte("lon", ini.lon + 0.15).limit(300);
    let pueblo: string | null = null, dPueblo = Infinity;
    for (const l of cerca ?? []) { const d = dist(ini, l); if (d < dPueblo) { dPueblo = d; pueblo = l.name; } }
    const km = metros / 1000;
    const sube = Number(tags.ascent) || 0, baja = Number(tags.descent) || 0;
    const partes = [
      tags.description,
      `Sendero ${tipo === "GR" ? "de Gran Recorrido" : tipo === "PR" ? "de Pequeño Recorrido" : "Local"}${ref ? " " + ref : ""}.`,
      tags.from && tags.to ? `De ${tags.from} a ${tags.to}.` : null,
      tags.operator ? `Gestiona: ${tags.operator}.` : null,
      "Datos: © colaboradores de OpenStreetMap (ODbL). Comprueba siempre la señalización sobre el terreno.",
    ].filter(Boolean);
    const { error: e2 } = await sb.from("trails").upsert({
      user_id: null,
      name: (tags.name || ref || `Sendero ${tipo}`).slice(0, 120),
      description: partes.join(" ").slice(0, 2000),
      activity: "hiking",
      difficulty: dificultad(km, sube),
      distance_m: Math.round(metros),
      elev_gain_m: sube,
      elev_loss_m: baja,
      moving_time_s: tiempo(km, sube, baja),
      total_time_s: tiempo(km, sube, baja),
      circular: tags.roundtrip === "yes" || dist(ini, fin) < 300,
      start_lat: ini.lat,
      start_lon: ini.lon,
      is_public: true,
      points: pts.map((p) => ({ lat: +p.lat.toFixed(5), lon: +p.lon.toFixed(5), ele: 0, time: 0 })),
      waypoints: [],
      source: "osm",
      trail_type: tipo,
      ref: ref || null,
      province: c.province,
      community: c.community,
      town: dPueblo < 15000 ? pueblo : null,
      operator: tags.operator ?? null,
      source_url: `https://www.openstreetmap.org/relation/${el.id}`,
      attribution: ATRIB_OSM,
      external_id: `osm:relation:${el.id}`,
      needs_elevation: true,
      updated_at: new Date().toISOString(),
    }, { onConflict: "external_id" });
    if (e2) { await marcar("error", e2.message); continue; }
    await marcar("done");
    guardados++;
  }
  const { count } = await sb.from("trail_import_queue").select("osm_id", { count: "exact", head: true }).eq("status", "pending");
  return { procesados: cola.length, guardados, pendientes: count ?? 0 };
}

/** Paso 3: altitudes (100 muestras por ruta) y desnivel. */
async function altitud(sb: SB, lote: number) {
  const { data: rutas, error } = await sb.from("trails").select("id, points, distance_m, attribution")
    .eq("needs_elevation", true).limit(lote);
  if (error) throw new Error(error.message);
  let hechas = 0;
  for (const r of rutas ?? []) {
    const pts: Pt[] = r.points ?? [];
    if (pts.length < 2) { await sb.from("trails").update({ needs_elevation: false }).eq("id", r.id); continue; }
    const n = Math.min(100, pts.length);
    const idx = Array.from({ length: n }, (_, i) => Math.round(i * (pts.length - 1) / (n - 1)));
    const url = "https://api.open-meteo.com/v1/elevation?latitude=" +
      idx.map((i) => pts[i].lat.toFixed(5)).join(",") + "&longitude=" + idx.map((i) => pts[i].lon.toFixed(5)).join(",");
    const resp = await fetch(url, { signal: AbortSignal.timeout(20000) }).catch(() => null);
    if (!resp) break;
    if (!resp.ok) break; // límite de peticiones: se seguirá en la próxima llamada
    const ele: number[] = (await resp.json()).elevation ?? [];
    if (ele.length !== n) continue;
    for (let k = 0; k < n - 1; k++) {
      const a = idx[k], b = idx[k + 1];
      for (let i = a; i <= b; i++) {
        const t = b === a ? 0 : (i - a) / (b - a);
        pts[i].ele = Math.round(ele[k] + (ele[k + 1] - ele[k]) * t);
      }
    }
    let sube = 0, baja = 0, ref = ele[0];
    for (const e of ele) {
      if (e - ref >= 5) { sube += e - ref; ref = e; } else if (ref - e >= 5) { baja += ref - e; ref = e; }
    }
    const km = r.distance_m / 1000;
    await sb.from("trails").update({
      points: pts,
      elev_gain_m: Math.round(sube),
      elev_loss_m: Math.round(baja),
      max_ele_m: Math.max(...ele),
      min_ele_m: Math.min(...ele),
      difficulty: dificultad(km, sube),
      moving_time_s: tiempo(km, sube, baja),
      total_time_s: tiempo(km, sube, baja),
      needs_elevation: false,
      attribution: /Copernicus/.test(r.attribution ?? "") ? r.attribution : [r.attribution, "altitudes: Copernicus DEM, vía Open-Meteo (CC BY 4.0)"].filter(Boolean).join("; "),
    }).eq("id", r.id);
    hechas++;
  }
  const { count } = await sb.from("trails").select("id", { count: "exact", head: true }).eq("needs_elevation", true);
  return { hechas, pendientes: count ?? 0 };
}

Deno.serve(async (req) => {
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  // Token guardado en una tabla sin políticas RLS: solo el servidor (service role) puede leerlo
  const { data: tok } = await sb.from("app_secrets").select("value").eq("name", "import_token").maybeSingle();
  if (!tok?.value || req.headers.get("x-import-token") !== tok.value) return json({ error: "no autorizado" }, 401);
  const u = new URL(req.url);
  const modo = u.searchParams.get("modo") ?? "";
  const lote = Math.max(1, Math.min(20, Number(u.searchParams.get("lote") ?? "6")));
  try {
    if (modo === "lista") return json(await lista(sb, (u.searchParams.get("provincia") ?? "").toUpperCase()));
    if (modo === "geom") return json(await geom(sb, lote));
    if (modo === "altitud") return json(await altitud(sb, lote));
    return json({ error: "modo desconocido (lista, geom, altitud)" }, 400);
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});
