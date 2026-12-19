# Posing, props, camera and rendering for the exercise animations. Used by render.py with exercises.py.
#
# World: floor z = 0, the figure faces -Y, its left side is +X. A pose is built in three steps: place the body
# (pelvis position, body rotation, spine bend), read landmarks of the placed body (shoulders, hips, chest), then
# set the hand and foot targets (IK) relative to them. Joints that must not move are placed exactly from the bone
# lengths, so the IK never has to stretch or shift them.
import bpy, math
from mathutils import Vector, Matrix, Euler, Quaternion

BG = "#eef1f6"
BAND = "#d08c3a"            # one neutral band colour; the band level is shown next to the load in the app
SIDES = (("l", 1), ("r", -1))


def srgb(h):
    return tuple((int(h[i:i + 2], 16) / 255) ** 2.2 for i in (1, 3, 5))


def material(name, hex_rgb, rough=0.6, metal=0.0):
    m = bpy.data.materials.get(name)
    if m:
        return m
    m = bpy.data.materials.new(name); m.use_nodes = True
    p = m.node_tree.nodes["Principled BSDF"]
    p.inputs["Base Color"].default_value = (*srgb(hex_rgb), 1)
    p.inputs["Roughness"].default_value = rough
    p.inputs["Metallic"].default_value = metal
    return m


def V(*a):
    return Vector(a[0] if len(a) == 1 else a)


class Figure:
    """The rigged human of human.blend with IK targets, a body control and keyframing."""

    def __init__(self):
        self.rig = bpy.data.objects["rig"]
        self.pb = self.rig.pose.bones
        m = self.rig.matrix_world
        self.rest = {b.name: m @ b.head_local for b in self.rig.data.bones}
        self.rest_rot = {b.name: (m @ b.matrix_local).to_quaternion() for b in self.rig.data.bones}
        R = self.rest
        self.upper = (R["lowerarm_l"] - R["upperarm_l"]).length
        self.fore = (R["hand_l"] - R["lowerarm_l"]).length
        self.thigh = (R["calf_l"] - R["thigh_l"]).length
        self.shin = (R["foot_l"] - R["calf_l"]).length
        self.ankle_z = R["foot_l"].z
        self.pelvis0 = R["pelvis"].copy()
        for o in bpy.data.objects:          # the skin pokes through the sleeves when the arms are raised
            if "casualsuit" in o.name:
                d = o.modifiers.new("loose", "DISPLACE"); d.mid_level, d.strength = 0.0, 0.006
        # body control: rotates the whole figure about the pelvis
        self.ctl = self.empty("ctl", self.pelvis0)
        self.ctl.rotation_mode = "XYZ"
        self.rig.parent = self.ctl
        self.rig.matrix_parent_inverse = Matrix.Translation(-self.pelvis0)
        self.tg, self.pole = {}, {}
        for s, _ in SIDES:
            for end, chain, joint in (("hand", "lowerarm", "elbow"), ("foot", "calf", "knee")):
                t = self.empty(f"{end}_{s}", R[f"{end}_{s}"]); t.rotation_mode = "QUATERNION"
                t.rotation_quaternion = self.rest_rot[f"{end}_{s}"]
                p = self.empty(f"{joint}_{s}", R[f"{chain}_{s}"] + V(0, 0.5 if end == "hand" else -0.5, 0))
                c = self.pb[f"{chain}_{s}"].constraints.new("IK")
                c.target, c.pole_target, c.pole_angle, c.chain_count = t, p, math.radians(-90), 2
                r = self.pb[f"{end}_{s}"].constraints.new("COPY_ROTATION"); r.target = t; r.name = "orient"
                self.tg[f"{end}_{s}"], self.pole[f"{joint}_{s}"] = t, p
        self.spine_bones = ("spine_01", "spine_02", "spine_03", "neck_01", "head")
        for n in self.spine_bones + ("clavicle_l", "clavicle_r", "ball_l", "ball_r"):
            self.pb[n].rotation_mode = "XYZ"
        self.fingers = [b for b in self.pb if b.name.split("_")[0] in ("index", "middle", "ring", "pinky", "thumb")]
        for b in self.fingers:
            b.rotation_mode = "XYZ"
        self.keys = []          # (frame, controls)
        self.frame = 1

    @staticmethod
    def empty(name, loc):
        o = bpy.data.objects.new(name, None); bpy.context.scene.collection.objects.link(o)
        o.location = loc
        return o

    # ---- rest frames of hands and feet (for orientation by two directions) ----
    def _rest_axes(self, end, s):
        m = self.rig.matrix_world.to_3x3() @ self.rig.data.bones[f"{end}_{s}"].matrix_local.to_3x3()
        y0 = (m @ V(0, 1, 0)).normalized()
        R = self.rest
        if end == "hand":
            across = R[f"index_01_{s}"] - R[f"pinky_01_{s}"]
            n0 = y0.cross(across).normalized()
            if n0.dot(V(-R[f"hand_{s}"].x, 0, 0)) < 0:      # the palm faces the thigh in the rest pose
                n0 = -n0
            y0 = (R[f"middle_01_{s}"] - R[f"hand_{s}"]).normalized()   # along the fingers
        else:
            y0 = (R[f"ball_{s}"] - R[f"foot_{s}"]).normalized()        # towards the toes
            n0 = V(0, 0, -1)                                            # sole
        n0 = (n0 - y0 * n0.dot(y0)).normalized()
        return y0, n0

    def orient(self, end, s, along, normal):
        """World rotation of hand/foot <s> with fingers/toes along `along` and palm/sole facing `normal`."""
        y0, n0 = self._rest_axes(end, s)
        y1 = V(along).normalized(); n1 = V(normal); n1 = (n1 - y1 * n1.dot(y1)).normalized()
        m0 = Matrix((y0, n0, y0.cross(n0))).transposed(); m1 = Matrix((y1, n1, y1.cross(n1))).transposed()
        return (m1 @ m0.transposed()).to_quaternion() @ self.rest_rot[f"{end}_{s}"]

    def update(self):
        bpy.context.view_layer.update()

    def world(self, bone, at="head"):
        b = self.pb[bone]
        return self.rig.matrix_world @ (b.head if at == "head" else b.tail)

    # ---- keyframes ----
    def pose(self):
        return Pose(self)

    def key(self, controls, seconds=0.0, hold=0.0, fps=24):
        """Moves to `controls` in `seconds`, then holds."""
        self.frame += round(seconds * fps)
        self.keys.append((self.frame, controls))
        if hold:
            self.frame += round(hold * fps)
            self.keys.append((self.frame, controls))

    def apply(self, c):
        self.ctl.location = c["pelvis"]
        self.ctl.rotation_euler = Euler([math.radians(a) for a in c["body"]])
        for n in self.spine_bones + ("clavicle_l", "clavicle_r", "ball_l", "ball_r"):
            self.pb[n].rotation_euler = Euler([math.radians(a) for a in c["bones"].get(n, (0, 0, 0))])
        for k, t in self.tg.items():
            t.location = c["targets"][k]
            t.rotation_quaternion = c["rot"][k][0]
            self.pb[k].constraints["orient"].influence = c["rot"][k][1]
        for k, p in self.pole.items():
            p.location = c["poles"][k]
        for b in self.fingers:
            side = b.name[-1]; kind = c["grip"][side]
            b.rotation_euler = Euler([math.radians(a) for a in GRIPS[kind](b.name)])
        for name, (loc, rot) in c["props"].items():
            o = bpy.data.objects[name]; o.location = loc; o.rotation_mode = "QUATERNION"; o.rotation_quaternion = rot

    def bake(self):
        objs = [self.ctl, *self.tg.values(), *self.pole.values()]
        props = {n for _, c in self.keys for n in c["props"]}
        for frame, c in self.keys:
            self.apply(c)
            self.ctl.keyframe_insert("location", frame=frame); self.ctl.keyframe_insert("rotation_euler", frame=frame)
            for n in self.spine_bones + ("clavicle_l", "clavicle_r", "ball_l", "ball_r"):
                self.pb[n].keyframe_insert("rotation_euler", frame=frame)
            for t in self.tg.values():
                t.keyframe_insert("location", frame=frame); t.keyframe_insert("rotation_quaternion", frame=frame)
            for k in self.tg:
                self.pb[k].constraints["orient"].keyframe_insert("influence", frame=frame)
            for p in self.pole.values():
                p.keyframe_insert("location", frame=frame)
            for b in self.fingers:
                b.keyframe_insert("rotation_euler", frame=frame)
            for n in props:
                o = bpy.data.objects[n]; o.keyframe_insert("location", frame=frame)
                o.keyframe_insert("rotation_quaternion", frame=frame)
        for o in [*objs, self.rig, *[bpy.data.objects[n] for n in props]]:
            ad = o.animation_data
            if ad and ad.action:
                for fc in _fcurves(ad.action):
                    for kp in fc.keyframe_points:
                        kp.interpolation = "BEZIER"; kp.easing = "AUTO"
                        kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"


def _fcurves(action):
    if hasattr(action, "fcurves") and action.fcurves:
        return list(action.fcurves)
    out = []
    for layer in getattr(action, "layers", []):
        for strip in layer.strips:
            for bag in strip.channelbags:
                out.extend(bag.fcurves)
    return out


def _finger(kind):
    def f(name):
        part, joint = name.split("_")[0], name.split("_")[1]
        if kind == "open":
            return (8 if part != "thumb" else 0, 0, 0)
        if kind == "flat":
            return (0, 0, 0)
        if kind == "fist":
            if part == "thumb":
                return ({"01": 25, "02": 45, "03": 40}[joint], 0, 0)
            return ({"01": 60, "02": 95, "03": 55}[joint], 0, 0)
        if kind == "grip":          # around a dumbbell handle
            if part == "thumb":
                return ({"01": 25, "02": 40, "03": 30}[joint], 0, 0)
            return ({"01": 50, "02": 80, "03": 45}[joint], 0, 0)
        if kind == "relaxed":
            if part == "thumb":
                return (10, 0, 0)
            return ({"01": 15, "02": 25, "03": 15}[joint], 0, 0)
        raise ValueError(kind)
    return f


GRIPS = {k: _finger(k) for k in ("open", "flat", "fist", "grip", "relaxed")}


class Pose:
    """One keyframe. Place the body first, then read landmarks and set hands and feet."""

    def __init__(self, fig):
        self.f = fig
        self.c = {"pelvis": fig.pelvis0.copy(), "body": (0, 0, 0), "bones": {}, "targets": {}, "rot": {}, "poles": {},
                  "grip": {"l": "relaxed", "r": "relaxed"}, "props": {}}
        self._placed = False

    # -- body --
    def body(self, pelvis=None, rot=(0, 0, 0), spine=0.0, neck=0.0, head=0.0, twist=0.0, side=0.0, bones=None):
        """pelvis: world position of the pelvis. rot: body rotation in degrees (X+ tips the top forward, -90 lies
        on the back with the head towards +Y, +90 lies face down with the head towards -Y). spine: forward bend in
        degrees spread over the three spine bones; twist turns the chest (Z), side bends sideways (Y)."""
        c = self.c
        c["pelvis"] = V(pelvis) if pelvis is not None else self.f.pelvis0.copy()
        c["body"] = tuple(rot)
        for n, share in (("spine_01", 0.3), ("spine_02", 0.3), ("spine_03", 0.4)):
            c["bones"][n] = (spine * share, side * share, twist * share)
        c["bones"]["neck_01"] = (neck, 0, 0); c["bones"]["head"] = (head, 0, 0)
        for k, v in (bones or {}).items():
            c["bones"][k] = v
        f = self.f
        f.ctl.location = c["pelvis"]; f.ctl.rotation_euler = Euler([math.radians(a) for a in rot])
        for n in f.spine_bones + ("clavicle_l", "clavicle_r"):
            f.pb[n].rotation_euler = Euler([math.radians(a) for a in c["bones"].get(n, (0, 0, 0))])
        f.update()
        self._placed = True
        self.R = f.ctl.matrix_world.to_3x3()        # body orientation
        # defaults: limbs hang at rest relative to the body
        for s, x in SIDES:
            self.hand(s, self.shoulder(s) + self.dir(0.12 * x, -0.06, -1).normalized() * (f.upper + f.fore) * 0.98,
                      grip="relaxed")
            self.foot(s, self.hip(s) + self.dir(0.02 * x, 0, -1).normalized() * (f.thigh + f.shin) * 0.995)
        return self

    def dir(self, *v):
        """A direction in the body frame (x left, -y front, z up) as a world vector."""
        return self.R @ V(*v)

    # -- landmarks of the placed body --
    def shoulder(self, s):
        return self.f.world(f"upperarm_{s}")

    def hip(self, s):
        return self.f.world(f"thigh_{s}")

    def chest(self, fwd=0.13):
        """Front of the chest at nipple height."""
        return self.f.world("spine_03").lerp(self.f.world("spine_03", "tail"), 0.45) + self.dir(0, -fwd, 0)

    def neck(self):
        return self.f.world("neck_01")

    def head_top(self):
        return self.f.world("head", "tail")

    def pelvis(self):
        return self.f.world("pelvis")

    # -- limbs --
    def hand(self, s, wrist, fingers=None, palm=None, elbow=None, grip=None):
        """wrist: world position of the wrist. fingers/palm: world directions (None leaves the hand to the IK).
        elbow: world direction the elbow points to (default back and out)."""
        x = 1 if s == "l" else -1
        w = V(wrist)
        self.c["targets"][f"hand_{s}"] = w
        if fingers is not None:
            self.c["rot"][f"hand_{s}"] = (self.f.orient("hand", s, fingers, palm), 1.0)
        else:
            self.c["rot"][f"hand_{s}"] = (self.f.rest_rot[f"hand_{s}"], 0.0)
        d = V(elbow) if elbow is not None else self.dir(0.4 * x, 1, -0.3)
        self.c["poles"][f"elbow_{s}"] = self.shoulder(s).lerp(w, 0.5) + d.normalized() * 0.6
        if grip:
            self.c["grip"][s] = grip
        return self

    def foot(self, s, ankle, toes=None, sole=None, knee=None):
        """ankle: world position of the ankle. toes/sole: world directions (default: toes to the body's front,
        sole down). knee: world direction the knee points to (default the body's front)."""
        x = 1 if s == "l" else -1
        a = V(ankle)
        self.c["targets"][f"foot_{s}"] = a
        toes = V(toes) if toes is not None else self.dir(0.15 * x, -1, 0)
        sole = V(sole) if sole is not None else self.dir(0, 0, -1)
        self.c["rot"][f"foot_{s}"] = (self.f.orient("foot", s, toes, sole), 1.0)
        d = V(knee) if knee is not None else self.dir(0.15 * x, -1, 0)
        self.c["poles"][f"knee_{s}"] = self.hip(s).lerp(a, 0.5) + d.normalized() * 0.6
        return self

    def stand(self, s, x=None, y=0.0, turn=8.0):
        """Foot flat on the floor."""
        xs = 1 if s == "l" else -1
        x = (0.12 if x is None else x) * xs
        t = math.radians(turn) * xs
        return self.foot(s, (x, y, self.f.ankle_z), toes=(math.sin(t), -math.cos(t), 0), sole=(0, 0, -1))

    def arm_to(self, s, direction, bend=0.0):
        """The wrist an arm's length (shortened by `bend` metres) from the shoulder in `direction`."""
        return self.shoulder(s) + V(direction).normalized() * ((self.f.upper + self.f.fore) * 0.985 - bend)

    def elbow_fixed(self, s, upper_dir, fore_dir, elbow_hint=None, **kw):
        """Upper arm and forearm directions given exactly: the elbow lands where the bone lengths put it."""
        e = self.shoulder(s) + V(upper_dir).normalized() * self.f.upper
        w = e + V(fore_dir).normalized() * self.f.fore
        mid = self.shoulder(s).lerp(w, 0.5)
        hint = (e - mid) if (e - mid).length > 1e-3 else (V(elbow_hint) if elbow_hint else self.dir(0, 1, 0))
        return self.hand(s, w, elbow=hint, **kw)

    def knee_fixed(self, s, thigh_dir, shin_dir, **kw):
        k = self.hip(s) + V(thigh_dir).normalized() * self.f.thigh
        a = k + V(shin_dir).normalized() * self.f.shin
        mid = self.hip(s).lerp(a, 0.5)
        hint = (k - mid) if (k - mid).length > 1e-3 else self.dir(0, -1, 0)
        return self.foot(s, a, knee=hint, **kw)

    def toes_bent(self, s, deg):
        """Bends the toes (heel raised, toes flat on the floor)."""
        self.c["bones"][f"ball_{s}"] = (-deg, 0, 0)
        return self

    def prop(self, name, loc, rot=None):
        self.c["props"][name] = (V(loc), rot if rot is not None else Quaternion())
        return self

    def mirrored(self):
        """The same pose with left and right swapped (for ALTERNATING exercises)."""
        out = Pose(self.f); out.c = mirror(self.c)
        return out

    def done(self):
        return self.c


def body_rot(pitch=0.0, roll=0.0, yaw=0.0):
    """Body rotation in degrees (XYZ Euler) from pitch about X (+ tips the top forward), then a roll about the
    body's long axis (+ lays the left side down), then yaw about the vertical."""
    m = (Matrix.Rotation(math.radians(yaw), 3, "Z") @ Matrix.Rotation(math.radians(pitch), 3, "X")
         @ Matrix.Rotation(math.radians(roll), 3, "Y"))
    return tuple(math.degrees(a) for a in m.to_euler("XYZ"))


def body_axes(up, front):
    """Body rotation in degrees (XYZ Euler) that points the head along `up` and the chest along `front`."""
    u = V(up).normalized(); f = V(front); f = (f - u * f.dot(u)).normalized()
    back = -f
    left = back.cross(u)
    m = Matrix((left, back, u)).transposed()       # columns: rest x (left), rest y (back), rest z (up)
    return tuple(math.degrees(a) for a in m.to_euler("XYZ"))


def mirror(c):
    """Pose controls with left and right swapped."""
    m = lambda v: V(-v.x, v.y, v.z)
    mq = lambda q: Quaternion((q.w, q.x, -q.y, -q.z))
    sw = lambda k: k[:-1] + ("r" if k[-1] == "l" else "l")
    out = {"pelvis": m(c["pelvis"]), "body": (c["body"][0], -c["body"][1], -c["body"][2]),
           "bones": {(sw(k) if k[-2:] in ("_l", "_r") else k): (v[0], -v[1], -v[2]) for k, v in c["bones"].items()},
           "targets": {sw(k): m(v) for k, v in c["targets"].items()},
           "rot": {sw(k): (mq(q), w) for k, (q, w) in c["rot"].items()},
           "poles": {sw(k): m(v) for k, v in c["poles"].items()},
           "grip": {"l": c["grip"]["r"], "r": c["grip"]["l"]},
           "props": {n: (m(l), mq(q)) for n, (l, q) in c["props"].items()}}
    return out


# ---- props ----
def box(name, size, loc, mat, bevel=0.01, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc, rotation=rot)
    o = bpy.context.object; o.name = name; o.scale = size
    bpy.ops.object.transform_apply(scale=True)
    if bevel:
        m = o.modifiers.new("bevel", "BEVEL"); m.width = bevel; m.segments = 3
    o.data.materials.append(mat)
    for p in o.data.polygons:
        p.use_smooth = True
    return o


def cylinder(name, r, depth, loc, mat, rot=(0, 0, 0), verts=32):
    bpy.ops.mesh.primitive_cylinder_add(radius=r, depth=depth, location=loc, rotation=rot, vertices=verts)
    o = bpy.context.object; o.name = name; o.data.materials.append(mat)
    m = o.modifiers.new("bevel", "BEVEL"); m.width = min(0.004, r / 4); m.segments = 2
    for p in o.data.polygons:
        p.use_smooth = True
    o.data.shade_auto_smooth() if hasattr(o.data, "shade_auto_smooth") else None
    return o


def join(name, parts):
    bpy.ops.object.select_all(action="DESELECT")
    for p in parts:
        p.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    bpy.ops.object.join()
    o = bpy.context.object; o.name = name
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)   # local axes = world axes
    return o


def dumbbell(name, kg=8.0):
    """A hex dumbbell along its local X axis, centred on the grip."""
    iron, steel = material("iron", "#2b2d31", 0.45), material("steel", "#b8bcc4", 0.3, 1.0)
    r = 0.045 + 0.006 * kg ** 0.5 if kg < 15 else 0.075
    w = 0.03 + 0.0035 * kg
    parts = [cylinder(name + "_h", 0.016, 0.15, (0, 0, 0), steel, rot=(0, math.pi / 2, 0))]
    for sx in (-1, 1):
        parts.append(cylinder(name + "_p", r, w, (sx * (0.075 + w / 2), 0, 0), iron, rot=(0, math.pi / 2, 0), verts=6))
    return join(name, parts)


def hold(fig, prop, s, along=0.075, palm=0.028):
    """Attaches a prop (local X = across the palm) to the hand bone at the grip point."""
    hb = fig.rig.data.bones[f"hand_{s}"]
    y0, n0 = fig._rest_axes("hand", s)
    across = y0.cross(n0)
    grip = fig.rest[f"hand_{s}"] + y0 * along + n0 * palm
    m = Matrix((across, y0, across.cross(y0))).transposed().to_4x4()
    m.translation = grip
    prop.matrix_world = m
    c = prop.constraints.new("CHILD_OF"); c.target = fig.rig; c.subtarget = hb.name
    c.inverse_matrix = (fig.rig.matrix_world @ hb.matrix_local).inverted()
    return prop


def mat_floor(loc=(0, 0, 0), size=(0.62, 1.85), rot=0.0):
    return box("mat", (size[0], size[1], 0.008), (loc[0], loc[1], 0.004), material("mat", "#3c4654", 0.9), 0.003,
               rot=(0, 0, math.radians(rot)))


def sofa(loc=(0, 0, 0), rot=0.0):
    """Seat front edge along local -Y at loc; seat height 0.42 m."""
    fab, foot = material("fabric", "#8d939c", 0.95), material("wood", "#7a5b3d", 0.6)
    p = [box("s_base", (1.7, 0.85, 0.2), (0, 0.425, 0.17), fab, 0.03),
         box("s_seat", (1.5, 0.8, 0.14), (0, 0.42, 0.35), fab, 0.05),
         box("s_back", (1.7, 0.22, 0.5), (0, 0.78, 0.6), fab, 0.06),
         box("s_arm_l", (0.12, 0.85, 0.3), (0.8, 0.425, 0.42), fab, 0.05),
         box("s_arm_r", (0.12, 0.85, 0.3), (-0.8, 0.425, 0.42), fab, 0.05)]
    for x in (-0.78, 0.78):
        for y in (0.05, 0.8):
            p.append(box("s_leg", (0.05, 0.05, 0.07), (x, y, 0.035), foot, 0.005))
    o = join("sofa", p)
    o.location = loc; o.rotation_euler = (0, 0, math.radians(rot))
    return o


def chair(loc=(0, 0, 0), rot=0.0, back=True):
    """Seat centre at loc, front edge towards local -Y; seat height 0.46 m."""
    wood = material("chairwood", "#9b7653", 0.55)
    p = [box("c_seat", (0.44, 0.42, 0.035), (0, 0, 0.445), wood, 0.008)]
    for x in (-0.19, 0.19):
        for y in (-0.18, 0.18):
            p.append(box("c_leg", (0.032, 0.032, 0.43), (x, y, 0.215), wood, 0.004))
    if back:
        for x in (-0.19, 0.19):
            p.append(box("c_post", (0.032, 0.032, 0.45), (x, 0.18, 0.69), wood, 0.004))
        p.append(box("c_back", (0.42, 0.025, 0.14), (0, 0.18, 0.84), wood, 0.006))
    o = join("chair", p)
    o.location = loc; o.rotation_euler = (0, 0, math.radians(rot))
    return o


def step(loc=(0, 0, 0), rot=0.0, h=0.18):
    o = box("step", (0.9, 0.32, h), (0, 0, h / 2), material("stepwood", "#a07c58", 0.6), 0.01)
    o.location = (loc[0], loc[1], h / 2); o.rotation_euler = (0, 0, math.radians(rot))
    return o


def doorframe(loc=(0, 0, 0), bar=False, bar_out=0.30):
    """A door opening across the X axis at loc (y), with an optional pull-up bar."""
    wall, white = material("wall", "#d9d5ce", 0.9), material("frame", "#f4f2ee", 0.5)
    p = [box("w_l", (1.0, 0.14, 2.4), (-0.95, 0, 1.2), wall, 0.0), box("w_r", (1.0, 0.14, 2.4), (0.95, 0, 1.2), wall, 0.0),
         box("w_t", (0.9, 0.14, 0.38), (0, 0, 2.21), wall, 0.0),
         box("f_l", (0.05, 0.18, 2.02), (-0.43, 0, 1.01), white, 0.004), box("f_r", (0.05, 0.18, 2.02), (0.43, 0, 1.01), white, 0.004),
         box("f_t", (0.86, 0.18, 0.05), (0, 0, 2.03), white, 0.004)]   # top bar ends inside the posts: flush faces render black
    o = join("door", p); o.location = loc
    if bar:
        cylinder("bar", 0.016, 0.86, (loc[0], loc[1] - bar_out, 1.98), material("steel", "#b8bcc4", 0.3, 1.0), rot=(0, math.pi / 2, 0))
    return o


class Band:
    """An elastic band through points that are recomputed every frame (functions returning world positions)."""

    def __init__(self, fig, *points, r=0.007):
        self.f, self.points = fig, points
        cu = bpy.data.curves.new("band", "CURVE"); cu.dimensions = "3D"; cu.bevel_depth = r; cu.bevel_resolution = 2
        self.sp = cu.splines.new("POLY"); self.sp.points.add(len(points) - 1)
        o = bpy.data.objects.new("band", cu); bpy.context.scene.collection.objects.link(o)
        o.data.materials.append(material("band", BAND, 0.55))
        bpy.app.handlers.frame_change_post.append(self.update)

    def update(self, *_):
        for i, p in enumerate(self.points):
            q = p() if callable(p) else V(p)
            self.sp.points[i].co = (*q, 1)


class Follow:
    """A prop that follows a point (a function returning a world position) every frame in x and y; z stays."""

    def __init__(self, obj, point, offset=(0.0, 0.0)):
        self.o, self.point, self.off = obj, point, offset
        bpy.app.handlers.frame_change_post.append(self.update)

    def update(self, *_):
        p = self.point()
        self.o.location.x, self.o.location.y = p.x + self.off[0], p.y + self.off[1]


def towel(size=(0.42, 0.26)):
    """A folded towel lying on the floor."""
    return box("towel", (size[0], size[1], 0.012), (0, 0, 0.006), material("towel", "#5f93ad", 0.95), 0.004)


def fist(fig, s):
    """World position of the inside of the fist (where a band runs through)."""
    return fig.world(f"hand_{s}").lerp(fig.world(f"middle_01_{s}"), 0.65)


# ---- scene, camera, render ----
def scene(fps=24):
    sc = bpy.context.scene
    sc.render.engine = "CYCLES"; sc.cycles.device = "CPU"; sc.cycles.use_denoising = True
    sc.cycles.denoising_quality, sc.cycles.denoising_prefilter = "FAST", "FAST"   # 4 s instead of 6.4 s a frame, same look
    sc.cycles.max_bounces = 4; sc.cycles.diffuse_bounces = 2; sc.cycles.glossy_bounces = 2
    sc.cycles.transmission_bounces = 2; sc.cycles.transparent_max_bounces = 4
    sc.render.fps = fps
    sc.view_settings.view_transform = "AgX"
    w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True
    w.node_tree.nodes["Background"].inputs[0].default_value = (*srgb(BG), 1)
    w.node_tree.nodes["Background"].inputs[1].default_value = 0.9
    bpy.ops.mesh.primitive_plane_add(size=40); fl = bpy.context.object; fl.name = "floor"; fl.is_shadow_catcher = True
    sc.render.film_transparent = True
    for loc, energy, size in (((2.5, -2.5, 3.5), 900, 3), ((-3, 1.5, 2.5), 300, 4), ((0.5, 3.0, 3.0), 200, 3)):
        bpy.ops.object.light_add(type="AREA", location=loc); li = bpy.context.object
        li.data.energy = energy; li.data.size = size
        li.rotation_euler = (V(0, 0, 0.8) - li.location).to_track_quat("-Z", "Y").to_euler()
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam
    cam.data.lens = 50
    return sc


def frame_camera(sc, fig, azimuth, elevation, frames, extra=(), margin=0.1, aim_z=None, min_z=None):
    """Points the camera from `azimuth` (degrees; 0 = from the front, 90 = from the figure's left side) and
    `elevation` (degrees above the horizon) and backs it off until the body (and `extra` objects) fit at every
    frame in `frames`."""
    cam = sc.camera
    a, e = math.radians(azimuth), math.radians(elevation)
    d = V(math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e))      # from the target to the camera
    pts = []
    meshes = [o for o in bpy.data.objects if o.type == "MESH" and o.parent == fig.rig]
    for f in frames:
        sc.frame_set(f)
        dg = bpy.context.evaluated_depsgraph_get()
        for o in meshes + [o for o in extra if o.type in ("MESH", "CURVE")]:
            ev = o.evaluated_get(dg)
            try:
                me = ev.to_mesh()
            except RuntimeError:
                continue
            step = max(1, len(me.vertices) // 600)
            vs = me.vertices
            pts += [ev.matrix_world @ vs[i].co for i in range(0, len(vs), step)]
            ev.to_mesh_clear()
    if min_z is not None:
        pts = [p for p in pts if p.z >= min_z]
    lo = V(min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts))
    hi = V(max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts))
    c = (lo + hi) / 2
    if aim_z is not None:
        c.z = aim_z
    rot = (-d).to_track_quat("-Z", "Y")
    m = rot.to_matrix()
    right, up, fwd = m.col[0], m.col[1], -m.col[2]
    sx = sc.render.resolution_x / sc.render.resolution_y
    tan_h = 18 / cam.data.lens * (1 - margin)                  # 36 mm sensor width
    tan_v = tan_h / sx
    # shift the aim to the centre of the projected extent, then find the distance
    def needed(dist, centre):
        pos = centre + d * dist
        worst = 0.0
        for p in pts:
            v = p - pos; z = v.dot(fwd)
            if z <= 0.05:
                return False
            if abs(v.dot(right)) / z > tan_h or abs(v.dot(up)) / z > tan_v:
                return False
        return True
    for _ in range(2):
        lo_d, hi_d = 0.5, 30.0
        for _ in range(30):
            mid = (lo_d + hi_d) / 2
            lo_d, hi_d = (lo_d, mid) if needed(mid, c) else (mid, hi_d)
        pos = c + d * hi_d
        xs = [(p - pos).dot(right) / (p - pos).dot(fwd) for p in pts]
        ys = [(p - pos).dot(up) / (p - pos).dot(fwd) for p in pts]
        cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
        c = c + right * cx * hi_d + (up * cy * hi_d if aim_z is None else V(0, 0, 0))
    cam.location = c + d * hi_d
    cam.rotation_euler = rot.to_euler()
    return cam
