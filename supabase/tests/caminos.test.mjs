// Prueba la migración de los Caminos de Santiago en una base de datos local (PGlite), sin tocar la de verdad.
//   npm i @electric-sql/pglite && node supabase/tests/caminos.test.mjs
import { PGlite } from "@electric-sql/pglite";
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";
const f = (p) => readFileSync(new URL(p, import.meta.url), "utf8");
const db = new PGlite();
await db.exec(f("./base.sql"));
await db.exec(f("../migrations/20261221000000_version_2.sql"));
await db.exec("create schema if not exists net; create or replace function net.http_post(url text, headers jsonb, body jsonb, timeout_milliseconds int) returns bigint language sql as 'select 1::bigint'; create table if not exists public.app_secrets (name text primary key, value text)");
const q = (s, p) => db.query(s, p).then((r) => r.rows);
let n = 0; const ok = (m) => { n++; console.log("  bien:", m); };
await q("insert into trails (name, source, trail_type, points, external_id, ref, description, province) values ('GR-7. Etapa 1. A-B', 'fedme', 'GR', '[]', 'fedme:1', 'GR 7', $1, 'Granada')", ["x".repeat(120)]);
const antes = await q("select * from trail_feed order by id");
const sql = f("../migrations/20261225130000_caminos_de_santiago.sql");
await db.exec(sql); await db.exec(sql); // dos veces: tiene que poder repetirse
assert.deepEqual(await q("select * from trail_feed order by id"), antes); ok("el listado de las rutas que ya había no cambia");
await q(`insert into trails (name, source, trail_type, points, external_id, ref, description, province, community) values
  ('Etapa 1. Irun-San Sebastián', 'camino', 'CS', '[]', 'camino:ES03a-01a', 'Camino del Norte', $1, 'Gipuzkoa', 'País Vasco'), ('Etapa 1. A-B', 'camino', 'CS', '[]', 'camino:FR04a-01a', 'Via Tolosana', $1, 'Francia', 'Francia')`, ["x".repeat(120)]);
const r = await q("select t.name, t.ref, t.username, t.trail_rank, trail_kind(t) k from trail_feed t where source = 'camino' order by ref");
assert.equal(r.length, 2); assert(r.every((x) => x.k === "CS" && x.username.startsWith("Caminos de Santiago"))); ok("los caminos salen con su tipo y su fuente");
assert.equal(r[0].trail_rank, antes[0].trail_rank); assert(r[1].trail_rank < r[0].trail_rank); ok("los de fuera de España salen después de los de aquí");
for (const rol of ["anon", "authenticated"]) for (const s of ["select * from caminos_queue", "select ivaruta_caminos('modo=lista')"]) {
  await db.exec(`set role ${rol}`); await assert.rejects(q(s), /permission denied/); await db.exec("reset role");
}
ok("la cola y el importador no se pueden usar desde fuera");
console.log(`${n} comprobaciones, todo bien`);
