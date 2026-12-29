// Prueba la red de Caminos con unos pocos inventados.
//   node supabase/tests/red.test.mjs
import assert from "node:assert/strict";
import { cerca, haceRed, metros, simplifica } from "../functions/red-caminos/red.ts";
let n = 0; const ok = (m) => { n++; console.log("  bien:", m); };
const S = [42.8806, -8.5447];
/** Una línea de [a] a [b] en grados desde Santiago, con un punto cada kilómetro más o menos */
const linea = (a, b) => { const k = Math.max(2, Math.round(metros([S[0] + a[0], S[1] + a[1]], [S[0] + b[0], S[1] + b[1]]) / 1000)); return Array.from({ length: k + 1 }, (_, i) => [S[0] + a[0] + (b[0] - a[0]) * i / k, S[1] + a[1] + (b[1] - a[1]) * i / k]); };
const e = (codigo, a, b) => ({ id: codigo, codigo: "camino:" + codigo, p: linea(a, b) });
const etapas = [
  e("ES01c-01a", [0, 3], [0, 2]), e("ES01c-02a", [0, 2], [0, 1]), e("ES01c-02b", [0, 2], [0.004, 1]), e("ES01c-03a", [0, 1], [0, 0]), // el principal, con una variante
  e("ES12a-01a", [-2, 1.5], [-1, 1.5]), e("ES12a-02a", [-1, 1.5], [0, 1.5]),        // acaba a mitad de la etapa 2 del principal
  e("ES02a-01a", [-2, 1.504], [-2, 0]), e("ES02a-02a", [-2, 0], [0, 0]),            // empieza junto al anterior y llega solo
  e("ES07a-01a", [0, 0], [0, -0.5]), e("ES07a-02a", [0, -0.5], [0, -1]),            // el epílogo
  e("ES46a-01a", [-15, -7], [-14.5, -7]), e("ES36a-01a", [-6, 2], [-2, 1.5]),       // la isla, y donde se desembarca
  e("PT06a-01a", [-1, 0.6], [-0.2, 0.6]),                                          // se queda a 20 km de los demás
];
const red = haceRed(etapas); const i = (c, rev) => red.findIndex((x) => x.i === c && !!x.r === !!rev); const va = (c, rev) => { const x = red[i(c, rev)]; return x.a < 0 ? null : red[x.a].i; };
assert.equal(va("ES01c-01a"), "ES01c-02a"); assert.equal(va("ES01c-02a"), "ES01c-03a"); assert.equal(va("ES01c-03a"), null); ok("sigue el principal, no la variante, hasta Santiago");
assert.equal(va("ES12a-02a"), "ES01c-02a"); assert.ok(Math.abs(red[i("ES12a-02a")].f - 0.5) < 0.02); ok("entra a mitad de etapa donde acaba el otro Camino");
assert.equal(va("ES02a-01a"), "ES02a-02a"); ok("no deja un Camino que llega solo");
assert.equal(va("ES07a-02a", true), "ES07a-01a"); assert.equal(red[i("ES07a-01a", true)].a, -1); assert.equal(i("ES07a-01a"), -1); ok("el epílogo se anda al revés");
assert.equal(va("ES46a-01a"), "ES36a-01a"); ok("de la isla se pasa a la península");
assert.equal(va("PT06a-01a"), "ES01c-03a"); ok("el que no acaba en ninguno se une al más cercano");
assert.ok(red.every((x) => x.c >= 0)); assert.ok(red[i("ES01c-01a")].c > red[i("ES01c-02a")].c); ok("desde todas se llega, y cada vez queda menos");
assert.equal(simplifica(linea([0, 0], [0.5, 0]), 60).length, 2); assert.ok(cerca(linea([0, 0], [1, 0]), linea([0, 0], [1, 0]).map((_, k) => k), [S[0] + 0.5, S[1] + 0.01]).d < 900); ok("simplifica y mide");
console.log(n + " comprobaciones");
