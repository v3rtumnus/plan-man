// Exercise figure renderer (prototype of plan-man's OWN_FIGURE media source, § 7.3 of the plan).
// A pose is a few joint angles plus targets for hands and feet (2-joint IK); props (dumbbells,
// band in its real colour, held by the body: under or around the feet, around the back, in the other
// hand; door with anchor only for exercises that need one; sofa, stair) are drawn from the same data.
// Usage: node tools/figures.mjs  → writes img/<slug>/0.svg (start) and 1.svg (end) for every figure.
// Angles in degrees, 0 = facing direction (right), 90 = up. Canvas 300 × 200 (3:2 like the photos).

export const L = { torso: 48, neck: 15, head: 10.5, upper: 27, fore: 25, thigh: 40, shin: 38, foot: 12 };
export const FLOOR = 186, ANK = 180;                       // floor line; ankle height above it
export const C = { bg: "#eef1f6", floor: "#d9dfea", near: "#2f3b5a", far: "#a3abbf", db: "#1d2230", dbBar: "#6b7280",
            door: "#e3e7ef", doorLine: "#c3cad8", sofa: "#c9bba8", sofaDark: "#b3a48f", wood: "#c8b08a" };

const rad = d => d * Math.PI / 180;
const pt = (o, len, deg) => [o[0] + len * Math.cos(rad(deg)), o[1] - len * Math.sin(rad(deg))];
const ang = (a, b) => Math.atan2(-(b[1] - a[1]), b[0] - a[0]) * 180 / Math.PI;
const dist = (a, b) => Math.hypot(b[0] - a[0], b[1] - a[1]);

// two-bone IK: root → target with bone lengths a, b; bend +1 = joint counter-clockwise of the line
function ik(root, target, a, b, bend) {
  const d = Math.min(Math.max(dist(root, target), Math.abs(a - b) + 0.01), a + b - 0.01);
  const base = ang(root, target);
  const alpha = Math.acos((a * a + d * d - b * b) / (2 * a * d)) * 180 / Math.PI;
  const joint = pt(root, a, base + bend * alpha);
  return [joint, pt(joint, b, ang(joint, target))];
}

export function solve(p) {
  const J = {};
  const s = p.scale || 1;
  const front = p.view === "front";
  J.pelvis = p.pelvis;
  J.shoulder = pt(J.pelvis, L.torso, p.torso ?? 90);
  J.head = pt(J.shoulder, L.neck, p.head ?? p.torso ?? 90);
  const sh = side => front ? [J.shoulder[0] + (side === "N" ? -15 : 15), J.shoulder[1] + 2] : J.shoulder;
  const hp = side => front ? [J.pelvis[0] + (side === "N" ? -9 : 9), J.pelvis[1]] : J.pelvis;
  const ref = t => typeof t === "string" ? J[t] : (Array.isArray(t[0]) ? [J[t[0][0]][0] + t[1], J[t[0][0]][1] + t[2]] : t);
  for (const side of ["N", "F"]) {
    const lg = p["leg" + side] || p.leg;
    const hip = hp(side);
    let knee, ankle;
    if (lg.to) [knee, ankle] = ik(hip, ref(lg.to), L.thigh, L.shin, lg.bend ?? 1);
    else { knee = pt(hip, L.thigh, lg.thigh); ankle = pt(knee, L.shin, lg.shin); }
    J["knee" + side] = knee; J["ankle" + side] = ankle;
    J["toe" + side] = pt(ankle, L.foot, lg.foot ?? (front ? -90 : -8));
  }
  for (const side of ["N", "F"]) {
    const ar = p["arm" + side] || p.arm;
    const shoulder = sh(side);
    const f = ar.short ?? 1;                          // foreshortening (arm pointing at the viewer)
    let elbow, hand;
    if (ar.to) [elbow, hand] = ik(shoulder, ref(ar.to), L.upper * f, L.fore * f, ar.bend ?? -1);
    else { elbow = pt(shoulder, L.upper * f, ar.upper); hand = pt(elbow, L.fore * f * (ar.fs ?? 1), ar.fore); }  // fs: forearm towards the viewer
    J["sh" + side] = shoulder; J["elbow" + side] = elbow; J["hand" + side] = hand;
  }
  if (front) { J.hipN = hp("N"); J.hipF = hp("F"); }
  return J;
}

const f1 = n => Math.round(n * 10) / 10;
const line = (pts, col, w) => `<polyline points="${pts.map(q => f1(q[0]) + "," + f1(q[1])).join(" ")}" fill="none" stroke="${col}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;

function dumbbell(at, deg, mode) {
  // mode "end": axis points at the viewer → one plate seen face-on; "side": full dumbbell in the image plane
  if (mode === "end") return `<circle cx="${f1(at[0])}" cy="${f1(at[1])}" r="9" fill="${C.db}"/><circle cx="${f1(at[0])}" cy="${f1(at[1])}" r="2.5" fill="${C.dbBar}"/>`;
  const a = pt(at, 12, deg), b = pt(at, -12, deg);
  const plate = q => `<rect x="${f1(q[0] - 5)}" y="${f1(q[1] - 10)}" width="10" height="20" rx="2.5" fill="${C.db}" transform="rotate(${f1(-deg)} ${f1(q[0])} ${f1(q[1])})"/>`;
  return line([a, b], C.dbBar, 5) + plate(a) + plate(b);
}

export function prop(pr, J) {
  // a point is a joint name, [["joint"], dx, dy] relative to a joint, or [x, y]
  const ref = t => typeof t === "string" ? J[t] : (Array.isArray(t[0]) ? [J[t[0][0]][0] + t[1], J[t[0][0]][1] + t[2]] : t);
  switch (pr.t) {
    case "door": {
      const x = pr.x, w = pr.w || 34;
      return `<rect x="${x}" y="14" width="${w}" height="${FLOOR - 14}" fill="${C.door}" stroke="${C.doorLine}" stroke-width="2"/>` +
        `<circle cx="${pr.side === "left" ? x + w - 3 : pr.side === "mid" ? x + w / 2 : x + 3}" cy="${pr.anchor}" r="3.5" fill="#596277"/>`;
    }
    case "band": {
      // from → via … → to; from2 is the second hand on the same band
      const path = start => [start, ...(pr.via || []), pr.to].map(ref);
      return line(path(pr.from), pr.c, 3.2) + (pr.from2 ? line(path(pr.from2), pr.c, 3.2) : "");
    }
    case "sofa": {
      const { x, w, top } = pr;
      return `<rect x="${x}" y="${top - 46}" width="22" height="${FLOOR - top + 46}" rx="6" fill="${C.sofaDark}"/>` +
        `<rect x="${x}" y="${top}" width="${w}" height="${FLOOR - top}" rx="6" fill="${C.sofa}"/>`;
    }
    case "step": return `<rect x="${pr.x}" y="${pr.top}" width="${pr.w}" height="${FLOOR - pr.top}" fill="${C.wood}"/>`;
    case "chair": {
      // side view: seat, two legs, backrest on the given side ("left" / "right") or none
      const { x, w, top } = pr;
      const leg = lx => `<rect x="${lx}" y="${top + 6}" width="4" height="${FLOOR - top - 6}" fill="${C.wood}"/>`;
      const bx = pr.back === "left" ? x : pr.back === "right" ? x + w - 5 : null;
      const back = bx === null ? "" : `<rect x="${bx}" y="${top - 40}" width="5" height="40" rx="2" fill="${C.wood}"/>`;
      return back + `<rect x="${x}" y="${top}" width="${w}" height="6" rx="2" fill="${C.wood}"/>` + leg(x + 2) + leg(x + w - 6);
    }
    case "db": return dumbbell(ref(pr.at), pr.deg ?? 0, pr.mode || "end");
    default: return "";
  }
}

export function render(scene, pose) {
  const J = solve(pose);
  const back = (scene.props || []).filter(p => ["door", "sofa", "step", "chair"].includes(p.t)).map(p => prop(p, J)).join("");
  const bands = (scene.props || []).filter(p => p.t === "band" && !p.behind && !p.front).map(p => prop(p, J)).join("");
  const bandsFront = (scene.props || []).filter(p => p.t === "band" && p.front).map(p => prop(p, J)).join("");  // in front of the arms
  const bandsBehind = (scene.props || []).filter(p => p.t === "band" && p.behind).map(p => prop(p, J)).join("");
  const dbsBack = (scene.props || []).filter(p => p.t === "db" && p.behind).map(p => prop(p, J)).join("");
  const dbs = (scene.props || []).filter(p => p.t === "db" && !p.behind).map(p => prop(p, J)).join("");
  const front = pose.view === "front";
  const limb = (side, col, w) =>
    line([front ? J["hip" + side] : J.pelvis, J["knee" + side], J["ankle" + side], J["toe" + side]], col, w);
  const arm = (side, col, w) => line([J["sh" + side], J["elbow" + side], J["hand" + side]], col, w);
  const farCol = front ? C.near : C.far;
  const body =
    (front ? "" : arm("F", farCol, 9) + limb("F", farCol, 10)) +
    (front ? line([J.hipN, J.hipF], C.near, 12) + limb("F", C.near, 10) + limb("N", C.near, 10) : "") +
    line([J.pelvis, J.shoulder], C.near, 19) +
    (front ? line([J.shN, J.shF], C.near, 12) : "") +
    `<circle cx="${f1(J.head[0])}" cy="${f1(J.head[1])}" r="${L.head}" fill="${C.near}"/>` +
    (front ? "" : limb("N", C.near, 10)) + dbsBack + bands +
    (front ? arm("F", C.near, 9) : "") + arm("N", C.near, 9);
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 200" width="600" height="400">` +
    `<rect width="300" height="200" fill="${C.bg}"/><rect y="${FLOOR}" width="300" height="${200 - FLOOR}" fill="${C.floor}"/>` +
    back + bandsBehind + body + bandsFront + dbs + `</svg>`;
}

// ---- Band colours (placeholders until delivery, § D8) ----
const BAND = { gruen: "#2f9a4f", blau: "#3567d6", schwarz: "#222" };   // TheraBand 3 m (D8)

// Nordic curl: kneeling on the mat, heels hooked under the sofa edge (knee 146/181, ankle 108/181)
const NORDIC_LEG = thigh => ({ thigh, shin: 180, foot: 180 });
const NORDIC_UP = { pelvis: [146, 141], torso: 90, head: 90, leg: NORDIC_LEG(-90),
  armN: { upper: -70, fore: 70 }, armF: { upper: -65, fore: 75 } };
// Copenhagen plank, long lever: hips on the mat, upper foot on the sofa edge, forearm on the floor
const COPENHAGEN_DOWN = { pelvis: [172, 170], torso: 17, head: 17, legN: { to: [100, 142], bend: 1, foot: 186 },
  legF: { to: [104, ANK], bend: -1, foot: 180 }, armN: { upper: -90, fore: 0 }, armF: { to: [["pelvis"], 4, -6], bend: -1 } };

// ---- Figures: every exercise without an exact free-exercise-db match ----
export const FIGURES = {
  "goblet-squat": {
    props: [{ t: "db", at: [["handN"], 3, 6], deg: 90, mode: "side" }],
    poses: [
      { pelvis: [150, 102], torso: 90, legN: { to: [153, ANK], bend: 1 }, legF: { to: [160, ANK], bend: 1 },
        armN: { to: [["shoulder"], 17, 14] }, armF: { to: [["shoulder"], 19, 14] } },
      { pelvis: [122, 146], torso: 66, head: 75, legN: { to: [153, ANK], bend: 1 }, legF: { to: [160, ANK], bend: 1 },
        armN: { to: [["shoulder"], 18, 12] }, armF: { to: [["shoulder"], 20, 12] } }]
  },
  "hip-thrust-sofa": {
    props: [{ t: "sofa", x: 8, w: 88, top: 147 }, { t: "db", at: [["pelvis"], 0, -10], mode: "end", behind: true }],
    poses: [
      { pelvis: [139, 167], torso: 150, head: 160, legN: { to: [188, ANK], bend: 1 }, legF: { to: [194, ANK], bend: 1 },
        armN: { to: [["pelvis"], -2, -12], bend: -1 }, armF: { to: [["pelvis"], 0, -12], bend: -1 } },
      { pelvis: [145, 143], torso: 180, head: 170, legN: { to: [188, ANK], bend: 1 }, legF: { to: [194, ANK], bend: 1 },
        armN: { to: [["pelvis"], -2, -12], bend: 1 }, armF: { to: [["pelvis"], 0, -12], bend: 1 } }]
  },
  // rear foot on the sofa edge, one dumbbell held upright at the chest (goblet)
  "bulgarian-goblet": {
    props: [{ t: "sofa", x: 8, w: 84, top: 147 }, { t: "db", at: [["handN"], 3, 6], deg: 90, mode: "side" }],
    poses: [
      { pelvis: [136, 106], torso: 90, legN: { to: [162, ANK], bend: 1 }, legF: { to: [90, 141], bend: 1, foot: 175 },
        armN: { to: [["shoulder"], 17, 14] }, armF: { to: [["shoulder"], 19, 14] } },
      { pelvis: [128, 132], torso: 84, head: 88, legN: { to: [164, ANK], bend: 1 }, legF: { to: [90, 141], bend: 1, foot: 175 },
        armN: { to: [["shoulder"], 18, 13] }, armF: { to: [["shoulder"], 20, 13] } }]
  },
  "single-leg-hip-thrust": {
    props: [{ t: "sofa", x: 8, w: 88, top: 147 }],
    poses: [
      { pelvis: [139, 167], torso: 150, head: 160, legN: { to: [188, ANK], bend: 1 }, legF: { thigh: 40, shin: 40, foot: 60 },
        armN: { upper: 185, fore: 182 }, armF: { upper: 182, fore: 180 } },
      { pelvis: [145, 143], torso: 180, head: 170, legN: { to: [188, ANK], bend: 1 }, legF: { thigh: 6, shin: 6, foot: 40 },
        armN: { upper: 185, fore: 182 }, armF: { upper: 182, fore: 180 } }]
  },
  "single-leg-rdl": {
    props: [{ t: "db", at: "handN", mode: "end" }],
    poses: [
      { pelvis: [150, 102], torso: 90, legF: { to: [154, ANK], bend: 1 }, legN: { to: [140, ANK], bend: 1, foot: -20 },
        armN: { upper: -92, fore: -90 }, armF: { upper: -88, fore: -86 } },
      { pelvis: [140, 106], torso: -2, head: 6, legF: { to: [154, ANK], bend: 1 }, legN: { thigh: 176, shin: 176, foot: -86 },
        armN: { upper: -90, fore: -90 }, armF: { upper: -95, fore: -95 } }]
  },
  // seated on the floor, legs straight, band looped around both feet
  "band-row-seated": {
    props: [{ t: "band", from: "handN", from2: "handF", to: [["ankleN"], 6, -4], c: BAND.blau }],
    poses: [
      { pelvis: [96, 176], torso: 80, head: 84, legN: { thigh: -1, shin: -1, foot: 82 }, legF: { thigh: 1, shin: 1, foot: 84 },
        armN: { to: [150, 140] }, armF: { to: [148, 142] } },
      { pelvis: [96, 176], torso: 95, legN: { thigh: -1, shin: -1, foot: 82 }, legF: { thigh: 1, shin: 1, foot: 84 },
        armN: { to: [["pelvis"], 16, -30], bend: -1 }, armF: { to: [["pelvis"], 14, -28], bend: -1 } }]
  },
  "face-pull-seated": {
    props: [{ t: "band", from: "handN", from2: "handF", to: [["ankleN"], 6, -4], c: BAND.gruen }],
    poses: [
      { pelvis: [96, 176], torso: 86, legN: { thigh: -1, shin: -1, foot: 82 }, legF: { thigh: 1, shin: 1, foot: 84 },
        armN: { to: [150, 112] }, armF: { to: [148, 114] } },
      { pelvis: [96, 176], torso: 93, head: 86, legN: { thigh: -1, shin: -1, foot: 82 }, legF: { thigh: 1, shin: 1, foot: 84 },
        armN: { upper: 152, fore: 18 }, armF: { upper: 148, fore: 22 } }]
  },
  // front view: band held overhead with both hands, pulled apart down to the chest
  "band-overhead-pulldown": {
    props: [{ t: "band", from: "handN", to: "handF", c: BAND.gruen }],
    poses: [
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { to: [122, 14], bend: 1 }, armF: { to: [178, 14], bend: -1 } },
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { to: [108, 66], bend: 1 }, armF: { to: [192, 66], bend: -1 } }]
  },
  // front view: one hand holds the band above the head, the other pulls down
  "single-arm-band-pulldown": {
    props: [{ t: "band", from: "handN", to: "handF", c: BAND.blau }],
    poses: [
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { to: [140, 14], bend: 1 }, armF: { to: [160, 14], bend: -1 } },
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { to: [140, 14], bend: 1 }, armF: { to: [190, 66], bend: -1 } }]
  },
  // front view: elbows at the sides, band between the hands, forearms rotate out
  "band-external-rotation": {
    props: [{ t: "band", from: "handN", to: "handF", c: BAND.gruen, front: true }],
    poses: [
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { upper: -90, fore: -15, fs: 0.5 }, armF: { upper: -90, fore: 195, fs: 0.5 } },
      { view: "front", pelvis: [150, 98], legN: { thigh: -94, shin: -92 }, legF: { thigh: -86, shin: -88 }, armN: { upper: -90, fore: 195, fs: 0.8 }, armF: { upper: -90, fore: -15, fs: 0.8 } }]
  },
  // needs a door anchor (locked without one)
  "pallof-press": {
    // side view: the anchor is beside the person (far side), so the door appears behind the body
    props: [{ t: "door", x: 112, w: 40, anchor: 86, side: "mid" }, { t: "band", from: "handN", to: [132, 86], c: BAND.blau }],
    poses: [
      { pelvis: [132, 104], torso: 90, legN: { to: [142, ANK], bend: 1 }, legF: { to: [124, ANK], bend: 1 },
        armN: { to: [["shoulder"], 20, 20], bend: -1 }, armF: { to: [["shoulder"], 18, 20], bend: -1 } },
      { pelvis: [132, 104], torso: 90, legN: { to: [142, ANK], bend: 1 }, legF: { to: [124, ANK], bend: 1 },
        armN: { upper: -10, fore: -10 }, armF: { upper: -12, fore: -12 } }]
  },
  // band around the upper back, pressed forward
  "band-chest-press": {
    props: [{ t: "band", from: "handN", from2: "handF", to: [["shoulder"], -11, 10], behind: true, c: BAND.gruen }],
    poses: [
      { pelvis: [132, 104], torso: 80, legN: { to: [150, ANK], bend: 1 }, legF: { to: [116, ANK], bend: 1 },
        armN: { to: [["shoulder"], 14, 16], bend: -1 }, armF: { to: [["shoulder"], 12, 16], bend: -1 } },
      { pelvis: [134, 104], torso: 78, legN: { to: [150, ANK], bend: 1 }, legF: { to: [116, ANK], bend: 1 },
        armN: { upper: -4, fore: -4 }, armF: { upper: -6, fore: -6 } }]
  },
  "bird-dog": {
    props: [],
    poses: [
      { pelvis: [120, 140], torso: 14, head: 8, legN: { thigh: -90, shin: 180, foot: -100 }, legF: { thigh: -92, shin: 178, foot: -100 },
        armN: { upper: -90, fore: -90 }, armF: { upper: -92, fore: -92 } },
      { pelvis: [120, 140], torso: 14, head: 10, legN: { thigh: -90, shin: 180, foot: -100 }, legF: { thigh: 178, shin: 178, foot: -95 },
        armN: { upper: 12, fore: 12 }, armF: { upper: -92, fore: -92 } }]
  },
  "pike-push-up": {
    props: [],
    poses: [
      { pelvis: [133, 104], torso: -40, head: -55, legN: { to: [104, ANK], bend: 1 }, legF: { to: [98, ANK], bend: 1 },
        armN: { to: [200, 181], bend: 1 }, armF: { to: [196, 181], bend: 1 } },
      { pelvis: [142, 110], torso: -58, head: -62, legN: { to: [104, ANK], bend: 1 }, legF: { to: [98, ANK], bend: 1 },
        armN: { to: [200, 181], bend: 1 }, armF: { to: [196, 181], bend: 1 } }]
  },
  // Football prehab (Nordic curl, Copenhagen plank): heels under / leg on the sofa edge
  "nordic-curl-partial": {
    props: [{ t: "sofa", x: 8, w: 96, top: 147 }, { t: "chair", x: 228, w: 40, top: 146, back: "right" }],
    poses: [NORDIC_UP,
      { pelvis: [171.7, 150.4], torso: 50, head: 55, leg: NORDIC_LEG(-130),
        armN: { to: [234, 140], bend: -1 }, armF: { to: [238, 140], bend: -1 } }]
  },
  "nordic-curl": {
    props: [{ t: "sofa", x: 8, w: 96, top: 147 }],
    poses: [NORDIC_UP,
      { pelvis: [183.6, 167.3], torso: 20, head: 28, leg: NORDIC_LEG(-160),
        armN: { to: [262, 181], bend: -1 }, armF: { to: [266, 181], bend: -1 } }]
  },
  "nordic-curl-full": {
    props: [{ t: "sofa", x: 8, w: 96, top: 147 }],
    poses: [
      { pelvis: [182.3, 164], torso: 25, head: 35, leg: NORDIC_LEG(-155),
        armN: { upper: -60, fore: 80 }, armF: { upper: -55, fore: 85 } },
      NORDIC_UP]
  },
  "copenhagen-plank-short": {
    props: [{ t: "sofa", x: 8, w: 98, top: 147 }],
    poses: [
      { pelvis: [140, 165], torso: 12, head: 14, legN: { thigh: 146, shin: 180, foot: 180 },
        legF: { to: [84, ANK], bend: -1, foot: 180 }, armN: { upper: -90, fore: 0 }, armF: { to: [["pelvis"], 4, -6], bend: -1 } },
      { pelvis: [145.6, 147.6], torso: -8, head: -6, legN: { thigh: 172, shin: 180, foot: 180 },
        legF: { to: [112, ANK], bend: -1, foot: 180 }, armN: { upper: -90, fore: 0 }, armF: { to: [["pelvis"], 4, -6], bend: -1 } }]
  },
  "copenhagen-plank": {
    props: [{ t: "sofa", x: 8, w: 94, top: 147 }],
    poses: [COPENHAGEN_DOWN,
      { pelvis: [177.6, 150.2], torso: -6, head: -6, legN: { to: [100, 142], bend: 1, foot: 186 },
        legF: { to: [138, ANK], bend: -1, foot: 180 }, armN: { upper: -90, fore: 0 }, armF: { to: [["pelvis"], 4, -6], bend: -1 } }]
  },
  "copenhagen-adduction": {
    props: [{ t: "sofa", x: 8, w: 94, top: 147 }],
    poses: [COPENHAGEN_DOWN,
      { pelvis: [177.6, 150.2], torso: -6, head: -6, legN: { to: [100, 142], bend: 1, foot: 186 },
        legF: { to: [104, 160], bend: 1, foot: 186 }, armN: { upper: -90, fore: 0 }, armF: { to: [["pelvis"], 4, -6], bend: -1 } }]
  },
  "pike-push-up-elevated": {
    props: [{ t: "sofa", x: 8, w: 78, top: 147 }],
    poses: [
      { pelvis: [117, 92], torso: -58, head: -70, legN: { to: [76, 143], bend: 1, foot: 20 }, legF: { to: [70, 143], bend: 1, foot: 20 },
        armN: { to: [160, 181], bend: 1 }, armF: { to: [156, 181], bend: 1 } },
      { pelvis: [123, 102], torso: -72, head: -78, legN: { to: [76, 143], bend: 1, foot: 20 }, legF: { to: [70, 143], bend: 1, foot: 20 },
        armN: { to: [162, 181], bend: 1 }, armF: { to: [158, 181], bend: 1 } }]
  }
};

// CLI: write the SVG files next to the photos
if (import.meta.url === `file://${process.argv[1]}`) {
  const fs = await import("node:fs");
  const out = process.argv[2] || new URL("../img/", import.meta.url).pathname;
  for (const [slug, f] of Object.entries(FIGURES)) {
    fs.mkdirSync(out + slug, { recursive: true });
    f.poses.forEach((p, i) => fs.writeFileSync(`${out}${slug}/${i}.svg`, render(f, p)));
  }
  console.log("figures:", Object.keys(FIGURES).length);
}
