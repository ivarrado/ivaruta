// Prueba la migración 2.0 en una base de datos local (PGlite), sin tocar la de verdad.
//   npm i @electric-sql/pglite && node supabase/tests/migracion.test.mjs
import { PGlite } from "@electric-sql/pglite";
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";
const f = (p) => readFileSync(new URL(p, import.meta.url), "utf8");
const db = new PGlite();
await db.exec(f("./base.sql"));
const q = (s, p) => db.query(s, p).then((r) => r.rows);
// Datos de antes de la migración
await q("insert into auth.users (id, email) values ('00000000-0000-0000-0000-000000000001', 'antiguo@correo.es')");
await q("insert into trails (name, source, points, external_id, ref, waypoints) values ('GR 7', 'fedme', '[]', 'x1', 'GR 7', '[{\"photo\":\"https://otro.sitio/a.jpg\"}]')");
await q(`insert into trails (name, source, external_id, distance_m, elev_gain_m, points) values
  ('Rota', 'fedme', 'x2', 10901, 39395, '[{"ele":534},{"ele":423},{"ele":534}]'), ('Hueco', 'fedme', 'x3', 9000, 700, '[{"ele":500},{"ele":0},{"ele":510}]'),
  ('Costa', 'fedme', 'x4', 9000, 200, '[{"ele":0},{"ele":4},{"ele":30}]'), ('Buena', 'fedme', 'x5', 9000, 900, '[{"ele":500},{"ele":900},{"ele":700}]')`);
const antes2 = await q("select * from trail_feed order by id");
const sql = f("../migrations/20261221000000_version_2.sql");
await db.exec(sql); await db.exec(sql); // dos veces: tiene que poder repetirse
let n = 0; const ok = (m) => { n++; console.log("  bien:", m); };
const despues = await q("select * from trail_feed order by id");
assert.deepEqual(despues.map(({ rating, ratings_count, ...r }) => { assert.equal(rating, null); assert.equal(ratings_count, 0); return r; }), antes2); ok("el listado de rutas da exactamente lo mismo que antes");
assert.equal((await q("select trail_kind(t) k from trail_feed t"))[0].k, "OTRO"); ok("el filtro por tipo sigue funcionando");

assert.deepEqual((await q("select name from trails where needs_elevation order by name")).map((r) => r.name), ["Hueco", "Rota"]); ok("solo se recalculan las altitudes rotas, no las de la costa");
await q("delete from trails where external_id in ('x2', 'x3', 'x4', 'x5')");

const como = async (rol, uid, fn) => { await db.exec(`set request.uid = '${uid ?? ""}'; set role ${rol}`); try { return await fn(); } finally { await db.exec("reset role; set request.uid = ''"); } };
const falla = async (p, re, m) => { await assert.rejects(p, re, m); ok(m); };
const alta = async (id, email, meta) => { await q("insert into auth.users (id, email, raw_user_meta_data) values ($1, $2, $3)", [id, email, meta]); return (await q("select username from profiles where id = $1", [id]))[0].username; };
const A = "00000000-0000-0000-0000-00000000000a", B = "00000000-0000-0000-0000-00000000000b", C = "00000000-0000-0000-0000-00000000000c";
assert.equal(await alta(A, "a@x.es", { username: "Ana Ruiz" }), "anaruiz");
assert.equal(await alta(B, "b@x.es", { username: "Ana Ruiz" }), "anaruiz1");
assert.match(await alta(C, "nombre.apellidos@x.es", {}), /^senderista\d{4}$/); ok("el nombre público ya no sale del correo");

const pts = JSON.stringify([{ lat: 37, lon: -3 }, { lat: 37.01, lon: -3 }]);
const FOTO = "https://hfsddqiybpzvhubdfuse.supabase.co/storage/v1/object/public/photos/a/1.jpg";
const sube = (u, extra = {}) => { const o = { user_id: u, name: "Mi ruta", points: pts, waypoints: "[]", ...extra }; const k = Object.keys(o); return q(`insert into trails (${k}) values (${k.map((_, i) => "$" + (i + 1))}) returning id`, Object.values(o)); };
const [{ id: ruta }] = await como("authenticated", A, () => sube(A, { cover_url: FOTO, waypoints: JSON.stringify([{ name: "x", photo: FOTO }]) })); ok("se puede publicar una ruta con foto");
await falla(como("authenticated", A, () => sube(B)), /row-level/, "no se puede publicar en nombre de otro");
await falla(como("authenticated", A, () => sube(A, { source: "fedme" })), /row-level/, "no se puede fingir un sendero homologado");
await falla(como("authenticated", A, () => sube(A, { ref: "GR 7" })), /row-level/, "ni ponerle una matrícula oficial");
await falla(como("authenticated", A, () => sube(A, { cover_url: "https://otro.sitio/x.jpg" })), /row-level/, "no se enlazan fotos de otros sitios");
await falla(como("authenticated", A, () => sube(A, { waypoints: JSON.stringify([{ photo: "http://malo.es/x" }]) })), /row-level/, "tampoco en los puntos");
await falla(como("authenticated", A, () => sube(A, { points: "[]" })), /trails_usuario_tamano/, "no se admite una ruta sin recorrido");
await falla(como("anon", null, () => sube(A)), /permission denied/, "sin cuenta no se publica");
await falla(como("authenticated", A, () => q("update trails set source = 'fedme' where id = $1", [ruta])), /row-level/, "editar tampoco permite hacerla oficial");
await como("authenticated", A, () => q("update trails set name = 'Otra' where id = $1", [ruta]));
await como("authenticated", B, () => q("update trails set name = 'Robada'"));
assert.deepEqual((await q("select name from trails order by name")).map((r) => r.name), ["GR 7", "Otra"]); ok("solo se edita lo propio");
await como("authenticated", B, () => q("delete from trails")); assert.equal((await q("select 1 from trails")).length, 2); ok("solo se borra lo propio");

const comenta = (u, r = ruta) => como("authenticated", u, () => q("insert into comments (trail_id, user_id, text) values ($1, $2, 'Hola') returning id", [r, u]));
const [{ id: com }] = await comenta(B); ok("se puede comentar");
await como("authenticated", C, () => q("delete from comments where id = $1", [com])); assert.equal((await q("select 1 from comments")).length, 1);
await como("authenticated", A, () => q("delete from comments where id = $1", [com])); assert.equal((await q("select 1 from comments")).length, 0); ok("quien publica la ruta puede quitar comentarios; un tercero no");
await como("authenticated", A, () => q("insert into blocks (blocker_id, blocked_id) values ($1, $2)", [A, B]));
await falla(comenta(B), /row-level/, "una persona bloqueada no puede comentar en tus rutas");
assert.equal((await como("authenticated", B, () => q("select * from blocks"))).length, 0); ok("nadie sabe quién le ha bloqueado");
const [{ id: priv }] = await como("authenticated", A, () => sube(A, { is_public: false })); await comenta(A, priv);
await falla(comenta(C, priv), /row-level/, "no se comenta en rutas privadas de otro");
assert.equal((await como("anon", null, () => q("select * from comment_feed"))).length, 0); ok("los comentarios de una ruta privada no se ven");
for (let i = 0; i < 9; i++) await comenta(A);
await falla(comenta(A), /demasiados comentarios/, "límite de comentarios seguidos");

await como("authenticated", C, () => q("insert into reports (reporter_id, kind, target_id, reason) values ($1, 'trail', $2, 'Peligrosa')", [C, ruta])); for (const k of ["comment", "profile"]) await como("authenticated", C, () => q("insert into reports (reporter_id, kind, target_id, reason) values ($1, $2, $3, 'Spam')", [C, k, ruta])); ok("se puede denunciar una ruta, un comentario y un perfil");
await falla(como("authenticated", C, () => q("select * from reports")), /permission denied/, "las denuncias no se pueden leer desde la app");
await falla(como("anon", null, () => q("select * from app_secrets")), /permission denied/, "los secretos tampoco");
await falla(como("authenticated", C, () => q("update profiles set username = 'Junta de Andalucía' where id = $1", [C])), /profiles_username_formato/, "no se puede usar un nombre que parezca oficial con espacios");
await falla(como("authenticated", C, () => q("update profiles set created_at = now() where id = $1", [C])), /permission denied/, "del perfil solo se cambian el nombre y la biografía");
await como("authenticated", C, () => q("update profiles set bio = 'Me gusta andar' where id = $1", [C]));

// Valoraciones
const nota = (u, n) => como("authenticated", u, () => q("insert into ratings (trail_id, user_id, stars) values ($1, $2, $3) on conflict (trail_id, user_id) do update set stars = excluded.stars", [ruta, u, n]));
await nota(C, 5); await nota(C, 4); await nota(A, 3);
assert.deepEqual((await como("anon", null, () => q("select rating, ratings_count from trail_feed where id = $1", [ruta])))[0], { rating: 3.5, ratings_count: 2 }); ok("la nota media sale en el listado y cada uno vota una vez");
await falla(nota(B, 1), /row-level/, "una persona bloqueada no puede valorar tus rutas");
await falla(nota(C, 9), /ratings_stars_check/, "la nota va de 1 a 5");
await falla(como("authenticated", C, () => q("insert into comments (trail_id, user_id, text, conditions) values ($1, $2, 'x', '{inventado}')", [ruta, C])), /comments_estado/, "el estado del camino es de una lista cerrada");
await como("authenticated", C, () => q("insert into comments (trail_id, user_id, text, conditions) values ($1, $2, 'Mucho barro', '{barro,nieve}')", [ruta, C]));
assert.deepEqual((await q("select conditions from comment_feed where user_id = $1", [C]))[0].conditions, ["barro", "nieve"]); ok("se comenta con el estado del camino");

// En directo
const vivo = (rol, u, s, p) => como(rol, u, () => q(s, p));
await falla(vivo("anon", null, "select vivo_empieza('x')"), /permission denied/, "sin cuenta no se comparte la posición");
const { id: ses, token } = (await vivo("authenticated", A, "select vivo_empieza('Veleta', '[[37,-3]]') v"))[0].v;
assert.equal(token.length, 64);
assert.equal((await vivo("authenticated", A, "select vivo_envia($1, '[[37,-3,1200,1],[37.001,-3,1210,2]]', 111, 80) v", [ses]))[0].v, true);
assert.equal((await vivo("authenticated", B, "select vivo_envia($1, '[[0,0,0,0]]') v", [ses]))[0].v, false); ok("otra persona no puede mandar puntos a tu enlace");
let mira = (await vivo("anon", null, "select vivo_mira($1) v", [token]))[0].v;
assert.equal(mira.puntos.length, 2); assert.equal(mira.bateria, 80); assert.equal(mira.quien, "anaruiz"); assert.equal(mira.ruta.length, 1); ok("con el enlace se ve por dónde va");
mira = (await vivo("anon", null, "select vivo_mira($1, 1) v", [token]))[0].v; assert.equal(mira.puntos.length, 1); assert.equal(mira.ruta.length, 0); ok("solo se piden los puntos nuevos");
assert.equal((await vivo("anon", null, "select vivo_mira($1) v", ["f".repeat(64)]))[0].v, null); ok("con otra clave no se ve nada");
await falla(vivo("anon", null, "select * from live_sessions"), /permission denied/, "la tabla no se puede leer");
await falla(vivo("authenticated", A, "select vivo_envia($1, '[[\"x\",1,2,3]]')", [ses]), /Puntos no válidos/, "no se admiten puntos con otra cosa");
await vivo("authenticated", A, "select vivo_termina($1)", [ses]);
assert.equal((await vivo("authenticated", A, "select vivo_envia($1, '[]') v", [ses]))[0].v, false); assert.ok((await vivo("anon", null, "select vivo_mira($1) v", [token]))[0].v.termino); ok("al terminar se deja de compartir");
await q("update live_sessions set expires_at = now() - interval '1 minute'"); assert.equal((await vivo("anon", null, "select vivo_mira($1) v", [token]))[0].v, null);
await vivo("authenticated", C, "select vivo_empieza('Otra')"); assert.equal((await q("select 1 from live_sessions where id = $1", [ses])).length, 0); ok("al caducar no se ve y se borra");

await falla(como("anon", null, () => q("select borrar_mi_cuenta()")), /permission denied/, "sin sesión no se borra nada");
await como("authenticated", A, () => q("select borrar_mi_cuenta()"));
assert.equal((await q("select 1 from auth.users where id = $1", [A])).length, 0); assert.deepEqual((await q("select name from trails")).map((r) => r.name), ["GR 7"]);
assert.equal((await q("select 1 from auth.users")).length, 3); ok("borrar la cuenta se lleva sus rutas y comentarios, y nada más");
await q("update trails set needs_elevation = true, points = '[]' where source = 'fedme'"); ok("el importador puede seguir actualizando los senderos oficiales");
console.log(`${n} comprobaciones correctas`);
