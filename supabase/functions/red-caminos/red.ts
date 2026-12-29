// La red de Caminos de Santiago: dónde se pasa de una etapa a la siguiente (o de un Camino a otro) y cuánto queda desde ahí
// hasta Santiago. Con ella la app encadena etapas desde cualquier punto sin volver a mirar los trazados (ui/gr/MiCamino.kt).
//
// Cada Camino se sigue hasta donde acaba y ahí se enlaza con el que continúa, que es como se anda. Buscando solo lo más
// corto, la Vía de la Plata se abandonaba en Zamora para ahorrar 20 km por Portugal.

export interface EtapaRed { id: string; codigo: string; p: [number, number][] }
/** i: id de la etapa. m: metros. p: trazado simplificado. a: etapa que sigue, -1 si ya es Santiago. f: por dónde se entra en ella, de 0 a 1. c: coste hasta Santiago al acabar esta. r: se anda al revés. */
export interface NodoRed { i: string; m: number; p: string; a: number; f: number; c: number; r?: 1 }

const SANTIAGO: [number, number] = [42.8806, -8.5447];
/** Los epílogos salen de Santiago: quien vive en la Costa da Morte los anda al revés, y están señalizados en los dos sentidos. */
const EPILOGOS = ["ES07a"];
/** Los de las islas siguen en la península: el de Gran Canaria, en Cádiz, donde empieza la Vía Augusta. */
const POR_MAR: Record<string, string> = { "ES46a": "ES36a-01a" };
const HUECO = 900;          // hasta aquí, el final de una etapa y el principio de otra son el mismo sitio
const HUECO_SEGUIDA = 3000; // y hasta aquí si es la siguiente del mismo Camino: falta un trozo en los datos, no es otro sitio
const HUECO_SUELTO = 40000; // un Camino que no acaba en ningún otro se une al más cercano
// Lo que «cuesta», en metros, dejar un Camino antes de que acabe o meterse en una variante: solo si no hay otra forma
const DEJARLO = 300000, VARIANTE = 60000, CAMBIO = 3000;

const R = Math.PI / 180;
export function metros(a: [number, number], b: [number, number]): number {
  const h = Math.sin((b[0] - a[0]) * R / 2) ** 2 + Math.cos(a[0] * R) * Math.cos(b[0] * R) * Math.sin((b[1] - a[1]) * R / 2) ** 2;
  return 12742000 * Math.asin(Math.sqrt(h));
}
const partes = (codigo: string) => { const m = /^(?:camino:)?([A-Z]{2}\d{2}[a-z]?)-(\d+)([a-z]*)/.exec(codigo); return { camino: m?.[1] ?? codigo, n: +(m?.[2] ?? 0), principal: !m?.[3] || m[3] === "a" }; };

/** El punto de la línea más cercano a [q]: distancia y por dónde queda, en metros desde el principio. */
export function cerca(p: [number, number][], ac: number[], q: [number, number]): { d: number; m: number } {
  const kx = Math.cos(q[0] * R) * 111320, ky = 110574; let mejor = Infinity, m = 0;
  for (let i = 0; i + 1 < p.length; i++) {
    const ax = (p[i][1] - q[1]) * kx, ay = (p[i][0] - q[0]) * ky, dx = (p[i + 1][1] - p[i][1]) * kx, dy = (p[i + 1][0] - p[i][0]) * ky;
    const l = dx * dx + dy * dy, t = l > 0 ? Math.max(0, Math.min(1, -(ax * dx + ay * dy) / l)) : 0;
    const x = ax + dx * t, y = ay + dy * t, d = x * x + y * y;
    if (d < mejor) { mejor = d; m = ac[i] + (ac[i + 1] - ac[i]) * t; }
  }
  return { d: Math.sqrt(mejor), m };
}

/** Douglas-Peucker con la tolerancia en metros, sin recursión. */
export function simplifica(p: [number, number][], tol: number): [number, number][] {
  if (p.length < 3) return p;
  const kx = Math.cos(p[0][0] * R) * 111320, ky = 110574, si = new Uint8Array(p.length); si[0] = si[p.length - 1] = 1;
  const pila: [number, number][] = [[0, p.length - 1]];
  while (pila.length) {
    const [a, b] = pila.pop()!; let peor = tol * tol, k = -1;
    const dx = (p[b][1] - p[a][1]) * kx, dy = (p[b][0] - p[a][0]) * ky, l = dx * dx + dy * dy;
    for (let i = a + 1; i < b; i++) {
      const x = (p[i][1] - p[a][1]) * kx, y = (p[i][0] - p[a][0]) * ky, t = l > 0 ? Math.max(0, Math.min(1, (x * dx + y * dy) / l)) : 0;
      const d = (x - dx * t) ** 2 + (y - dy * t) ** 2; if (d > peor) { peor = d; k = i; }
    }
    if (k > 0) { si[k] = 1; pila.push([a, k], [k, b]); }
  }
  return p.filter((_, i) => si[i]);
}

/** «Encoded polyline» con cuatro decimales, unos 10 m. */
export function codifica(p: [number, number][]): string {
  let out = "", la = 0, lo = 0;
  const num = (v: number) => { v = v < 0 ? ~(v << 1) : v << 1; while (v >= 32) { out += String.fromCharCode((32 | (v & 31)) + 63); v >>= 5; } out += String.fromCharCode(v + 63); };
  for (const [a, b] of p) { const x = Math.round(a * 1e4), y = Math.round(b * 1e4); num(x - la); num(y - lo); la = x; lo = y; }
  return out;
}

interface Salida { a: number; m: number; hueco: number }

export function haceRed(etapas: EtapaRed[]): NodoRed[] {
  const E = etapas.filter((e) => e.p.length > 1).flatMap((e) => {
    const x = { ...partes(e.codigo), id: e.id, codigo: e.codigo.replace("camino:", ""), p: e.p, rev: false };
    return EPILOGOS.includes(x.camino) ? [{ ...x, p: [...e.p].reverse(), rev: true }] : [x];
  }).sort((a, b) => a.codigo < b.codigo ? -1 : a.codigo > b.codigo ? 1 : 0);
  const ac = E.map((e) => { const c = [0]; for (let i = 1; i < e.p.length; i++) c.push(c[i - 1] + metros(e.p[i - 1], e.p[i])); return c; });
  const largo = ac.map((c) => c[c.length - 1]);
  const caja = E.map((e) => { let a = 90, b = 180, c = -90, d = -180; for (const [y, x] of e.p) { if (y < a) a = y; if (y > c) c = y; if (x < b) b = x; if (x > d) d = x; } return [a, b, c, d]; });
  const salidas: Salida[][] = E.map(() => []); const llega = new Array<boolean>(E.length).fill(false);

  // 1. El final de cada etapa: empieza otra, o pasa otra por allí
  E.forEach((e, i) => {
    const fin = e.p[e.p.length - 1]; if (metros(fin, SANTIAGO) < 700) { llega[i] = true; return; }
    let suelto: Salida | null = null;
    E.forEach((o, j) => {
      const mar = 0.4; if (i === j || fin[0] < caja[j][0] - mar || fin[0] > caja[j][2] + mar || fin[1] < caja[j][1] - mar || fin[1] > caja[j][3] + mar) return;
      const c = metros(fin, o.p[0]);
      if (c <= HUECO || o.camino === e.camino && o.n === e.n + 1 && c <= HUECO_SEGUIDA) { salidas[i].push({ a: j, m: 0, hueco: c }); return; }
      if (o.camino === e.camino && o.principal && e.principal) return; // un Camino que pasa otra vez cerca de sí mismo: no se vuelve atrás
      const x = cerca(o.p, ac[j], fin); if (x.m > largo[j] - 200) return;
      if (x.d <= HUECO) salidas[i].push({ a: j, m: x.m, hueco: x.d });
      else if (o.camino !== e.camino && x.d <= HUECO_SUELTO && x.d < (suelto?.hueco ?? Infinity)) suelto = { a: j, m: x.m, hueco: x.d };
    });
    if (!salidas[i].length && suelto) salidas[i].push(suelto);
  });

  // 2. Las islas
  for (const [de, a] of Object.entries(POR_MAR)) {
    const j = E.findIndex((e) => e.codigo === a); let i = -1; E.forEach((e, k) => { if (e.camino === de && e.principal) i = k; });
    if (i >= 0 && j >= 0) salidas[i].push({ a: j, m: 0, hueco: metros(E[i].p[E[i].p.length - 1], E[j].p[0]) });
  }

  // 3. Por dónde se sigue y lo que queda hasta Santiago. Se repite hasta que nada mejora: son pocas vueltas
  const ultima = new Map<string, number>(); E.forEach((e) => { if (e.principal && !e.rev) ultima.set(e.camino, Math.max(ultima.get(e.camino) ?? 0, e.n)); });
  const pasar = (i: number, j: number) => {
    const a = E[i], b = E[j]; if (a.camino === b.camino) return a.principal && !b.principal ? VARIANTE : 0;
    return CAMBIO + (!a.rev && a.n < ultima.get(a.camino)! ? DEJARLO : 0) + (b.principal ? 0 : VARIANTE);
  };
  const coste = llega.map((si) => si ? 0 : Infinity), sigue = E.map(() => null as Salida | null);
  for (let cambia = true; cambia;) {
    cambia = false;
    for (let i = E.length - 1; i >= 0; i--) for (const s of salidas[i]) {
      const c = Math.round(largo[s.a] - s.m + coste[s.a] + s.hueco * 1.5 + pasar(i, s.a));
      if (c < coste[i]) { coste[i] = c; sigue[i] = s; cambia = true; }
    }
  }
  return E.map((e, i) => {
    const s = sigue[i], n: NodoRed = { i: e.id, m: Math.round(largo[i]), p: codifica(simplifica(e.p, 60)), a: s ? s.a : -1, f: s ? Math.round(s.m / largo[s.a] * 1e4) / 1e4 : 0, c: Number.isFinite(coste[i]) ? coste[i] : -1 };
    if (e.rev) n.r = 1; return n;
  });
}
