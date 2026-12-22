// =========================================================
// Ivaruta: foto de portada para los senderos homologados
// Busca en Wikimedia Commons fotos libres (CC0, dominio público, CC BY, CC BY-SA) tomadas junto al trazado,
// se queda con paisajes y montaña (descarta iglesias por dentro, calles, mapas, escudos, retratos…)
// y guarda el enlace, el autor y la licencia para mostrar el crédito en la app.
//   ?modo=fotos&lote=15   (cabecera x-import-token)
// =========================================================
import { createClient } from "jsr:@supabase/supabase-js@2";

const UA = "Ivaruta/2.0 (https://ivaruta.app; yo@ivarrado.me)";
const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });

const BUENAS = /(sierra|pico|peak|monte|montaña|montana|mountain|muntanya|mendi|valle|vall|valley|barranco|barranc|gorge|ca[ñn][oó]n|desfiladero|congost|hoces|r[ií]o\b|riu\b|river|arroyo|cascada|salto de agua|waterfall|lago|laguna|estany|lake|ibón|embalse|pantano|bosque|forest|hayedo|pinar|robledal|encinar|paisaje|landscape|paisatge|vista|view|panor[aá]mic|sendero|senda|trail|path|camino|cam[ií] |cumbre|cima|puerto de|collado|coll |roca|rocas|acantilado|cliff|nieve|snow|naturaleza|nature|parque natural|natural park|paraje|mirador|cueva|dolina|meseta|dehesa|olivar|vi[ñn]edo|costa|cala |playa|monta|pirineo|pyrenees|pirineu|outlook|scenery|hills?\b|colina|cerro|tossal|serra\b|serran[ií]a|puig\b|penya|pe[ñn]a\b|picos|alpujarra|marisma|duna|garganta|cortado|tajo|sima|glaciar|circo de|prado|pradera|meadow|bosc\b|font\b|fuente|nacimiento)/i;
const MALAS = /(interior|retablo|altar|nave |b[oó]veda|vidriera|escudo|coat of arms|blas[oó]n|logo|mapa|map of|\bmap\b|plano|diagram|calle|street|carrer|plaza|pla[çc]a|avenida|coche|\bcar\b|autob[uú]s|\bbus\b|tren\b|train|estaci[oó]n de|retrato|portrait|selfie|persona|people|boda|wedding|fiesta|procesi[oó]n|tumba|grave|l[aá]pida|placa conmemorativa|museo|museum|exposici[oó]n|cuadro|painting|pintura|escultura|sculpture|estatua|statue|documento|document|libro|book|firma|signature|sello|stamp|moneda|coin|bandera|flag|ayuntamiento|town hall|fachada|fa[çc]ade|edificio|building|casa |house|tienda|shop|bar |restaurante|hotel|f[aá]brica|factory|industrial|autopista|carretera n|accidente|incendio de|ruinas? de f[aá]brica|cartel|poster|\.svg|\.png|\.gif|\.tif|iss\d|nasa|view of earth|from space|sat[eé]lite|satellite|esgl[eé]sia|iglesia|church|ermita|capilla|chapel|santuario|castell|castillo|castle|monasterio|monestir|monastery|convento|catedral|cathedral|torre de|ferroviari|ferrocarril|railway|v[ií]a f[eé]rrea|l[ií]nea f[eé]rrea|soterramiento|obras|construction|escalad|climb|colgando|ciclista|cyclist|corredor|runner|carrera|race|marat[oó]n|perro|dog|caballo|horse|vaca|cow|oveja|sheep|insect|mariposa|butterfly|flor de|flower|seta|mushroom|p[aá]jaro|bird|aves?\b|\bcal\b|\bca n|masia|\bmas\b|santuari|granja|farm|cortijo|caser[ií]o|cabaña|refugio interior)/i;
// Para la foto del pueblo se admite casi todo (vistas, iglesias, plazas…) salvo lo que no es una foto del lugar
const MALAS_PUEBLO = /(interior|retablo|altar|vidriera|escudo|coat of arms|blas[oó]n|logo|mapa|map of|\bmap\b|locator|localizaci[oó]n|location|plano|diagram|retrato|portrait|selfie|boda|wedding|tumba|l[aá]pida|museo|museum|cuadro|painting|pintura|documento|document|libro|book|firma|signature|sello|stamp|moneda|coin|bandera|flag|cartel|poster|\.svg|\.png|\.gif|\.tif|iss\d|nasa|sat[eé]lite|satellite|accidente)/i;
const LICENCIAS_OK = /^(cc0|public domain|pd|cc by(-sa)? ?\d)/i;

function dist(a: { lat: number; lon: number }, b: { lat: number; lon: number }): number {
  const R = 6371000, r = Math.PI / 180;
  const dLat = (b.lat - a.lat) * r, dLon = (b.lon - a.lon) * r;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(h));
}
const limpiar = (html: string) => html.replace(/<[^>]+>/g, " ").replace(/&nbsp;/g, " ").replace(/&amp;/g, "&").replace(/\s+/g, " ").trim();

async function candidatas(lat: number, lon: number, radio: number) {
  const p = new URLSearchParams({
    action: "query", format: "json", formatversion: "2",
    generator: "geosearch", ggscoord: `${lat}|${lon}`, ggsradius: String(radio), ggslimit: "50", ggsnamespace: "6",
    prop: "imageinfo|coordinates", iiprop: "url|size|mime|extmetadata", iiurlwidth: "1024",
    iiextmetadatafilter: "LicenseShortName|Artist|Credit|ImageDescription|Categories|ObjectName",
  });
  const r = await fetch("https://commons.wikimedia.org/w/api.php?" + p, { headers: { "User-Agent": UA }, signal: AbortSignal.timeout(20000) });
  if (!r.ok) throw new Error("Commons " + r.status);
  return ((await r.json()).query?.pages ?? []) as any[];
}

async function fotos(sb: ReturnType<typeof createClient>, lote: number) {
  const { data: rutas, error } = await sb.from("trails").select("id, name, points, start_lat, start_lon")
    .neq("source", "user").eq("photo_checked", false).limit(lote);
  if (error) throw new Error(error.message);
  let conFoto = 0;
  const usadasLote = new Set<string>();
  for (const t of rutas ?? []) {
    const pts: { lat: number; lon: number }[] = t.points ?? [];
    if (!pts.length) { await sb.from("trails").update({ photo_checked: true }).eq("id", t.id); continue; }
    const muestra = [pts[0], pts[Math.floor(pts.length / 2)], pts[pts.length - 1]];
    // Se busca junto al punto medio del sendero (si no hay nada, en un radio mayor)
    let paginas: any[] = [];
    try {
      paginas = await candidatas(muestra[1].lat, muestra[1].lon, 5000);
      if (paginas.length < 5) paginas = paginas.concat(await candidatas(muestra[1].lat, muestra[1].lon, 10000));
    } catch (_) { break; } // Commons no responde: se sigue en la próxima llamada
    const opciones: { puntos: number; ii: any; md: any; licencia: string }[] = [];
    for (const pg of paginas) {
      const ii = pg.imageinfo?.[0];
      const md = ii?.extmetadata ?? {};
      if (!ii || ii.mime !== "image/jpeg" || (ii.width ?? 0) < 900 || (ii.height ?? 0) < 500) continue;
      if ((ii.height ?? 0) > (ii.width ?? 1) * 1.2) continue; // mejor apaisadas para la portada
      const licencia = limpiar(md.LicenseShortName?.value ?? "");
      if (!LICENCIAS_OK.test(licencia)) continue;
      const propio = `${pg.title} ${limpiar(md.ObjectName?.value ?? "")} ${limpiar(md.ImageDescription?.value ?? "")}`;
      const categorias = md.Categories?.value ?? "";
      if (MALAS.test(propio + " " + categorias)) continue;
      // El título o la descripción de la propia foto tienen que hablar de paisaje, montaña o el camino
      const buenasPropias = (propio.match(new RegExp(BUENAS.source, "gi")) ?? []).length;
      if (buenasPropias === 0) continue;
      const buenas = buenasPropias * 3 + Math.min((categorias.match(new RegExp(BUENAS.source, "gi")) ?? []).length, 3);
      const c = pg.coordinates?.[0];
      const cerca = c ? Math.min(...muestra.map((m) => dist(m, { lat: c.lat, lon: c.lon }))) : 10000;
      if (usadasLote.has(ii.descriptionurl)) continue;
      const puntos = Math.min(buenas, 10) - cerca / 1500;
      opciones.push({ puntos, ii, md, licencia });
    }
    // La mejor foto que no se use ya en 3 senderos (etapas seguidas de un GR, por ejemplo)
    opciones.sort((a, b) => b.puntos - a.puntos);
    let mejor: any = null;
    for (const o of opciones.slice(0, 5)) {
      const { count } = await sb.from("trails").select("id", { count: "exact", head: true }).eq("cover_page", o.ii.descriptionurl);
      if ((count ?? 0) < 3) { mejor = o; break; }
    }
    if (mejor) {
      const autor = limpiar(mejor.md.Artist?.value ?? "") || limpiar(mejor.md.Credit?.value ?? "") || "Autor desconocido";
      usadasLote.add(mejor.ii.descriptionurl);
      await sb.from("trails").update({
        cover_url: mejor.ii.thumburl ?? mejor.ii.url,
        cover_page: mejor.ii.descriptionurl,
        cover_attribution: `Foto: ${autor.slice(0, 80)} · ${mejor.licencia} · Wikimedia Commons`,
        photo_checked: true,
        photo_kind: "zona",
      }).eq("id", t.id);
      conFoto++;
    } else {
      await sb.from("trails").update({ photo_checked: true }).eq("id", t.id);
    }
  }
  const { count } = await sb.from("trails").select("id", { count: "exact", head: true }).neq("source", "user").eq("photo_checked", false);
  return { revisadas: rutas?.length ?? 0, conFoto, pendientes: count ?? 0 };
}

/** Licencia, autor y miniatura de un archivo de Commons (null si no vale). */
async function infoArchivo(titulo: string, relajado: boolean) {
  const p = new URLSearchParams({
    action: "query", format: "json", formatversion: "2", titles: titulo.startsWith("File:") ? titulo : "File:" + titulo,
    prop: "imageinfo", iiprop: "url|size|mime|extmetadata", iiurlwidth: "1280",
    iiextmetadatafilter: "LicenseShortName|Artist|Credit|ImageDescription|Categories|ObjectName",
  });
  const r = await fetch("https://commons.wikimedia.org/w/api.php?" + p, { headers: { "User-Agent": UA }, signal: AbortSignal.timeout(20000) });
  if (!r.ok) throw new Error("Commons " + r.status);
  const pg = ((await r.json()).query?.pages ?? [])[0];
  const ii = pg?.imageinfo?.[0];
  if (!ii || ii.mime !== "image/jpeg" || (ii.width ?? 0) < 700) return null;
  const md = ii.extmetadata ?? {};
  const licencia = limpiar(md.LicenseShortName?.value ?? "");
  if (!LICENCIAS_OK.test(licencia)) return null;
  const texto = `${pg.title} ${limpiar(md.ObjectName?.value ?? "")} ${limpiar(md.ImageDescription?.value ?? "")} ${md.Categories?.value ?? ""}`;
  if ((relajado ? MALAS_PUEBLO : MALAS).test(texto)) return null;
  return { ii, md, licencia };
}

const normalizar = (s: string) => s.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9]+/g, " ").trim();

/**
 * Plan B para los senderos sin foto de paisaje: la foto del pueblo de salida (o del más cercano).
 * 1) foto principal del artículo de Wikipedia del pueblo (buscado por cercanía y por nombre, para no confundir pueblos homónimos);
 * 2) si no hay, cualquier foto libre tomada en el pueblo o sus alrededores (se admiten iglesias, calles, plazas…).
 */
async function fotosPueblo(sb: ReturnType<typeof createClient>, lote: number) {
  const { data: rutas, error } = await sb.from("trails").select("id, town, start_lat, start_lon")
    .neq("source", "user").eq("photo_checked", true).is("cover_url", null).or("photo_kind.is.null,photo_kind.neq.ninguna").limit(lote);
  if (error) throw new Error(error.message);
  let conFoto = 0;
  for (const t of rutas ?? []) {
    // Pueblo de salida (o el más cercano) y sus coordenadas
    let pueblo: string | null = null;
    let plat = t.start_lat, plon = t.start_lon;
    const { data: cerca } = await sb.from("places").select("name, lat, lon")
      .gte("lat", t.start_lat - 0.25).lte("lat", t.start_lat + 0.25).gte("lon", t.start_lon - 0.3).lte("lon", t.start_lon + 0.3).limit(500);
    const salida = { lat: t.start_lat, lon: t.start_lon };
    const candidatosPueblo = (cerca ?? []).filter((l: any) => !t.town || normalizar(l.name) === normalizar(t.town));
    const lista = candidatosPueblo.length ? candidatosPueblo : (cerca ?? []);
    let dMin = Infinity;
    for (const l of lista) { const d = dist(salida, l); if (d < dMin) { dMin = d; pueblo = l.name; plat = l.lat; plon = l.lon; } }
    if (!pueblo) pueblo = t.town;
    let elegida: any = null;
    try {
      // 1) Artículo de Wikipedia del pueblo: páginas a menos de 10 km cuyo título coincide con el nombre del pueblo
      if (pueblo) {
        const q = new URLSearchParams({
          action: "query", format: "json", formatversion: "2", generator: "geosearch",
          ggscoord: `${plat}|${plon}`, ggsradius: "10000", ggslimit: "40", prop: "pageimages", piprop: "name",
        });
        const r = await fetch("https://es.wikipedia.org/w/api.php?" + q, { headers: { "User-Agent": UA }, signal: AbortSignal.timeout(20000) });
        const paginas: any[] = r.ok ? ((await r.json()).query?.pages ?? []) : [];
        const objetivo = normalizar(pueblo);
        const pag = paginas.find((p) => p.pageimage && normalizar(p.title.replace(/\s*\(.*\)$/, "")) === objetivo);
        if (pag) elegida = await infoArchivo(pag.pageimage, true);
      }
      // 2) Cualquier foto libre del pueblo o sus alrededores (la más cercana)
      if (!elegida) {
        const pags = await candidatas(plat, plon, 10000);
        const opciones = pags.map((pg) => {
          const ii = pg.imageinfo?.[0]; const md = ii?.extmetadata ?? {};
          if (!ii || ii.mime !== "image/jpeg" || (ii.width ?? 0) < 800 || (ii.height ?? 0) > (ii.width ?? 1) * 1.3) return null;
          const licencia = limpiar(md.LicenseShortName?.value ?? "");
          if (!LICENCIAS_OK.test(licencia)) return null;
          const texto = `${pg.title} ${limpiar(md.ObjectName?.value ?? "")} ${limpiar(md.ImageDescription?.value ?? "")} ${md.Categories?.value ?? ""}`;
          if (MALAS_PUEBLO.test(texto)) return null;
          const c = pg.coordinates?.[0];
          const d = c ? dist({ lat: plat, lon: plon }, { lat: c.lat, lon: c.lon }) : 10000;
          const bonus = pueblo && normalizar(texto).includes(normalizar(pueblo)) ? 3000 : 0; // mejor si nombra al pueblo
          return { ii, md, licencia, puntos: -d + bonus };
        }).filter(Boolean) as any[];
        opciones.sort((a, b) => b.puntos - a.puntos);
        elegida = opciones[0] ?? null;
      }
    } catch (_) { break; } // Wikipedia/Commons no responde: se sigue en la próxima llamada
    if (elegida) {
      const autor = limpiar(elegida.md.Artist?.value ?? "") || limpiar(elegida.md.Credit?.value ?? "") || "Autor desconocido";
      await sb.from("trails").update({
        cover_url: elegida.ii.thumburl ?? elegida.ii.url,
        cover_page: elegida.ii.descriptionurl,
        cover_attribution: `Foto${pueblo ? " de " + pueblo : ""}: ${autor.slice(0, 70)} · ${elegida.licencia} · Wikimedia Commons`,
        photo_kind: "pueblo",
      }).eq("id", t.id);
      conFoto++;
    } else {
      await sb.from("trails").update({ photo_kind: "ninguna" }).eq("id", t.id);
    }
  }
  const { count } = await sb.from("trails").select("id", { count: "exact", head: true })
    .neq("source", "user").eq("photo_checked", true).is("cover_url", null).or("photo_kind.is.null,photo_kind.neq.ninguna");
  return { revisadas: rutas?.length ?? 0, conFoto, pendientes: count ?? 0 };
}

Deno.serve(async (req) => {
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data: tok } = await sb.from("app_secrets").select("value").eq("name", "import_token").maybeSingle();
  if (!tok?.value || req.headers.get("x-import-token") !== tok.value) return json({ error: "no autorizado" }, 401);
  const u = new URL(req.url);
  const lote = Math.max(1, Math.min(30, Number(u.searchParams.get("lote") ?? "15")));
  try {
    if (u.searchParams.get("modo") === "pueblo") return json(await fotosPueblo(sb, lote));
    return json(await fotos(sb, lote));
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});
