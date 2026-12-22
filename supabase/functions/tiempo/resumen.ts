// Convierte la previsión por horas de MET Norway en un resumen por días (hora peninsular española).

type Hora = {
  time: string;
  data: {
    instant: { details: { air_temperature?: number; wind_speed?: number } };
    next_1_hours?: { summary: { symbol_code: string }; details: { precipitation_amount?: number } };
    next_6_hours?: { summary: { symbol_code: string }; details: { precipitation_amount?: number; air_temperature_max?: number; air_temperature_min?: number } };
  };
};
/** Una hora: [época en horas, grados, viento km/h, lluvia mm, cielo]. En lista corta porque viajan muchas. */
export type HoraCorta = [number, number, number, number, string];
export type Dia = { fecha: string; min: number; max: number; lluvia: number; viento: number; cielo: string };

const partes = new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Madrid", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", hourCycle: "h23" });
const local = (d: Date) => { const p = Object.fromEntries(partes.formatToParts(d).map((x) => [x.type, x.value])); return { fecha: `${p.year}-${p.month}-${p.day}`, hora: Number(p.hour) }; };

/** Cuanto más alto, peor tiempo: el icono del día es el más malo de las horas de luz. */
const gravedad = (s: string) => {
  const c = s.split("_")[0];
  if (c.includes("thunder")) return 9;
  if (c.includes("snow")) return 8;
  if (c.includes("sleet")) return 7;
  if (c.startsWith("heavyrain")) return 6;
  if (c.startsWith("lightrain")) return 4;
  if (c.includes("rain")) return 5;
  return { fog: 3, cloudy: 2, partlycloudy: 1, fair: 0.5, clearsky: 0 }[c] ?? 1;
};

export function resume(met: { geometry?: { coordinates?: number[] }; properties: { timeseries: Hora[] } }, ahora: Date, dias = 6): { altitud: number | null; dias: Dia[]; horas: HoraCorta[] } {
  const hoy = local(ahora).fecha;
  const m = new Map<string, { t: number[]; lluvia: number; viento: number; cielos: string[]; horas: number }>();
  for (const h of met.properties.timeseries) {
    const { fecha, hora } = local(new Date(h.time));
    if (fecha < hoy) continue;
    const d = m.get(fecha) ?? { t: [], lluvia: 0, viento: 0, cielos: [], horas: 0 };
    m.set(fecha, d);
    const i = h.data.instant.details, uno = h.data.next_1_hours, seis = h.data.next_6_hours;
    if (i.air_temperature != null) d.t.push(i.air_temperature);
    d.viento = Math.max(d.viento, (i.wind_speed ?? 0) * 3.6);
    const tramo = uno ?? seis; // los primeros días vienen por horas; los siguientes, cada seis
    if (!tramo) continue;
    d.horas += uno ? 1 : 6;
    d.lluvia += tramo.details.precipitation_amount ?? 0;
    if (!uno) for (const v of [seis?.details.air_temperature_max, seis?.details.air_temperature_min]) if (v != null) d.t.push(v);
    if (hora >= 8 && hora <= 20) d.cielos.push(tramo.summary.symbol_code);
  }
  const lista: Dia[] = [];
  for (const [fecha, d] of [...m].sort(([a], [b]) => (a < b ? -1 : 1))) {
    // Un día del que solo se sabe un rato (el último) no se enseña; hoy sí, con lo que queda
    if (!d.t.length || !d.cielos.length || (fecha !== hoy && d.horas < 18)) continue;
    // Con poca nubosidad manda lo más frecuente; si llueve, nieva o hay tormenta, manda eso
    const peor = d.cielos.reduce((a, b) => (gravedad(b) > gravedad(a) ? b : a));
    const cuenta = (s: string) => d.cielos.filter((x) => x.split("_")[0] === s.split("_")[0]).length;
    const cielo = gravedad(peor) >= 4 ? peor : d.cielos.reduce((a, b) => (cuenta(b) > cuenta(a) ? b : a));
    const r1 = (x: number) => Math.round(x * 10) / 10;
    lista.push({ fecha, min: r1(Math.min(...d.t)), max: r1(Math.max(...d.t)), lluvia: r1(d.lluvia), viento: Math.round(d.viento), cielo });
    if (lista.length === dias) break;
  }
  // Por horas solo mientras MET Norway las da de una en una: unos dos días y medio
  const horas: HoraCorta[] = [];
  for (const h of met.properties.timeseries) {
    const t = Date.parse(h.time) / 3_600_000, i = h.data.instant.details, uno = h.data.next_1_hours;
    if (!uno || i.air_temperature == null || t < ahora.getTime() / 3_600_000 - 1) continue;
    horas.push([Math.round(t), Math.round(i.air_temperature * 10) / 10, Math.round((i.wind_speed ?? 0) * 3.6), uno.details.precipitation_amount ?? 0, uno.summary.symbol_code]);
    if (horas.length === 66) break;
  }
  return { altitud: met.geometry?.coordinates?.[2] ?? null, dias: lista, horas };
}
