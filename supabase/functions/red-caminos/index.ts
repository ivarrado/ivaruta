// Ivaruta: rehace la red que une unos Caminos de Santiago con otros hasta Compostela (red.ts) y la guarda en caminos_red.
// La llama el servidor cada lunes, después de importar-caminos. Necesita la cabecera x-import-token.
import { createClient } from "jsr:@supabase/supabase-js@2";
import { type EtapaRed, haceRed } from "./red.ts";

const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  const sb = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data: tok } = await sb.from("app_secrets").select("value").eq("name", "import_token").maybeSingle();
  if (!tok?.value || req.headers.get("x-import-token") !== tok.value) return json({ error: "no autorizado" }, 401);
  try {
    const etapas: EtapaRed[] = [];
    for (let de = 0; ; de += 150) {
      const { data, error } = await sb.from("trails").select("id, external_id, points").eq("source", "camino").order("external_id").range(de, de + 149);
      if (error) throw new Error(error.message);
      for (const e of data) etapas.push({ id: e.id, codigo: e.external_id, p: e.points.map((q: { lat: number; lon: number }) => [q.lat, q.lon]) });
      if (data.length < 150) break;
    }
    // Si sale coja (un Camino a medio importar), se queda la que había
    const datos = haceRed(etapas), sueltas = datos.filter((n) => n.c < 0).length;
    if (datos.length < 500 || sueltas > datos.length / 20) throw new Error(`red incompleta: ${datos.length} etapas, ${sueltas} sin salida`);
    const { error } = await sb.from("caminos_red").upsert({ id: 1, datos, updated_at: new Date().toISOString() });
    if (error) throw new Error(error.message);
    return json({ etapas: datos.length, sueltas });
  } catch (e) {
    return json({ error: String(e) }, 500);
  }
});
