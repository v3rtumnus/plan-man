package at.v3rtumnus.planman.fitness.catalog.figure;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Renders an exercise figure (start and end pose) as SVG from its pose definition
 * ({@code fitness_exercise.figure_json}). Java port of {@code doc/fitness/prototypes/tools/figures.mjs};
 * the output is byte-identical to the prototype (golden-file test), so both can be compared.
 *
 * <p>A pose is a few joint angles plus targets for hands and feet (2-joint IK). Props (dumbbells,
 * bands held by the body, door, sofa, stair) are drawn from the same data. A band prop names a band
 * by its number ({@code "band": 2}); its colour comes from the user's bands. Angles in degrees,
 * 0 = facing right, 90 = up. Canvas 300 × 200.
 *
 * <p>Uses {@link StrictMath} (fdlibm), like V8's Math functions, so rounding matches the prototype.
 */
public final class FigureRenderer {

    private static final double TORSO = 48, NECK = 15, HEAD = 10.5, UPPER = 27, FORE = 25, THIGH = 40, SHIN = 38,
            FOOT = 12;
    private static final int FLOOR = 186;
    private static final String BG = "#eef1f6", FLOOR_COL = "#d9dfea", NEAR = "#2f3b5a", FAR = "#a3abbf",
            DB = "#1d2230", DB_BAR = "#6b7280", DOOR = "#e3e7ef", DOOR_LINE = "#c3cad8", SOFA = "#c9bba8",
            SOFA_DARK = "#b3a48f", WOOD = "#c8b08a";

    private FigureRenderer() {
    }

    /** Both images of a figure: index 0 = start, 1 = end. */
    public static List<String> renderAll(JsonNode figure, IntFunction<String> bandColour) {
        List<String> images = new ArrayList<>();
        for (JsonNode pose : figure.get("poses")) {
            images.add(render(figure, pose, bandColour));
        }
        return images;
    }

    /** One pose of a figure. */
    public static String render(JsonNode scene, JsonNode pose, IntFunction<String> bandColour) {
        Map<String, double[]> j = solve(pose);
        List<JsonNode> props = new ArrayList<>();
        if (scene.has("props")) {
            scene.get("props").forEach(props::add);
        }
        String back = draw(props, j, bandColour, p -> List.of("door", "sofa", "step", "chair").contains(type(p)));
        String bands = draw(props, j, bandColour, p -> "band".equals(type(p)) && !flag(p, "behind") && !flag(p, "front"));
        String bandsFront = draw(props, j, bandColour, p -> "band".equals(type(p)) && flag(p, "front"));
        String bandsBehind = draw(props, j, bandColour, p -> "band".equals(type(p)) && flag(p, "behind"));
        String dbsBack = draw(props, j, bandColour, p -> "db".equals(type(p)) && flag(p, "behind"));
        String dbs = draw(props, j, bandColour, p -> "db".equals(type(p)) && !flag(p, "behind"));
        boolean front = "front".equals(text(pose, "view"));
        String farCol = front ? NEAR : FAR;
        StringBuilder body = new StringBuilder();
        if (!front) {
            body.append(arm(j, "F", farCol, 9)).append(limb(j, front, "F", farCol, 10));
        } else {
            body.append(line(List.of(j.get("hipN"), j.get("hipF")), NEAR, 12))
                    .append(limb(j, front, "F", NEAR, 10)).append(limb(j, front, "N", NEAR, 10));
        }
        body.append(line(List.of(j.get("pelvis"), j.get("shoulder")), NEAR, 19));
        if (front) {
            body.append(line(List.of(j.get("shN"), j.get("shF")), NEAR, 12));
        }
        double[] head = j.get("head");
        body.append("<circle cx=\"").append(f1(head[0])).append("\" cy=\"").append(f1(head[1]))
                .append("\" r=\"").append(num(HEAD)).append("\" fill=\"").append(NEAR).append("\"/>");
        if (!front) {
            body.append(limb(j, front, "N", NEAR, 10));
        }
        body.append(dbsBack).append(bands);
        if (front) {
            body.append(arm(j, "F", NEAR, 9));
        }
        body.append(arm(j, "N", NEAR, 9));
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 300 200\" width=\"600\" height=\"400\">"
                + "<rect width=\"300\" height=\"200\" fill=\"" + BG + "\"/><rect y=\"" + FLOOR + "\" width=\"300\" height=\""
                + (200 - FLOOR) + "\" fill=\"" + FLOOR_COL + "\"/>"
                + back + bandsBehind + body + bandsFront + dbs + "</svg>";
    }

    // ---- skeleton ----

    private static Map<String, double[]> solve(JsonNode p) {
        Map<String, double[]> j = new HashMap<>();
        boolean front = "front".equals(text(p, "view"));
        j.put("pelvis", point(p.get("pelvis")));
        double torso = number(p, "torso", 90);
        j.put("shoulder", pt(j.get("pelvis"), TORSO, torso));
        j.put("head", pt(j.get("shoulder"), NECK, number(p, "head", torso)));
        for (String side : List.of("N", "F")) {
            JsonNode lg = p.has("leg" + side) ? p.get("leg" + side) : p.get("leg");
            double[] hip = hip(j, front, side);
            double[] knee;
            double[] ankle;
            if (lg.has("to")) {
                double[][] r = ik(hip, ref(lg.get("to"), j), THIGH, SHIN, number(lg, "bend", 1));
                knee = r[0];
                ankle = r[1];
            } else {
                knee = pt(hip, THIGH, lg.get("thigh").asDouble());
                ankle = pt(knee, SHIN, lg.get("shin").asDouble());
            }
            j.put("knee" + side, knee);
            j.put("ankle" + side, ankle);
            j.put("toe" + side, pt(ankle, FOOT, number(lg, "foot", front ? -90 : -8)));
        }
        for (String side : List.of("N", "F")) {
            JsonNode ar = p.has("arm" + side) ? p.get("arm" + side) : p.get("arm");
            double[] shoulder = front
                    ? new double[]{j.get("shoulder")[0] + ("N".equals(side) ? -15 : 15), j.get("shoulder")[1] + 2}
                    : j.get("shoulder");
            double f = number(ar, "short", 1);
            double[] elbow;
            double[] hand;
            if (ar.has("to")) {
                double[][] r = ik(shoulder, ref(ar.get("to"), j), UPPER * f, FORE * f, number(ar, "bend", -1));
                elbow = r[0];
                hand = r[1];
            } else {
                elbow = pt(shoulder, UPPER * f, ar.get("upper").asDouble());
                hand = pt(elbow, FORE * f * number(ar, "fs", 1), ar.get("fore").asDouble());
            }
            j.put("sh" + side, shoulder);
            j.put("elbow" + side, elbow);
            j.put("hand" + side, hand);
        }
        if (front) {
            j.put("hipN", hip(j, true, "N"));
            j.put("hipF", hip(j, true, "F"));
        }
        return j;
    }

    private static double[] hip(Map<String, double[]> j, boolean front, String side) {
        double[] pelvis = j.get("pelvis");
        return front ? new double[]{pelvis[0] + ("N".equals(side) ? -9 : 9), pelvis[1]} : pelvis;
    }

    /** Two-bone IK: root → target with bone lengths a, b; bend +1 = joint counter-clockwise of the line. */
    private static double[][] ik(double[] root, double[] target, double a, double b, double bend) {
        double d = Math.min(Math.max(dist(root, target), Math.abs(a - b) + 0.01), a + b - 0.01);
        double base = ang(root, target);
        double alpha = StrictMath.acos((a * a + d * d - b * b) / (2 * a * d)) * 180 / Math.PI;
        double[] joint = pt(root, a, base + bend * alpha);
        return new double[][]{joint, pt(joint, b, ang(joint, target))};
    }

    private static double rad(double d) {
        return d * Math.PI / 180;
    }

    private static double[] pt(double[] o, double len, double deg) {
        return new double[]{o[0] + len * StrictMath.cos(rad(deg)), o[1] - len * StrictMath.sin(rad(deg))};
    }

    private static double ang(double[] a, double[] b) {
        return StrictMath.atan2(-(b[1] - a[1]), b[0] - a[0]) * 180 / Math.PI;
    }

    private static double dist(double[] a, double[] b) {
        return StrictMath.hypot(b[0] - a[0], b[1] - a[1]);
    }

    /** A point is a joint name, [["joint"], dx, dy] relative to a joint, or [x, y]. */
    private static double[] ref(JsonNode t, Map<String, double[]> j) {
        if (t.isString()) {
            return joint(j, t.asString());
        }
        if (t.get(0).isArray()) {
            double[] base = joint(j, t.get(0).get(0).asString());
            return new double[]{base[0] + t.get(1).asDouble(), base[1] + t.get(2).asDouble()};
        }
        return point(t);
    }

    private static double[] joint(Map<String, double[]> j, String name) {
        double[] p = j.get(name);
        if (p == null) {
            throw new IllegalArgumentException("Unknown joint: " + name);
        }
        return p;
    }

    // ---- drawing ----

    private static String limb(Map<String, double[]> j, boolean front, String side, String col, double w) {
        return line(List.of(front ? j.get("hip" + side) : j.get("pelvis"), j.get("knee" + side), j.get("ankle" + side),
                j.get("toe" + side)), col, w);
    }

    private static String arm(Map<String, double[]> j, String side, String col, double w) {
        return line(List.of(j.get("sh" + side), j.get("elbow" + side), j.get("hand" + side)), col, w);
    }

    private static String line(List<double[]> pts, String col, double w) {
        StringBuilder s = new StringBuilder("<polyline points=\"");
        for (int i = 0; i < pts.size(); i++) {
            if (i > 0) {
                s.append(' ');
            }
            s.append(f1(pts.get(i)[0])).append(',').append(f1(pts.get(i)[1]));
        }
        return s.append("\" fill=\"none\" stroke=\"").append(col).append("\" stroke-width=\"").append(num(w))
                .append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>").toString();
    }

    private static String dumbbell(double[] at, double deg, String mode) {
        if ("end".equals(mode)) {
            return "<circle cx=\"" + f1(at[0]) + "\" cy=\"" + f1(at[1]) + "\" r=\"9\" fill=\"" + DB + "\"/>"
                    + "<circle cx=\"" + f1(at[0]) + "\" cy=\"" + f1(at[1]) + "\" r=\"2.5\" fill=\"" + DB_BAR + "\"/>";
        }
        double[] a = pt(at, 12, deg);
        double[] b = pt(at, -12, deg);
        return line(List.of(a, b), DB_BAR, 5) + plate(a, deg) + plate(b, deg);
    }

    private static String plate(double[] q, double deg) {
        return "<rect x=\"" + f1(q[0] - 5) + "\" y=\"" + f1(q[1] - 10) + "\" width=\"10\" height=\"20\" rx=\"2.5\" fill=\""
                + DB + "\" transform=\"rotate(" + f1(-deg) + " " + f1(q[0]) + " " + f1(q[1]) + ")\"/>";
    }

    private static String draw(List<JsonNode> props, Map<String, double[]> j, IntFunction<String> bandColour,
                               java.util.function.Predicate<JsonNode> which) {
        StringBuilder s = new StringBuilder();
        for (JsonNode p : props) {
            if (which.test(p)) {
                s.append(prop(p, j, bandColour));
            }
        }
        return s.toString();
    }

    private static String prop(JsonNode pr, Map<String, double[]> j, IntFunction<String> bandColour) {
        switch (type(pr)) {
            case "door" -> {
                double x = pr.get("x").asDouble();
                double w = number(pr, "w", 34);
                String side = text(pr, "side");
                double cx = "left".equals(side) ? x + w - 3 : "mid".equals(side) ? x + w / 2 : x + 3;
                return "<rect x=\"" + num(x) + "\" y=\"14\" width=\"" + num(w) + "\" height=\"" + (FLOOR - 14)
                        + "\" fill=\"" + DOOR + "\" stroke=\"" + DOOR_LINE + "\" stroke-width=\"2\"/>"
                        + "<circle cx=\"" + num(cx) + "\" cy=\"" + num(pr.get("anchor").asDouble())
                        + "\" r=\"3.5\" fill=\"#596277\"/>";
            }
            case "band" -> {
                String colour = bandColour.apply(pr.get("band").asInt());
                String s = line(bandPath(pr, pr.get("from"), j), colour, 3.2);
                if (pr.has("from2")) {
                    s += line(bandPath(pr, pr.get("from2"), j), colour, 3.2);
                }
                return s;
            }
            case "sofa" -> {
                double x = pr.get("x").asDouble();
                double w = pr.get("w").asDouble();
                double top = pr.get("top").asDouble();
                return "<rect x=\"" + num(x) + "\" y=\"" + num(top - 46) + "\" width=\"22\" height=\""
                        + num(FLOOR - top + 46) + "\" rx=\"6\" fill=\"" + SOFA_DARK + "\"/>"
                        + "<rect x=\"" + num(x) + "\" y=\"" + num(top) + "\" width=\"" + num(w) + "\" height=\""
                        + num(FLOOR - top) + "\" rx=\"6\" fill=\"" + SOFA + "\"/>";
            }
            case "step" -> {
                double top = pr.get("top").asDouble();
                return "<rect x=\"" + num(pr.get("x").asDouble()) + "\" y=\"" + num(top) + "\" width=\""
                        + num(pr.get("w").asDouble()) + "\" height=\"" + num(FLOOR - top) + "\" fill=\"" + WOOD + "\"/>";
            }
            case "chair" -> {
                // side view: seat, two legs, backrest on the given side ("left" / "right") or none
                double x = pr.get("x").asDouble();
                double w = pr.get("w").asDouble();
                double top = pr.get("top").asDouble();
                String side = text(pr, "back");
                String back = "left".equals(side) ? backrest(x, top) : "right".equals(side) ? backrest(x + w - 5, top)
                        : "";
                return back + "<rect x=\"" + num(x) + "\" y=\"" + num(top) + "\" width=\"" + num(w)
                        + "\" height=\"6\" rx=\"2\" fill=\"" + WOOD + "\"/>" + chairLeg(x + 2, top)
                        + chairLeg(x + w - 6, top);
            }
            case "db" -> {
                String mode = text(pr, "mode");
                return dumbbell(ref(pr.get("at"), j), number(pr, "deg", 0), mode == null ? "end" : mode);
            }
            default -> {
                return "";
            }
        }
    }

    private static String backrest(double x, double top) {
        return "<rect x=\"" + num(x) + "\" y=\"" + num(top - 40) + "\" width=\"5\" height=\"40\" rx=\"2\" fill=\""
                + WOOD + "\"/>";
    }

    private static String chairLeg(double x, double top) {
        return "<rect x=\"" + num(x) + "\" y=\"" + num(top + 6) + "\" width=\"4\" height=\"" + num(FLOOR - top - 6)
                + "\" fill=\"" + WOOD + "\"/>";
    }

    private static List<double[]> bandPath(JsonNode pr, JsonNode start, Map<String, double[]> j) {
        List<double[]> path = new ArrayList<>();
        path.add(ref(start, j));
        if (pr.has("via")) {
            pr.get("via").forEach(v -> path.add(ref(v, j)));
        }
        path.add(ref(pr.get("to"), j));
        return path;
    }

    // ---- JSON and number helpers ----

    private static String type(JsonNode p) {
        return p.has("t") ? p.get("t").asString() : "";
    }

    private static boolean flag(JsonNode p, String name) {
        return p.has(name) && p.get(name).asBoolean();
    }

    private static String text(JsonNode p, String name) {
        return p.has(name) && !p.get(name).isNull() ? p.get(name).asString() : null;
    }

    private static double number(JsonNode p, String name, double fallback) {
        return p.has(name) && !p.get(name).isNull() ? p.get(name).asDouble() : fallback;
    }

    private static double[] point(JsonNode t) {
        return new double[]{t.get(0).asDouble(), t.get(1).asDouble()};
    }

    /** Rounds to one decimal like the prototype ({@code Math.round(n * 10) / 10}). */
    static String f1(double n) {
        return num(Math.round(n * 10) / 10.0);
    }

    /** JavaScript number formatting for the values used here: no trailing ".0", no "-0". */
    static String num(double n) {
        if (n == Math.rint(n) && Math.abs(n) < 1e15) {
            return Long.toString((long) n);
        }
        return Double.toString(n);
    }
}
