// Previsión del tiempo en el inicio de una ruta, con datos de MET Norway (CC BY 4.0).
//
//   GET /functions/v1/tiempo?lat=36.93&lon=-3.33
//   → { altitud: 1245, dias: [{ fecha, min, max, lluvia, viento, cielo }, …], horas: [[época en horas, grados, viento, lluvia, cielo], …] }
//   Con &alt=2500 la temperatura se corrige a esa altitud (en una cima hace más frío que en el pueblo de al lado)
//
// La app no llama a MET Norway directamente: sus condiciones piden que las apps móviles pasen por un servidor propio
// que se identifique, redondee las coordenadas y guarde cada respuesta hasta que caduque.
// https://docs.api.met.no/doc/TermsOfService
import { createClient } from "jsr:@supabase/supabase-js@2";
import { resume } from "./resumen.ts";

const UA = "Ivaruta/2.0 (https://ivaruta.app; yo@ivarrado.me)";
const CABECERAS = { "Content-Type": "application/json; charset=utf-8", "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "apikey, authorization, content-type" };
const responde = (cuerpo: unknown, status = 200, segundos = 0) =>
  new Response(JSON.stringify(cuerpo), { status, headers: { ...CABECERAS, "Cache-Control": segundos > 0 ? `public, max-age=${segundos}` : "no-store" } });

const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: CABECERAS });
  const u = new URL(req.url);
  const lat = Number(u.searchParams.get("lat") ?? NaN), lon = Number(u.searchParams.get("lon") ?? NaN);
  // Solo España y alrededores, que es donde hay rutas: así nadie usa la función para otra cosa
  if (!(lat >= 27 && lat <= 44.5 && lon >= -18.7 && lon <= 5)) return responde({ error: "Coordenadas fuera de España" }, 400);
  // Dos decimales: algo más de un kilómetro. Las rutas que empiezan en el mismo pueblo comparten respuesta
  const a = Number(u.searchParams.get("alt") ?? NaN), alt = a >= 0 && a <= 3800 ? Math.round(a / 100) * 100 : null;
  const lugar = `${lat.toFixed(2)},${lon.toFixed(2)}${alt == null ? "" : `,${alt}`}`;

  const { data: copia } = await sb.from("weather_cache").select("data, expires_at, last_modified").eq("place", lugar).maybeSingle();
  const queda = copia ? (Date.parse(copia.expires_at) - Date.now()) / 1000 : 0;
  if (copia && queda > 0) return responde(copia.data, 200, Math.round(queda));

  try {
    const r = await fetch(`https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${lat.toFixed(2)}&lon=${lon.toFixed(2)}${alt == null ? "" : `&altitude=${alt}`}`, {
      headers: { "User-Agent": UA, ...(copia?.last_modified ? { "If-Modified-Since": copia.last_modified } : {}) },
      signal: AbortSignal.timeout(10_000),
    });
    // Unos segundos al azar para que no caduquen todas a la vez
    const caduca = Math.max(Date.parse(r.headers.get("expires") ?? "") || 0, Date.now() + 30 * 60_000) + Math.random() * 120_000;
    let datos = copia?.data;
    if (r.status !== 304) {
      if (!r.ok) throw new Error(`MET Norway ha respondido ${r.status}`);
      datos = resume(await r.json(), new Date());
    } else await r.body?.cancel();
    if (Math.random() < 0.02) await sb.from("weather_cache").delete().lt("expires_at", new Date(Date.now() - 86_400_000).toISOString());
    await sb.from("weather_cache").upsert({ place: lugar, data: datos, expires_at: new Date(caduca).toISOString(), last_modified: r.headers.get("last-modified") ?? copia?.last_modified ?? null });
    return responde(datos, 200, Math.round((caduca - Date.now()) / 1000));
  } catch (e) {
    console.error(e);
    // Con un fallo de MET Norway, mejor una previsión de hace unas horas que ninguna
    if (copia && queda > -6 * 3600) return responde(copia.data, 200, 300);
    return responde({ error: "La previsión no está disponible ahora" }, 502);
  }
});
