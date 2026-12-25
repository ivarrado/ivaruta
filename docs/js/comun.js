// Datos públicos de Ivaruta (la clave «anon» de Supabase es pública: los permisos están en la base de datos).
export const API = "https://hfsddqiybpzvhubdfuse.supabase.co";
export const CLAVE = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imhmc2RkcWl5YnB6dmh1YmRmdXNlIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU3NzMxMDEsImV4cCI6MjExMTM0OTEwMX0.i4ztOmY2ZKUFtDn6fJGoaTAZKGjBrj--wUrsIEkDxPI";

export async function pide(ruta) {
  const r = await fetch(`${API}/rest/v1/${ruta}`, { headers: { apikey: CLAVE } });
  if (!r.ok) throw new Error(`El servidor ha respondido ${r.status}`);
  return r.json();
}

const es = (o) => new Intl.NumberFormat("es-ES", o);
const n1 = es({ minimumFractionDigits: 1, maximumFractionDigits: 1, useGrouping: true }), n0 = es({ maximumFractionDigits: 0, useGrouping: "always" });
export const km = (m) => (m < 999.5 ? [n0.format(m), "m"] : [n1.format(m / 1000), "km"]);
export const metros = (m) => [n0.format(m), "m"];
export const tiempo = (s) => { const m = Math.floor((s + 30) / 60); return m >= 60 ? `${Math.floor(m / 60)} h ${String(m % 60).padStart(2, "0")} min` : `${m} min`; };
export const DIFICULTAD = ["Fácil", "Moderado", "Difícil", "Muy difícil", "Solo expertos"];
export const ACTIVIDAD = { hiking: "Senderismo", trekking: "Trekking", running: "Carrera", trail_running: "Trail running", mtb: "Bicicleta de montaña", road_bike: "Ciclismo", walking: "Paseo", mountaineering: "Alpinismo", ski: "Esquí de montaña", snowshoe: "Raquetas de nieve", kayak: "Kayak", horse: "A caballo", car: "Coche / 4x4", moto: "Moto", boat: "En barco" };

// ---- Nombres de los senderos homologados: igual que en la app (util/Nombres.kt) ----
const PREFIJO = /^\s*((?:GR|PR|SL)[\s-]*(?:[A-Z]{1,3}[\s-]*)?\d+(?:[.\s-]\d+)*[A-Z]?)\s*[.:]?\s*/i;
const ETAPA = /^\s*(?:Etapa|Tramo|Variante)\s+[\p{L}\p{N}_.]+\s*[.:]?\s+/iu;
export function matricula(s) {
  const c = /^\s*(GR|PR|SL)[\s-]*(?:([A-Z]{1,3})[\s-]*)?0*(\d.*)$/i.exec(s.trim().split(". ")[0]);
  if (!c) return s.trim();
  const n = (/^\d+(?:[.\s-]\d+)*[A-Z]?/i.exec(c[3]) ?? [c[3]])[0];
  return `${c[1].toUpperCase()}${c[2] ? "-" + c[2].toUpperCase() : ""} ${n.replaceAll("-", ".").trim()}`;
}
export function nombre(texto, ref) {
  let resto = texto.trim();
  const m = PREFIJO.exec(resto), mat = m ? matricula(m[1]) : ref ? matricula(ref) : null;
  if (m) resto = resto.slice(m[0].length).trim();
  const e = ETAPA.exec(resto)?.[0];
  if (e) resto = resto.slice(e.length).trim();
  const etapa = e?.trim().replace(/[.:]+$/, "").replace(/\b0+(\d)/g, "$1") ?? null;
  resto = resto.replace(/^[.\- ]+|[.\- ]+$/g, "");
  if (!resto) return { titulo: etapa ?? mat ?? texto, matricula: mat, etapa: null };
  if (mat) {
    const p = resto.split(/\s*[-–]\s*/).filter(Boolean);
    if (p.length === 2 && p[0].toLowerCase() === p[1].toLowerCase()) resto = `Circular de ${p[0]}`;
    else if (p.length >= 2 && p.length <= 4 && p.every((x) => x.length > 2 && /^\p{Lu}/u.test(x))) resto = p.join(" – ");
  }
  return { titulo: resto, matricula: mat, etapa };
}
/** Filtro de búsqueda sin acentos: «lanjaron» encuentra «Lanjarón». «Camino» y «Santiago» encuentran todos los Caminos de Santiago. */
export function filtro(texto) {
  const todas = texto.split(/[^\p{L}\p{N}]+/u).filter(Boolean), utiles = todas.filter((w) => !/^(de|del)$/i.test(w));
  const pal = (utiles.length ? utiles : todas).slice(0, 6);
  const patron = (w) => "*" + w.toLowerCase().normalize("NFD").replace(/\p{Mn}+/gu, "").replace(/[aeiou]/g, "_") + "*";
  return "and=(" + pal.map((w) => { const p = encodeURIComponent(patron(w)); return `or(${["name", "ref", "town", "province"].map((c) => `${c}.ilike.${p}`).concat(/^(caminos?|santiago)$/i.test(w) ? "trail_type.eq.CS" : []).join(",")})`; }).join(",") + ")";
}
export const nodo = (etiqueta, props = {}, ...hijos) => { const e = Object.assign(document.createElement(etiqueta), props); e.append(...hijos.filter((h) => h != null)); return e; };
/** Dirección segura para un enlace o una imagen que viene de la base de datos. */
export const segura = (u) => { try { const x = new URL(u); return x.protocol === "https:" ? x.href : null; } catch { return null; } };
export const APK = "https://github.com/ivarrado/ivaruta/releases/latest/download/Ivaruta.apk";
