// Prototype for § 7.4: animated exercise figures and the "mannequin" style (2026-12-16).
// node tools/anim.mjs ../../../src/main/resources/fitness-seed/figures <out-dir> [slug,slug,…] → <out-dir>/sheet.svg
import fs from "node:fs";
import { solve, prop, render, L, FLOOR, C } from "./figures.mjs";

const f1 = n => Math.round(n * 10) / 10;

// ---- keyframes ----
export function lerp(a, b, t) {
  if (typeof a === "number" && typeof b === "number") return a + (b - a) * t;
  if (Array.isArray(a) && Array.isArray(b) && a.length === b.length) return a.map((x, i) => lerp(x, b[i], t));
  if (a && b && typeof a === "object" && typeof b === "object" && !Array.isArray(a)) {
    const o = {};
    for (const k of new Set([...Object.keys(a), ...Object.keys(b)])) o[k] = k in a && k in b ? lerp(a[k], b[k], t) : (a[k] ?? b[k]);
    return o;
  }
  return t < 0.5 ? a : b;
}
// any pose → angle form (limbs given by segment angles), so two poses always blend joint by joint
const angOf = (a, b) => Math.atan2(-(b[1] - a[1]), b[0] - a[0]) * 180 / Math.PI;
export function toAngles(p) {
  const J = solve(p), front = p.view === "front";
  const o = { pelvis: [...p.pelvis], torso: angOf(J.pelvis, J.shoulder), head: angOf(J.shoulder, J.head) };
  if (p.view) o.view = p.view;
  for (const s of ["N", "F"]) {
    const hip = front ? J["hip" + s] ?? J.pelvis : J.pelvis;
    o["leg" + s] = { thigh: angOf(hip, J["knee" + s]), shin: angOf(J["knee" + s], J["ankle" + s]), foot: angOf(J["ankle" + s], J["toe" + s]) };
    const ar = p["arm" + s] || p.arm, f = ar.short ?? 1;
    const upLen = Math.hypot(J["elbow" + s][0] - J["sh" + s][0], J["elbow" + s][1] - J["sh" + s][1]);
    const foLen = Math.hypot(J["hand" + s][0] - J["elbow" + s][0], J["hand" + s][1] - J["elbow" + s][1]);
    o["arm" + s] = { upper: angOf(J["sh" + s], J["elbow" + s]), fore: angOf(J["elbow" + s], J["hand" + s]),
      short: upLen / L.upper, fs: foLen / (L.fore * (upLen / L.upper)) };
  }
  return o;
}
const wrap = d => ((d + 540) % 360) - 180;
export function blend(a, b, t) {
  const A = toAngles(a), B = toAngles(b), o = { pelvis: lerp(A.pelvis, B.pelvis, t), view: A.view };
  o.torso = A.torso + wrap(B.torso - A.torso) * t;
  o.head = A.head + wrap(B.head - A.head) * t;
  for (const k of ["legN", "legF", "armN", "armF"]) {
    o[k] = {};
    for (const f of Object.keys(A[k])) o[k][f] = ["short", "fs"].includes(f) ? lerp(A[k][f], B[k][f], t) : A[k][f] + wrap(B[k][f] - A[k][f]) * t;
  }
  return o;
}
// near and far limbs swap: the other side works
export const mirror = p => ({ ...p, legN: p.legF ?? p.leg, legF: p.legN ?? p.leg, armN: p.armF ?? p.arm, armF: p.armN ?? p.arm });
const ease = t => t < 0.5 ? 2 * t * t : 1 - (-2 * t + 2) ** 2 / 2;

// ---- mannequin style ----
const M = { skin: "#e3b598", shirt: "#3b5b9a", shorts: "#273046", shoe: "#1c2029", hair: "#4a3a2e" };
const mix = (hex, to, k) => {
  const p = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16));
  const a = p(hex), b = p(to);
  return "#" + a.map((v, i) => Math.round(v + (b[i] - v) * k).toString(16).padStart(2, "0")).join("");
};
const FAR = c => mix(c, C.bg, 0.45);
const sub = (a, b) => [a[0] - b[0], a[1] - b[1]];
const add = (a, b) => [a[0] + b[0], a[1] + b[1]];
const mul = (a, k) => [a[0] * k, a[1] * k];
const unit = v => { const l = Math.hypot(v[0], v[1]) || 1; return [v[0] / l, v[1] / l]; };
const along = (a, b, t) => add(a, mul(sub(b, a), t));

// tapered segment a (radius ra) → b (radius rb), round ends
function capsule(a, b, ra, rb, col) {
  const u = unit(sub(b, a)), n = [-u[1], u[0]];
  const p = [add(a, mul(n, ra)), add(b, mul(n, rb)), sub(b, mul(n, rb)), sub(a, mul(n, ra))];
  return `<path d="M${p.map(q => f1(q[0]) + " " + f1(q[1])).join(" L")} Z" fill="${col}"/>` +
    `<circle cx="${f1(a[0])}" cy="${f1(a[1])}" r="${ra}" fill="${col}"/><circle cx="${f1(b[0])}" cy="${f1(b[1])}" r="${rb}" fill="${col}"/>`;
}
// closed Catmull-Rom spline through points
function blob(pts, col) {
  const n = pts.length, P = i => pts[(i + n) % n];
  let d = `M${f1(P(0)[0])} ${f1(P(0)[1])}`;
  for (let i = 0; i < n; i++) {
    const p0 = P(i - 1), p1 = P(i), p2 = P(i + 1), p3 = P(i + 2);
    const c1 = add(p1, mul(sub(p2, p0), 1 / 6)), c2 = sub(p2, mul(sub(p3, p1), 1 / 6));
    d += ` C${f1(c1[0])} ${f1(c1[1])} ${f1(c2[0])} ${f1(c2[1])} ${f1(p2[0])} ${f1(p2[1])}`;
  }
  return `<path d="${d}" fill="${col}"/>`;
}

function leg(J, side, hip, far) {
  const c = far ? FAR : x => x;
  const knee = J["knee" + side], ank = J["ankle" + side], toe = J["toe" + side];
  const fd = unit(sub(toe, ank));
  return capsule(hip, knee, 8.5, 6, c(M.skin)) + capsule(knee, ank, 6, 4, c(M.skin)) +
    capsule(hip, along(hip, knee, 0.5), 9.5, 7.6, c(M.shorts)) +
    capsule(sub(ank, mul(fd, 3)), toe, 4.6, 3.4, c(M.shoe));
}
function arm(J, side, far) {
  const c = far ? FAR : x => x;
  const sh = J["sh" + side], el = J["elbow" + side], hd = J["hand" + side];
  return capsule(sh, el, 5.6, 4.4, c(M.skin)) + capsule(el, hd, 4.4, 3.4, c(M.skin)) +
    capsule(sh, along(sh, el, 0.45), 6.8, 5.6, c(M.shirt)) +
    `<circle cx="${f1(hd[0])}" cy="${f1(hd[1])}" r="4.2" fill="${c(M.skin)}"/>`;
}
function torso(J, front) {
  const P = J.pelvis, S = J.shoulder, u = unit(sub(S, P)), f = [-u[1], u[0]];
  const at = (t, off) => add(add(P, mul(sub(S, P), t)), mul(f, off));
  if (front) {
    const w = [[-0.1, 13], [0.05, 15], [0.4, 12], [0.75, 16], [1.0, 17], [1.08, 10]];
    const r = w.map(([t, x]) => at(t, x)), l = w.slice().reverse().map(([t, x]) => at(t, -x));
    return blob([...r, ...l], M.shirt) + blob([at(-0.12, 14), at(0.15, 15.5), at(0.15, -15.5), at(-0.12, -14)], M.shorts);
  }
  // side view, facing the +f direction: chest in front, glutes behind
  const pts = [at(-0.12, 7), at(0.08, 10), at(0.4, 9), at(0.72, 12), at(0.95, 8), at(1.05, 0), at(0.95, -9),
    at(0.6, -9.5), at(0.25, -10), at(0.0, -13), at(-0.15, -8)];
  const shorts = [at(-0.14, 7.5), at(0.12, 10.5), at(0.2, 10.2), at(0.2, -10.6), at(0.0, -13.5), at(-0.17, -8.5)];
  return blob(pts, M.shirt) + blob(shorts, M.shorts);
}
function head(J, front) {
  const S = J.shoulder, H = J.head, u = unit(sub(H, S)), f = [-u[1], u[0]];
  const neck = capsule(S, along(S, H, 0.8), 4.6, 4.2, M.skin);
  const skull = `<circle cx="${f1(H[0])}" cy="${f1(H[1])}" r="9.6" fill="${M.skin}"/>`;
  if (front) return neck + skull + blob([add(H, mul(u, 9.8)), add(H, add(mul(u, 6), mul(f, 9))), add(H, add(mul(u, 2), mul(f, 9.7))), add(H, add(mul(u, 2), mul(f, -9.7))), add(H, add(mul(u, 6), mul(f, -9)))], M.hair);
  // hair on the back half, nose to the front
  const hair = blob([add(H, mul(u, 10)), add(H, add(mul(u, 6), mul(f, 4))), add(H, add(mul(u, 4), mul(f, -2))),
    add(H, add(mul(u, -3), mul(f, -6))), add(H, mul(f, -10.2)), add(H, add(mul(u, 7), mul(f, -7)))], M.hair);
  const nose = capsule(add(H, add(mul(u, 1), mul(f, 9))), add(H, add(mul(u, -1), mul(f, 11.2))), 1.8, 1.4, M.skin);
  return neck + skull + hair + nose;
}

export function mannequin(scene, pose) {
  const J = solve(pose);
  const front = pose.view === "front";
  const props = scene.props || [];
  const pick = fn => props.filter(fn).map(p => prop(p, J)).join("");
  const back = pick(p => ["door", "sofa", "step", "chair"].includes(p.t));
  const bands = pick(p => p.t === "band" && !p.behind && !p.front);
  const bandsFront = pick(p => p.t === "band" && p.front);
  const bandsBehind = pick(p => p.t === "band" && p.behind);
  const dbsBack = pick(p => p.t === "db" && p.behind);
  const dbs = pick(p => p.t === "db" && !p.behind);
  let body;
  if (front) {
    body = leg(J, "F", J.hipF, false) + leg(J, "N", J.hipN, false) + torso(J, true) + head(J, true) + dbsBack + bands +
      arm(J, "F", false) + arm(J, "N", false);
  } else {
    body = arm(J, "F", true) + leg(J, "F", J.pelvis, true) + torso(J, false) + head(J, false) +
      leg(J, "N", J.pelvis, false) + dbsBack + bands + arm(J, "N", false);
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 200" width="600" height="400">` +
    `<rect width="300" height="200" fill="${C.bg}"/><rect y="${FLOOR}" width="300" height="${200 - FLOOR}" fill="${C.floor}"/>` +
    back + bandsBehind + body + bandsFront + dbs + `</svg>`;
}

// ---- motion: sequence of keyframes for one rep ----
export function keyframes(fig, alternating) {
  const [p0, p1] = fig.poses;
  return alternating ? [p0, p1, p0, mirror(p1), p0] : [p0, p1, p0];
}
export function at(keys, t) {          // t in [0,1] over the whole loop
  const seg = (keys.length - 1) * t, i = Math.min(Math.floor(seg), keys.length - 2);
  return blend(keys[i], keys[i + 1], ease(seg - i));
}

// ---- contact sheet: one row per figure, classic and mannequin ----
const [, , dir, out] = process.argv;
const figs = {};
for (const f of fs.readdirSync(dir)) if (f.endsWith(".json")) figs[f.replace(".json", "")] = JSON.parse(fs.readFileSync(dir + "/" + f));
// split squat: no own figure yet (the photos show only the bottom position)
figs["split-squat"] = { props: [], poses: [
  { pelvis: [142, 104], torso: 90, legN: { to: [173, 180], bend: 1 }, legF: { to: [104, 173], bend: 1, foot: -38 },
    armN: { upper: -95, fore: -92 }, armF: { upper: -88, fore: -86 } },
  { pelvis: [140, 138], torso: 90, legN: { to: [173, 180], bend: 1 }, legF: { to: [104, 173], bend: 1, foot: -38 },
    armN: { upper: -95, fore: -92 }, armF: { upper: -88, fore: -86 } }] };
const ALT = new Set(["bird-dog"]);
const want = (process.argv[4] || "split-squat,bulgarian-split-squat,goblet-squat,single-leg-rdl,bird-dog,face-pull-seated,nordic-curl,copenhagen-plank").split(",");
const N = 5, W = 300, H = 200, G = 6;
let cells = "";
want.forEach((slug, row) => {
  const fig = figs[slug];
  (fig.props || []).forEach(p => { if (p.t === "band" && !p.c) p.c = "#2f9a4f"; });
  const keys = keyframes(fig, ALT.has(slug));
  for (let i = 0; i < N; i++) {
    const t = ALT.has(slug) ? i / (N - 1) : (i / (N - 1)) / 2;   // non-alternating: start → bottom only
    const pose = at(keys, t);
    for (const [k, r] of [[0, render], [1, mannequin]]) {
      const svg = r(fig, pose).replace(/^<svg[^>]*>/, "").replace(/<\/svg>$/, "");
      cells += `<svg x="${i * (W + G)}" y="${(row * 2 + k) * (H + G)}" width="${W}" height="${H}" viewBox="0 0 300 200">${svg}</svg>`;
    }
  }
});
const sheet = `<svg xmlns="http://www.w3.org/2000/svg" width="${N * (W + G)}" height="${want.length * 2 * (H + G)}"><rect width="100%" height="100%" fill="#fff"/>${cells}</svg>`;
fs.writeFileSync(out + "/sheet.svg", sheet);
console.log("rows", want.length);
