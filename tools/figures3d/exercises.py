# Exercise definitions: one function per slug builds the keyframes of one loop with figure.Pose.
# Conventions: the figure faces -Y, its left side is +X, floor z = 0. UNILATERAL exercises show the left side
# working (nearest to the camera); ALTERNATING ones show left, then right.
import math
from mathutils import Vector, Quaternion, Euler
import figure as F
from figure import V

REGISTRY = {}


class Ex:
    def __init__(self, slug, kind, azimuth, elevation, margin, aim_z, fn, min_z=None):
        self.slug, self.kind, self.azimuth, self.elevation, self.margin, self.aim_z, self.fn = \
            slug, kind, azimuth, elevation, margin, aim_z, fn
        self.min_z = min_z          # frame only what is above this height (upper-body exercises)

    def build(self, fig):
        return self.fn(fig)


def ex(slug, kind="rep", azimuth=60, elevation=8, margin=0.12, aim_z=None, min_z=None):
    """kind: rep (start -> end -> start), alt (start -> end -> start -> mirrored end -> start), hold (one pose)."""
    def deco(fn):
        REGISTRY[slug] = Ex(slug, kind, azimuth, elevation, margin, aim_z, fn, min_z)
        return fn
    return deco


# ---- timing ----
def rep(fig, start, end, to_end=2.0, back=1.0, rest=0.5, pause=0.3):
    """One repetition: hold the start, move to the end in `to_end` s, pause, back in `back` s.
    Lowering movements take 2 s and lifting ones 1 s (plan § 7.4)."""
    fig.key(start, 0, rest)
    fig.key(end, to_end, pause)
    e = fig.keys[-2][0]
    fig.key(start, back)
    return {"start": 1, "end": e}


def alternate(fig, start, end_l, end_r, to_end=1.5, back=1.0, rest=0.4, pause=0.3):
    fig.key(start, 0, rest)
    fig.key(end_l, to_end, pause); e1 = fig.keys[-2][0]
    fig.key(start, back, rest)
    fig.key(end_r, to_end, pause); e2 = fig.keys[-2][0]
    fig.key(start, back)
    return {"start": 1, "end": e1, "end2": e2}


def hold(fig, pose):
    fig.key(pose, 0, 0.5)
    return {"start": 1}


# ---- building blocks ----
PELVIS_STAND = 0.952
CHAIR_UP = 0.04          # the chair seat (0.46 m) is 4 cm higher than the sofa seat (0.42 m)


def chair_edge(y, rot=0.0, back=True):
    """A chair whose seat front edge is at y (facing -Y, or +Y with rot 180), like a sofa placed at y."""
    return F.chair((0, y + 0.21 if rot == 0 else y - 0.21, 0), rot=rot, back=back)


def standing(fig, z=PELVIS_STAND, y=0.0, lean=0.0, spine=0.0, stance=0.12, turn=8.0, feet_y=(0.0, 0.0), **kw):
    p = fig.pose().body(pelvis=(0, y, z), rot=(lean, 0, 0), spine=spine, **kw)
    p.stand("l", stance, feet_y[0], turn); p.stand("r", stance, feet_y[1], turn)
    return p


def hands_hanging(p, out=0.06, fwd=0.0, grip="relaxed", palm_in=True, bend=0.0):
    """Arms hang straight down from the shoulders (world down), palms facing the thighs."""
    for s, x in F.SIDES:
        w = p.shoulder(s) + V(out * x, fwd, -1).normalized() * ((p.f.upper + p.f.fore) * 0.985 - bend)
        p.hand(s, w, fingers=(0, 0, -1), palm=(-x, 0, 0) if palm_in else (0, 1, 0), grip=grip,
               elbow=(0.3 * x, 1, 0))
    return p


def hands_on_hips(p):
    for s, x in F.SIDES:
        w = p.hip(s) + p.dir(0.095 * x, 0.064, 0.13)
        p.hand(s, w, fingers=p.dir(0, -1, -0.45), palm=p.dir(-x, 0, 0), grip="flat", elbow=p.dir(x, 0.6, 0.15))
    return p


def dumbbells(fig, kg, sides=("l", "r")):
    for s in sides:
        F.hold(fig, F.dumbbell(f"db_{s}", kg), s)


def axis_quat(x_axis, y_hint):
    """Rotation that turns a prop's local X axis to `x_axis` (local Y as close to `y_hint` as possible)."""
    from mathutils import Matrix
    x = V(x_axis).normalized(); y = V(y_hint); y = (y - x * y.dot(x)).normalized()
    return Matrix((x, y, x.cross(y))).transposed().to_quaternion()


def goblet_prop(fig, kg):
    return F.dumbbell("db_goblet", kg)


def goblet(p, name="db_goblet", down=0.0, fwd=0.23):
    """One dumbbell held upright in front of the chest, both hands cupping the top bell."""
    c = p.chest(fwd) + p.dir(0, 0, -down)
    p.prop(name, c, axis_quat((0, 0, 1), p.dir(0, -1, 0)))               # stays upright when the torso leans
    for s, x in F.SIDES:
        w = c + p.dir(0.07 * x, 0.02, 0) + V(0, 0, 0.035)                   # hands cup the top bell
        p.hand(s, w, fingers=p.dir(-0.35 * x, 0, 1), palm=p.dir(-x, -0.3, 0), grip="grip", elbow=p.dir(0.3 * x, 0, -1))
    return p


def prone_line(fig, ankle_y, ankle_z, shoulder_z, x_feet=0.1, lift=0.0):
    """A straight body from the ankles (on the toes) to the shoulders. Returns the pose with the body placed."""
    L_leg = fig.thigh + fig.shin + 0.005
    L_up = (fig.rest["upperarm_l"].z - fig.rest["pelvis"].z)
    th = math.asin((shoulder_z - ankle_z) / (L_leg + L_up))
    pel = V(0, ankle_y - L_leg * math.cos(th), ankle_z + L_leg * math.sin(th) + lift)
    p = fig.pose().body(pelvis=pel, rot=(90 - math.degrees(th), 0, 0))
    for s, x in F.SIDES:
        p.foot(s, (x * x_feet, ankle_y, ankle_z), toes=(0, -0.35, -1), sole=(0, 1, -0.3), knee=(0, 0, -1))
        p.toes_bent(s, 55)
    return p


def supine(fig, pelvis_y, pelvis_z, shoulder_z=0.10, spine=0.0):
    """Lying on the back, head towards +Y; the pelvis may be lifted (bridge) while the shoulders stay down."""
    L = fig.rest["upperarm_l"].z - fig.rest["pelvis"].z
    a = math.asin(max(-1, min(1, (pelvis_z - shoulder_z) / L)))
    return fig.pose().body(pelvis=(0, pelvis_y, pelvis_z), rot=(-90 - math.degrees(a), 0, 0), spine=spine)


def arms_on_floor_supine(p, out=0.1):
    for s, x in F.SIDES:
        sh = p.shoulder(s)
        p.hand(s, V(sh.x + out * x, sh.y - 0.46, 0.035), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
               elbow=(x, 0, 0.3))
    return p


# ---- exercises ----
@ex("split-squat", azimuth=62, elevation=6)
def split_squat(fig):
    def p(depth):
        z = PELVIS_STAND - 0.11 - depth
        q = fig.pose().body(pelvis=(0, 0.02 - depth * 0.05, z), rot=(4, 0, 0))
        q.stand("l", 0.11, -0.40, 6)
        q.foot("r", (-0.11, 0.46, 0.12 + 0.02 * depth), toes=(0, -0.55, -1), sole=(0, 1, -0.5), knee=(0, -0.3, -1))
        q.toes_bent("r", 50)
        return hands_on_hips(q).done()
    return {"marks": rep(fig, p(0), p(0.30))}


@ex("goblet-squat", azimuth=42, elevation=8)
def goblet_squat(fig):
    goblet_prop(fig, 8)
    def p(depth):
        q = standing(fig, z=PELVIS_STAND - depth, y=depth * 0.32, lean=depth * 55, stance=0.17, turn=18)
        if depth:
            for s, x in F.SIDES:
                q.stand(s, 0.17, 0, 18)
                a = q.c["targets"][f"foot_{s}"]; q.foot(s, a, toes=(math.sin(math.radians(18)) * x, -math.cos(math.radians(18)), 0),
                                                         sole=(0, 0, -1), knee=(0.5 * x, -1, 0))
        return goblet(q).done()
    return {"marks": rep(fig, p(0), p(0.42))}


@ex("romanian-deadlift", azimuth=78, elevation=6)
def romanian_deadlift(fig):
    dumbbells(fig, 8)
    def p(hinge):
        q = standing(fig, z=PELVIS_STAND - 0.06 * hinge, y=0.20 * hinge, lean=72 * hinge, stance=0.1, turn=4)
        for s in ("l", "r"):
            q.foot(s, q.c["targets"][f"foot_{s}"], toes=(0, -1, 0), sole=(0, 0, -1), knee=q.dir(0, -1, 0.3))
        for s, x in F.SIDES:
            w = q.shoulder(s) + V(0.02 * x, -0.02, -1).normalized() * ((fig.upper + fig.fore) * 0.98)
            q.hand(s, w, fingers=(0, 0, -1), palm=q.dir(0, 1, 0), grip="grip", elbow=q.dir(0.3 * x, 1, 0))
        return q.done()
    return {"marks": rep(fig, p(0), p(1))}


@ex("push-up", azimuth=72, elevation=10)
def push_up(fig):
    F.mat_floor((0, 0.15))
    def p(top):
        q = prone_line(fig, 0.80, 0.115, 0.56 if top else 0.19)
        for s, x in F.SIDES:
            q.hand(s, (0.24 * x, -0.46, 0.03), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.55 * x, 0.65, 0.5))
        return q.done()
    return {"marks": rep(fig, p(True), p(False))}


@ex("plank", kind="hold", azimuth=72, elevation=10)
def plank(fig):
    F.mat_floor((0, 0.15))
    q = prone_line(fig, 0.80, 0.115, 0.31)
    for s, x in F.SIDES:
        q.elbow_fixed(s, (0, 0, -1), (0.05 * x, -1, 0), fingers=(0, -1, 0), palm=(-x, 0, -1), grip="fist")
    return {"marks": hold(fig, q.done())}


@ex("glute-bridge", azimuth=70, elevation=12)
def glute_bridge(fig):
    F.mat_floor((0, 0.05))
    def p(up):
        q = supine(fig, 0.0, 0.33 if up else 0.115)
        for s, x in F.SIDES:
            q.foot(s, (0.13 * x, -0.42, fig.ankle_z), toes=(0.1 * x, -1, 0), sole=(0, 0, -1), knee=(0.1 * x, -0.4, 1))
        return arms_on_floor_supine(q).done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0, pause=0.6)}


@ex("band-external-rotation", azimuth=20, elevation=14, min_z=0.55)
def band_external_rotation(fig):
    def p(out_deg):
        q = standing(fig)
        a = math.radians(out_deg)
        for s, x in F.SIDES:
            d = V(x * math.sin(a), -math.cos(a), 0)
            q.elbow_fixed(s, V(-0.06 * x, -0.16, -1), d, fingers=d, palm=(-x, 0, 0), grip="fist")
        return q.done()
    F.Band(fig, lambda: F.fist(fig, "l"), lambda: F.fist(fig, "r"))
    return {"marks": rep(fig, p(5), p(50), to_end=1.2, back=1.8)}


# ---- standing: legs ----
def arms_forward(p, z_drop=0.0, grip="flat"):
    """Arms straight forward at shoulder height (balance in squats)."""
    for s, x in F.SIDES:
        w = p.arm_to(s, (0.05 * x, -1, -z_drop), bend=0.01)
        p.hand(s, w, fingers=(0.05 * x, -1, 0), palm=(0, 0, -1), grip=grip, elbow=(x, 0, -0.5))
    return p


def squat_feet(q, stance=0.17, turn=18, knees_out=0.45):
    for s, x in F.SIDES:
        t = math.radians(turn)
        q.foot(s, (stance * x, 0, q.f.ankle_z), toes=(math.sin(t) * x, -math.cos(t), 0), sole=(0, 0, -1),
               knee=(knees_out * x, -1, 0))
    return q


@ex("bodyweight-squat", azimuth=55, elevation=8)
def bodyweight_squat(fig):
    def p(depth):
        q = fig.pose().body(pelvis=(0, depth * 0.36, PELVIS_STAND - depth), rot=(depth * 70, 0, 0))
        squat_feet(q)
        return arms_forward(q).done()
    return {"marks": rep(fig, p(0), p(0.45))}


def hanging_dbs(q, out=0.07):
    for s, x in F.SIDES:
        w = q.shoulder(s) + V(out * x, 0, -1).normalized() * ((q.f.upper + q.f.fore) * 0.982)
        q.hand(s, w, fingers=(0, 0, -1), palm=(-x, 0, 0), grip="grip", elbow=(0.3 * x, 1, 0))
    return q


@ex("reverse-lunge", kind="alt", azimuth=62, elevation=6)
def reverse_lunge(fig):
    dumbbells(fig, 8)
    start = hanging_dbs(standing(fig, stance=0.11, turn=6)).done()
    q = fig.pose().body(pelvis=(0, 0.30, 0.56), rot=(6, 0, 0))
    q.stand("r", 0.11, -0.02, 6)                                        # front foot stays
    q.foot("l", (0.11, 0.70, 0.12), toes=(0, -0.55, -1), sole=(0, 1, -0.5), knee=(0, -0.3, -1))
    q.toes_bent("l", 50)
    end_l = hanging_dbs(q).done()
    return {"marks": alternate(fig, start, end_l, F.mirror(end_l), to_end=2.0, back=1.0)}


@ex("bulgarian-split-squat", azimuth=66, elevation=8)
def bulgarian_split_squat(fig):
    chair_edge(0.60)
    goblet_prop(fig, 8)
    def p(depth):
        q = fig.pose().body(pelvis=(0, 0.04 + depth * 0.04, 0.88 - depth), rot=(8 + depth * 25, 0, 0))
        q.stand("l", 0.11, -0.42, 6)
        q.foot("r", (-0.11, 0.70, 0.49 + CHAIR_UP), toes=(0, 1, -0.35), sole=(0, 0.35, 1), knee=(0, -0.4, -1))
        return goblet(q).done()
    return {"marks": rep(fig, p(0), p(0.34)), "extra": []}


@ex("single-leg-box-squat", azimuth=70, elevation=8)
def single_leg_box_squat(fig):
    chair_edge(0.36)
    def p(depth):
        q = fig.pose().body(pelvis=(0, 0.02 + 0.30 * depth, PELVIS_STAND - (0.43 - CHAIR_UP) * depth), rot=(38 * depth, 0, 0))
        q.foot("l", (0.10, -0.02, fig.ankle_z), toes=(0.1, -1, 0), sole=(0, 0, -1), knee=(0.15, -1, 0))
        free = q.hip("r") + V(-0.02, -0.55 - 0.35 * depth, -0.8 + 0.6 * depth).normalized() * (fig.thigh + fig.shin) * 0.97
        q.foot("r", free, toes=(0, -0.6, 0.8), sole=(0, 0.8, 0.6), knee=(0, -0.2, 1))
        return arms_forward(q).done()
    return {"marks": rep(fig, p(0), p(1))}


@ex("sit-to-stand", azimuth=70, elevation=8)
def sit_to_stand(fig):
    """1-min sit-to-stand (Strassmann 2013): hands on the hips, feet hip-width, full knee extension at the top."""
    F.chair((0, 0.10, 0))
    def p(up):
        if up:
            q = fig.pose().body(pelvis=(0, -0.17, PELVIS_STAND - 0.008), rot=(2, 0, 0))
        else:
            q = fig.pose().body(pelvis=(0, 0.11, 0.565), rot=(18, 0, 0))
        for s, x in F.SIDES:
            q.foot(s, (0.12 * x, -0.21, fig.ankle_z), toes=(0.1 * x, -1, 0), sole=(0, 0, -1),
                   knee=(0.12 * x, -1, 0.3 if not up else 0))
        return hands_on_hips(q).done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=1.0)}


@ex("step-up", kind="alt", azimuth=66, elevation=8)
def step_up(fig):
    h = 0.18
    F.step((0, -0.42, 0), h=h)                  # front edge at y -0.26
    dumbbells(fig, 8)
    def on_step(top):
        if top:
            q = fig.pose().body(pelvis=(0, -0.38, PELVIS_STAND + h - 0.01), rot=(2, 0, 0))
            q.foot("l", (0.11, -0.42, h + fig.ankle_z), toes=(0.1, -1, 0), sole=(0, 0, -1))
            q.foot("r", (-0.11, -0.40, h + fig.ankle_z + 0.02), toes=(-0.1, -1, 0), sole=(0, 0, -1))
        else:
            q = fig.pose().body(pelvis=(0, -0.10, 0.84), rot=(10, 0, 0))
            q.foot("l", (0.11, -0.44, h + fig.ankle_z), toes=(0.1, -1, 0), sole=(0, 0, -1), knee=(0.1, -1, 0.2))
            q.stand("r", 0.11, 0.08, 6)
        return hanging_dbs(q).done()
    def lift():                                 # the leading foot above the edge, on its way up or down
        q = fig.pose().body(pelvis=(0, 0.0, 0.90), rot=(6, 0, 0))
        q.foot("l", (0.11, -0.10, h + fig.ankle_z + 0.09), toes=(0.1, -1, 0), sole=(0, 0, -1), knee=(0.1, -1, 0.4))
        q.stand("r", 0.11, 0.08, 6)
        return hanging_dbs(q).done()
    def trail():                                # the trailing foot above the edge, behind it
        q = fig.pose().body(pelvis=(0, -0.28, PELVIS_STAND + h - 0.07), rot=(8, 0, 0))
        q.foot("l", (0.11, -0.42, h + fig.ankle_z), toes=(0.1, -1, 0), sole=(0, 0, -1), knee=(0.1, -1, 0.2))
        q.foot("r", (-0.11, -0.10, h + fig.ankle_z + 0.10), toes=(-0.1, -1, 0), sole=(0, 0, -1), knee=(-0.1, -1, 0.1))
        return hanging_dbs(q).done()
    floor = hanging_dbs(standing(fig, y=0.05, stance=0.11, turn=6, feet_y=(0.08, 0.08))).done()
    up, placed, mid, top = lift(), on_step(False), trail(), on_step(True)
    def side(m, hold):
        fig.key(m(up), 0.4)
        fig.key(m(placed), 0.4, 0.1)
        fig.key(m(mid), 0.5)
        fig.key(m(top), 0.5, 0.3); e = fig.keys[-2][0]
        fig.key(m(mid), 0.6)
        fig.key(m(placed), 0.6, 0.1)
        fig.key(m(up), 0.4)
        fig.key(floor, 0.4, hold)
        return e
    fig.key(floor, 0, 0.3)
    e1 = side(lambda c: c, 0.3)
    e2 = side(F.mirror, 0)
    return {"marks": {"start": 1, "end": e1, "end2": e2}}


@ex("single-leg-rdl", azimuth=80, elevation=8)
def single_leg_rdl(fig):
    F.hold(fig, F.dumbbell("db_r", 8), "r")
    def p(hinge):
        q = fig.pose().body(pelvis=(0, 0.16 * hinge, PELVIS_STAND - 0.05 * hinge), rot=(80 * hinge, 0, 0))
        q.foot("l", (0.10, 0, fig.ankle_z), toes=(0.05, -1, 0), sole=(0, 0, -1), knee=q.dir(0.1, -1, 0.25))
        if hinge:
            a = q.hip("r") + q.dir(-0.02, 0.0, -1).normalized() * (fig.thigh + fig.shin) * 0.99
            q.foot("r", a, toes=(0, 0, -1), sole=(0, 1, 0), knee=(0, 0, -1))
        else:
            q.foot("r", (-0.10, 0.16, 0.10), toes=(0, -0.3, -1), sole=(0, 1, -0.3), knee=(0, -1, 0))
            q.toes_bent("r", 40)
        for s, x in F.SIDES:
            w = q.shoulder(s) + V(0.04 * x, -0.02, -1).normalized() * ((fig.upper + fig.fore) * 0.982)
            q.hand(s, w, fingers=(0, 0, -1), palm=(-x, 0, 0), grip="grip" if s == "r" else "relaxed",
                   elbow=q.dir(0.3 * x, 1, 0))
        return q.done()
    return {"marks": rep(fig, p(0), p(1))}


# ---- floor and sofa ----
L_TORSO = 0.465          # pelvis to shoulder joints


def supine_from(fig, sh_y, sh_z, pelvis_z, spine=0.0, neck=0.0):
    """On the back with the shoulders at (sh_y, sh_z) (on the floor or a sofa edge), head towards +Y."""
    a = math.asin(max(-1.0, min(1.0, (pelvis_z - sh_z) / L_TORSO)))
    return fig.pose().body(pelvis=(0, sh_y - L_TORSO * math.cos(a), pelvis_z), rot=(-90 - math.degrees(a), 0, 0),
                           spine=spine, neck=neck)


def prone_from(fig, sh_y, sh_z, ankle_z, x_feet=0.1):
    """A straight body (on the toes) with the shoulders at (sh_y, sh_z): returns the pose and the ankle y."""
    L = fig.thigh + fig.shin + 0.005 + L_TORSO
    th = math.asin((sh_z - ankle_z) / L)
    ankle_y = sh_y + L * math.cos(th)
    return prone_line(fig, ankle_y, ankle_z, sh_z, x_feet), ankle_y


def feet_flat_supine(q, y, stance=0.14):
    for s, x in F.SIDES:
        q.foot(s, (stance * x, y, q.f.ankle_z), toes=(0.08 * x, -1, 0), sole=(0, 0, -1), knee=(0.1 * x, -0.3, 1))
    return q


@ex("hip-thrust-sofa", azimuth=72, elevation=10)
def hip_thrust_sofa(fig):
    F.sofa((0, 0.32, 0))
    F.dumbbell("db_hip", 10)
    def p(up):
        # chin to the chest (cue): the eyes look along the body to the knees
        q = supine_from(fig, 0.40, 0.50, 0.48 if up else 0.20, neck=45 if up else 30)
        feet_flat_supine(q, -0.53)
        db = q.pelvis() + q.dir(0, -0.15, -0.04)
        q.prop("db_hip", db, axis_quat((1, 0, 0), (0, 0, 1)))
        for s, x in F.SIDES:                                   # hands on top of the dumbbell, from the head side
            q.hand(s, db + q.dir(0.1 * x, -0.03, 0.09), fingers=q.dir(0, -0.6, -1), palm=q.dir(0, 1, 0),
                   grip="grip", elbow=q.dir(x, -0.2, 0.6))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0, pause=0.6)}


@ex("single-leg-hip-thrust", azimuth=72, elevation=10)
def single_leg_hip_thrust(fig):
    F.sofa((0, 0.32, 0))
    def p(up):
        q = supine_from(fig, 0.40, 0.50, 0.48 if up else 0.20, neck=18 if up else 6)
        q.foot("l", (0.12, -0.53, fig.ankle_z), toes=(0.08, -1, 0), sole=(0, 0, -1), knee=(0.1, -0.3, 1))
        free = q.hip("r") + V(0, -1, 0.42 if up else 0.62).normalized() * (fig.thigh + fig.shin) * 0.99
        q.foot("r", free, toes=q.dir(0, -1, -0.3), sole=q.dir(0, 0.3, -1), knee=(0, 0, 1))   # free leg held straight
        for s, x in F.SIDES:
            q.hand(s, (0.50 * x, 0.52, 0.45), fingers=(x, 0.2, 0), palm=(0, 0, -1), grip="flat", elbow=(0, 0, 1))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0, pause=0.6)}


@ex("floor-press", azimuth=70, elevation=16)
def floor_press(fig):
    F.mat_floor((0, 0.05))
    dumbbells(fig, 8)
    def p(top):
        q = supine(fig, 0.0, 0.115)
        feet_flat_supine(q, -0.42, 0.15)
        for s, x in F.SIDES:
            if top:
                w = q.shoulder(s) + V(0.02 * x, -0.04, 1).normalized() * ((fig.upper + fig.fore) * 0.985)
                q.hand(s, w, fingers=(0, 0, 1), palm=(0, -1, 0), grip="grip", elbow=(x, 0, 0))
            else:
                q.elbow_fixed(s, (0.6 * x, -0.75, -0.1), (0, 0, 1), fingers=(0, 0, 1), palm=(0, -1, 0), grip="grip")
        return q.done()
    return {"marks": rep(fig, p(True), p(False))}


@ex("incline-push-up", azimuth=74, elevation=10)
def incline_push_up(fig):
    chair_edge(-0.60, rot=180, back=False)
    hy = -0.64                      # hands on the front edge: the chest stops at the edge, the head stays clear
    top, ay = prone_from(fig, hy, 0.97 + CHAIR_UP, 0.115)
    def p(sh_z):
        L = fig.thigh + fig.shin + 0.005 + L_TORSO
        q = prone_line(fig, ay, 0.115, sh_z)
        for s, x in F.SIDES:
            q.hand(s, (0.19 * x, hy, 0.45 + CHAIR_UP + 0.01), fingers=(0.1 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.55 * x, 0.65, 0.5))
        return q.done()
    return {"marks": rep(fig, p(0.97 + CHAIR_UP), p(0.70 + CHAIR_UP))}


@ex("feet-elevated-push-up", azimuth=72, elevation=10)
def feet_elevated_push_up(fig):
    h = 0.18
    F.mat_floor((0, -0.25), size=(0.62, 0.9))
    az = h + 0.115
    q0, ay = prone_from(fig, -0.46, 0.56, az)
    F.step((0, ay + 0.02, 0), h=h)
    def p(sh_z):
        q = prone_line(fig, ay, az, sh_z)
        for s, x in F.SIDES:
            q.hand(s, (0.24 * x, -0.46, 0.03), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.55 * x, 0.65, 0.5))
        return q.done()
    return {"marks": rep(fig, p(0.56), p(0.21))}


def pike(fig, sh, beta, hands, ankles, toes_on=True):
    """Hips high, the torso pointing forward-down at `beta` degrees below the horizon."""
    b = math.radians(beta)
    pel = V(0, sh[0] + L_TORSO * math.cos(b), sh[1] + L_TORSO * math.sin(b))
    q = fig.pose().body(pelvis=pel, rot=(90 + beta, 0, 0), neck=-10)
    for s, x in F.SIDES:
        q.hand(s, (0.22 * x, hands[0], hands[1]), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
               elbow=(0.6 * x, 0.6, 0.4))
        q.foot(s, (0.1 * x, ankles[0], ankles[1]), toes=(0, -0.4, -1), sole=(0, 1, -0.4), knee=(0, -1, 0.2))
        q.toes_bent(s, 45)
    return q.done()


@ex("pike-push-up", azimuth=74, elevation=8)
def pike_push_up(fig):
    F.mat_floor((0, -0.1))
    hands, ankles = (-0.64, 0.03), (0.46, 0.11)
    return {"marks": rep(fig, pike(fig, (-0.30, 0.49), 50, hands, ankles), pike(fig, (-0.52, 0.28), 45, hands, ankles))}


@ex("pike-push-up-elevated", azimuth=74, elevation=8)
def pike_push_up_elevated(fig):
    F.mat_floor((0, -0.3), size=(0.62, 0.9))
    chair_edge(0.55)
    hands, ankles = (-0.40, 0.03), (0.66, 0.53 + CHAIR_UP)
    return {"marks": rep(fig, pike(fig, (-0.176, 0.51), 65, hands, ankles), pike(fig, (-0.30, 0.27), 72, hands, ankles))}


# ---- upper body: dumbbells ----
def seated_chair(fig, y=0.10, lean=0.0):
    q = fig.pose().body(pelvis=(0, y + 0.02, 0.565), rot=(lean, 0, 0))
    for s, x in F.SIDES:
        q.foot(s, (0.15 * x, -0.40, fig.ankle_z), toes=(0.1 * x, -1, 0), sole=(0, 0, -1), knee=(0.15 * x, -1, 0.3))
    return q


def press_bottom(q, s, x, grip="grip"):
    q.elbow_fixed(s, (0.92 * x, -0.15, -0.30), (0.04 * x, 0, 1), fingers=(0, 0, 1), palm=(0, -1, 0), grip=grip)


def press_top(q, s, x, grip="grip"):
    w = q.shoulder(s) + V(0.16 * x, -0.03, 1).normalized() * ((q.f.upper + q.f.fore) * 0.985)
    q.hand(s, w, fingers=(0, 0, 1), palm=(0, -1, 0), grip=grip, elbow=(x, 0, 0))


@ex("seated-shoulder-press", azimuth=32, elevation=6)
def seated_shoulder_press(fig):
    F.chair((0, 0.10, 0))
    dumbbells(fig, 6.5)
    def p(top):
        q = seated_chair(fig)
        for s, x in F.SIDES:
            (press_top if top else press_bottom)(q, s, x)
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("single-arm-shoulder-press", azimuth=28, elevation=6)
def single_arm_shoulder_press(fig):
    F.hold(fig, F.dumbbell("db_l", 6.5), "l")
    def p(top):
        q = standing(fig, stance=0.12)
        (press_top if top else press_bottom)(q, "l", 1)
        w = q.hip("r") + q.dir(-0.095, 0.064, 0.13)
        q.hand("r", w, fingers=q.dir(0, -1, -0.45), palm=q.dir(1, 0, 0), grip="flat", elbow=q.dir(-1, 0.6, 0.15))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


def row_arm(q, s, x, up):
    if up:
        q.elbow_fixed(s, (0.18 * x, 0.42, 0.88), (0.02 * x, -0.1, -1), fingers=(0, 0, -1), palm=(-x, 0, 0), grip="grip")
    else:
        w = q.shoulder(s) + V(0.03 * x, -0.03, -1).normalized() * ((q.f.upper + q.f.fore) * 0.982)
        q.hand(s, w, fingers=(0, 0, -1), palm=(-x, 0, 0), grip="grip", elbow=(0.3 * x, 1, 0))


@ex("one-arm-row", azimuth=78, elevation=10)
def one_arm_row(fig):
    F.chair((0, -0.66, 0), rot=180, back=False)
    F.hold(fig, F.dumbbell("db_l", 8), "l")
    def p(up):
        q = fig.pose().body(pelvis=(0, 0.06, 0.86), rot=(72, 0, 0))
        q.stand("l", 0.16, 0.30, 10); q.stand("r", 0.16, -0.10, 4)
        q.hand("r", (-0.14, -0.62, 0.49), fingers=(-0.1, -1, 0), palm=(0, 0, -1), grip="flat", elbow=(-0.3, 1, 0))
        row_arm(q, "l", 1, up)
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("bent-over-row", azimuth=80, elevation=8)
def bent_over_row(fig):
    dumbbells(fig, 8)
    def p(up):
        q = fig.pose().body(pelvis=(0, 0.20, 0.89), rot=(60, 0, 0))     # hip hinge, shins near vertical
        for s, x in F.SIDES:
            q.foot(s, (0.12 * x, 0, fig.ankle_z), toes=(0.06 * x, -1, 0), sole=(0, 0, -1), knee=q.dir(0.1 * x, -1, 0.3))
            row_arm(q, s, x, up)
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("reverse-fly", azimuth=30, elevation=24)
def reverse_fly(fig):
    dumbbells(fig, 3.5)
    def p(up):
        q = fig.pose().body(pelvis=(0, 0.15, 0.87), rot=(70, 0, 0))
        for s, x in F.SIDES:
            q.foot(s, (0.12 * x, 0, fig.ankle_z), toes=(0.1 * x, -1, 0), sole=(0, 0, -1), knee=(0.1 * x, -1, 0.2))
            if up:
                d = V(x, 0.05, -0.12).normalized()
                q.hand(s, q.shoulder(s) + d * ((fig.upper + fig.fore) * 0.97), fingers=d, palm=(0, 0, -1), grip="grip",
                       elbow=(0, 1, 0.3))
            else:
                w = q.shoulder(s) + V(0.06 * x, -0.04, -1).normalized() * ((fig.upper + fig.fore) * 0.96)
                q.hand(s, w, fingers=(0, 0, -1), palm=(-x, 0, 0), grip="grip", elbow=(0.6 * x, 1, 0))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


# ---- upper body: band ----
def band_hands(fig):
    return F.Band(fig, lambda: F.fist(fig, "l"), lambda: F.fist(fig, "r"))


@ex("band-chest-press", azimuth=48, elevation=10, min_z=0.55)
def band_chest_press(fig):
    back = lambda s, x: (lambda: fig.world(f"upperarm_{s}") + V(0.05 * x, 0.13, -0.07))
    F.Band(fig, lambda: F.fist(fig, "l"), back("l", 1), lambda: fig.world("spine_03") + V(0, 0.15, 0.06),
           back("r", -1), lambda: F.fist(fig, "r"))
    def p(out):
        q = standing(fig, stance=0.13, feet_y=(-0.05, 0.08))
        for s, x in F.SIDES:
            if out:
                d = V(-0.12 * x, -1, -0.08)
                q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, 0, -1), grip="fist", elbow=(x, 0, -0.3))
            else:
                q.elbow_fixed(s, (0.55 * x, 0.6, -0.55), (-0.05 * x, -1, 0.05), fingers=(0, -1, 0), palm=(0, 0, -1),
                              grip="fist")
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("band-overhead-pulldown", azimuth=16, elevation=8, min_z=0.75)
def band_overhead_pulldown(fig):
    band_hands(fig)
    def p(down):
        q = standing(fig)
        for s, x in F.SIDES:
            if down:                    # band pulled apart in front of the upper chest, below the chin
                w = q.shoulder(s) + V(0.24 * x, -0.26, -0.10)
                q.hand(s, w, fingers=(0.1 * x, 0, 1), palm=(0, -1, 0), grip="fist", elbow=(x, 0.4, -1))
            else:                       # slightly in front of the head: the band passes in front of the face
                d = V(0.3 * x, -0.2, 1)
                q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, -1, 0), grip="fist", elbow=(x, 0, 0))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("single-arm-band-pulldown", azimuth=18, elevation=8, min_z=0.75)
def single_arm_band_pulldown(fig):
    band_hands(fig)
    def p(down):
        q = standing(fig)
        d = V(-0.12, -0.05, 1)
        q.hand("r", q.arm_to("r", d), fingers=d, palm=(0, -1, 0), grip="fist", elbow=(-1, 0, 0))
        if down:
            q.elbow_fixed("l", (0.55, 0.12, -0.83), (0.28, -0.08, 1), fingers=(0, 0, 1), palm=(-1, 0, 0), grip="fist")
        else:
            d = V(0.12, -0.05, 1)
            q.hand("l", q.arm_to("l", d), fingers=d, palm=(0, -1, 0), grip="fist", elbow=(1, 0, 0))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("band-pull-apart", azimuth=18, elevation=10, min_z=0.7)
def band_pull_apart(fig):
    band_hands(fig)
    def p(out):
        q = standing(fig)
        for s, x in F.SIDES:
            d = V(x, -0.3, -0.02) if out else V(0.02 * x, -1, -0.04)
            q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, 0, -1), grip="fist", elbow=(0, 0, 1) if out else (x, 0, -0.3))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


def seated_floor(fig, lean=-6.0):
    q = fig.pose().body(pelvis=(0, 0.0, 0.115), rot=(lean, 0, 0))
    for s, x in F.SIDES:
        q.foot(s, (0.11 * x, -0.86, 0.085), toes=(0.05 * x, -0.35, 1), sole=(0, -1, 0.3), knee=(0, 0, 1))
    return q


def band_around_feet(fig):
    sole = lambda s: (lambda: fig.world(f"ball_{s}") + V(0, -0.035, 0.02))
    return F.Band(fig, lambda: F.fist(fig, "l"), sole("l"), sole("r"), lambda: F.fist(fig, "r"))


@ex("band-row-seated", azimuth=76, elevation=10)
def band_row_seated(fig):
    F.mat_floor((0, -0.3))
    band_around_feet(fig)
    def p(back):
        q = seated_floor(fig)
        for s, x in F.SIDES:
            if back:
                q.elbow_fixed(s, (0.22 * x, 0.85, -0.45), (0, -1, 0.06), fingers=(0, -1, 0), palm=(-x, 0, 0), grip="fist")
            else:
                d = V(0.02 * x, -0.95, -0.32)
                q.hand(s, q.arm_to(s, d), fingers=d, palm=(-x, 0, 0), grip="fist", elbow=(x, 0, -0.3))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


@ex("face-pull-seated", azimuth=42, elevation=14)
def face_pull_seated(fig):
    F.mat_floor((0, -0.3))
    band_around_feet(fig)
    def p(back):
        q = seated_floor(fig, lean=-4)
        for s, x in F.SIDES:
            if back:
                q.elbow_fixed(s, (0.9 * x, 0.32, 0.08), (-0.08 * x, -0.25, 1), fingers=(0, 0, 1), palm=(0, -1, 0),
                              grip="fist")
            else:
                d = V(0.03 * x, -1, -0.22)
                q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, 0, -1), grip="fist", elbow=(x, 0, -0.2))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0)}


# ---- core ----
@ex("bird-dog", kind="alt", azimuth=76, elevation=14)
def bird_dog(fig):
    F.mat_floor((0, 0.0))
    def base():
        sh_z, pel_z = 0.56, 0.50
        q = fig.pose().body(pelvis=(0, 0.20, pel_z), rot=(90 - math.degrees(math.asin((sh_z - pel_z) / L_TORSO)), 0, 0))
        return q
    def four(q):
        for s, x in F.SIDES:
            sh = q.shoulder(s)
            q.hand(s, (sh.x + 0.01 * x, sh.y, 0.03), fingers=(0.1 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.2 * x, 1, 0))
            q.knee_fixed(s, (0.01 * x, 0.02, -1), (0, 1, -0.1), toes=(0, 1, -0.25), sole=(0, 0.25, 1))
        return q
    start = four(base()).done()
    q = four(base())
    d = V(0.05, -1, 0.08)                                       # left arm forward, thumb up
    q.hand("l", q.arm_to("l", d), fingers=d, palm=(-1, 0, 0), grip="flat", elbow=(0, 0, 1))
    a = q.hip("r") + V(-0.02, 1, 0.06).normalized() * (fig.thigh + fig.shin) * 0.99   # right leg back
    q.foot("r", a, toes=(0, 0.15, -1), sole=(0, 1, 0.15), knee=(0, 0, -1))
    end_l = q.done()
    return {"marks": alternate(fig, start, end_l, F.mirror(end_l), to_end=1.5, back=1.5, pause=0.6)}


@ex("dead-bug", kind="alt", azimuth=72, elevation=22)
def dead_bug(fig):
    F.mat_floor((0, 0.05))
    def base():
        q = supine(fig, 0.0, 0.115)
        for s, x in F.SIDES:
            w = q.shoulder(s) + V(0.02 * x, -0.03, 1).normalized() * ((fig.upper + fig.fore) * 0.98)
            q.hand(s, w, fingers=(0, 0, 1), palm=(-x, 0, 0), grip="relaxed", elbow=(x, 0, 0))
            q.knee_fixed(s, (0.03 * x, 0, 1), (0, -1, 0), toes=(0, -0.6, 1), sole=(0, -1, -0.5))
        return q
    start = base().done()
    q = base()
    d = V(0.06, 0.95, 0.22)                                     # left arm overhead
    q.hand("l", q.arm_to("l", d), fingers=d, palm=(-1, 0, 0), grip="relaxed", elbow=(1, 0, 0))
    a = q.hip("r") + V(-0.03, -1, 0.14).normalized() * (fig.thigh + fig.shin) * 0.99   # right leg long
    q.foot("r", a, toes=(0, -0.6, 1), sole=(0, -1, -0.5), knee=(0, 0, 1))
    end_l = q.done()
    return {"marks": alternate(fig, start, end_l, F.mirror(end_l), to_end=2.0, back=1.5, pause=0.4)}


def tabletop_legs(q, thigh=(0, 0, 1), shin=(0, -1, 0), toes=(0, -0.6, 1), sole=(0, -1, -0.5)):
    for s, x in F.SIDES:
        q.knee_fixed(s, (0.03 * x + thigh[0], thigh[1], thigh[2]), shin, toes=toes, sole=sole)
    return q


@ex("reverse-crunch", azimuth=72, elevation=18)
def reverse_crunch(fig):
    F.mat_floor((0, 0.05))
    start = tabletop_legs(arms_on_floor_supine(supine(fig, 0.0, 0.115), out=0.0)).done()
    # knees to the chest: the pelvis rolls off the mat, the shoulders stay down
    q = arms_on_floor_supine(supine(fig, 0.02, 0.19, spine=18), out=0.0)
    end = tabletop_legs(q, thigh=(0, 0.72, 0.69), shin=(0, -0.55, 0.83), toes=(0, -0.3, 1), sole=(0, -1, 0.1)).done()
    return {"marks": rep(fig, start, end, to_end=1.0, back=2.0)}


def hollow(fig, sh_z, pelvis_z, legs):
    """Hollow body: shoulders and straight legs off the floor, arms long past the head, lower back down."""
    q = supine(fig, 0.0, pelvis_z, shoulder_z=sh_z, spine=12)
    for s, x in F.SIDES:
        d = V(0.08 * x, 0.95, 0.3)
        q.hand(s, q.arm_to(s, d), fingers=d, palm=(-x, 0, 0), grip="relaxed", elbow=(x, 0, 0))
        f = q.hip(s) + V(0.02 * x, -1, legs).normalized() * (fig.thigh + fig.shin) * 0.99
        q.foot(s, f, toes=(0, -0.5, 1), sole=(0, -1, -0.4), knee=(0, 0, 1))
    return q


@ex("hollow-hold", kind="hold", azimuth=72, elevation=18)
def hollow_hold(fig):
    F.mat_floor((0, 0.05))
    return {"marks": hold(fig, hollow(fig, 0.14, 0.115, 0.2).done())}


@ex("hollow-rock", azimuth=72, elevation=18)
def hollow_rock(fig):
    F.mat_floor((0, 0.05))
    # rocking: the whole shell tips towards the feet (shoulders up, legs down) and back
    up = hollow(fig, 0.2, 0.12, 0.12).done()
    down = hollow(fig, 0.115, 0.13, 0.32).done()
    return {"marks": rep(fig, down, up, to_end=0.5, back=0.5, rest=0.2, pause=0.1)}


def side_body(fig, sh_z, ankle_z=0.11, ankle_y=0.80):
    """On the left side, head towards -Y, the front facing -X; a straight line from the feet to the shoulders.
    Heights are of the body's midline: the bottom shoulder and foot are about 0.19 and 0.05 lower."""
    L_leg = fig.thigh + fig.shin + 0.005
    th = math.asin((sh_z - ankle_z) / (L_leg + L_TORSO))
    pel = V(0, ankle_y - L_leg * math.cos(th), ankle_z + L_leg * math.sin(th))
    up = V(0, -math.cos(th), math.sin(th))
    return fig.pose().body(pelvis=pel, rot=F.body_axes(up, (-1, 0, 0)))


def forearm_support(q):
    """Left elbow under the left shoulder, forearm on the floor pointing to the body's front (-X), across the
    picture (pointing towards the head it pointed at the camera and looked like a straight arm)."""
    q.elbow_fixed("l", (0, 0.04, -1), (-1, -0.12, 0), fingers=(-1, -0.12, 0), palm=(0, 0, -1), grip="fist")
    return q


def top_hand_on_hip(q):
    q.hand("r", q.hip("r") + q.dir(-0.03, 0.05, 0.14), fingers=q.dir(0, -1, -0.5), palm=q.dir(1, 0, 0), grip="flat",
           elbow=q.dir(-1, 0.4, 0.3))
    return q


@ex("side-plank", kind="hold", azimuth=-30, elevation=30)
def side_plank(fig):
    F.mat_floor((0, 0.25))
    q = side_body(fig, 0.50)
    forearm_support(q)
    for s, dz in (("l", 0.0), ("r", 0.1)):
        q.foot(s, (0.0 if s == "l" else 0.0, 0.80, 0.06 + dz), toes=q.dir(0, -1, 0), sole=q.dir(0, 0, -1),
               knee=q.dir(0, -1, 0))
    top_hand_on_hip(q)
    return {"marks": hold(fig, q.done())}


def copenhagen_setup(fig, knee_on_sofa):
    chair_edge(0.42 if knee_on_sofa else 0.78)
    F.mat_floor((0, -0.35), size=(0.62, 1.0))


def copenhagen(fig, knee_on_sofa, hips_up=True):
    """Side plank on the left forearm; the top (right) knee or foot on the chair seat; the bottom leg hangs."""
    sofa_y = 0.42 if knee_on_sofa else 0.78
    pel = V(0, 0.0, (0.50 if hips_up else 0.26) + CHAIR_UP / 2)
    sh = V(0, -L_TORSO, 0.50 + CHAIR_UP / 2)
    q = fig.pose().body(pelvis=pel, rot=F.body_axes(sh - pel, (-1, 0, 0)))
    forearm_support(q)
    top_hand_on_hip(q)
    if knee_on_sofa:
        knee = V(0, sofa_y + 0.06, 0.47 + CHAIR_UP)
        hip = q.hip("r")
        q.foot("r", knee + V(0, 0.42, -0.02), toes=(0, 1, -0.2), sole=(0, 0.2, 1), knee=(0, 0.2, -1))
    else:
        q.foot("r", (0, sofa_y + 0.07, 0.42 + 0.06 + CHAIR_UP), toes=q.dir(0, -1, 0), sole=(0, 0, -1), knee=q.dir(0, -1, 0))
    hip_l = q.hip("l")
    hang = hip_l + V(0, 0.38, -0.30) if hips_up else hip_l + V(0, 0.55, -0.12)
    q.foot("l", (0, hang.y + 0.25, max(0.07, hang.z - 0.25)), toes=q.dir(0, -1, 0), sole=q.dir(0, 0, -1),
           knee=q.dir(0, -1, 0))
    return q.done()


@ex("copenhagen-plank-short", kind="hold", azimuth=-30, elevation=30)
def copenhagen_plank_short(fig):
    copenhagen_setup(fig, True)
    return {"marks": hold(fig, copenhagen(fig, True))}


@ex("copenhagen-plank", kind="hold", azimuth=-30, elevation=30)
def copenhagen_plank(fig):
    copenhagen_setup(fig, False)
    return {"marks": hold(fig, copenhagen(fig, False))}


@ex("copenhagen-adduction", azimuth=-30, elevation=30)
def copenhagen_adduction(fig):
    copenhagen_setup(fig, False)
    up, down = copenhagen(fig, False, True), copenhagen(fig, False, False)
    return {"marks": rep(fig, up, down, to_end=2.0, back=1.0)}


# ---- injury prevention: sliding leg curl (replaces the Nordic curl, D18) ----
def slide_setup(fig, legs=("l", "r")):
    """Back on the mat, heels on a towel on the bare floor; the towel follows the heels."""
    F.mat_floor((0, 0.50), size=(0.62, 1.1))
    t = F.towel((0.42 if len(legs) == 2 else 0.30, 0.26))
    F.Follow(t, lambda: sum((fig.world(f"foot_{s}") for s in legs), V(0, 0, 0)) / len(legs), offset=(0, 0.02))


def slide(fig, extend, hips_up, legs=("l", "r")):
    """Supine, heels on the towel: `extend` 0 = knees bent, feet near the seat; 1 = legs almost straight."""
    pz = (0.30 - 0.12 * extend) if hips_up else 0.115
    q = supine(fig, 0.0, pz)
    L = (fig.thigh + fig.shin) * 0.95
    az = fig.ankle_z + 0.012
    for s, x in F.SIDES:
        hip = q.hip(s)
        if s in legs:
            near = hip.y - 0.40                                  # feet under the knees, like a glute bridge
            far = hip.y - math.sqrt(max(L * L - (hip.z - az) ** 2, 0.01))
            y = near + (far - near) * extend
            t = (0.08 * x, -0.45 + 0.25 * extend, 0.9 - 0.15 * extend)
            q.foot(s, (0.13 * x, y, az), toes=t, sole=(0, -t[2], t[1]), knee=(0.1 * x, -0.4 + 0.4 * extend, 1))
        else:                                                    # free leg straight up and a little forward
            q.foot(s, hip + V(0.02 * x, -0.35, 0.94).normalized() * (fig.thigh + fig.shin) * 0.96,
                   toes=(0, -0.95, -0.3), sole=(0, -0.3, 0.95), knee=(0, -1, 0.3))
    return arms_on_floor_supine(q).done()


@ex("sliding-leg-curl-eccentric", azimuth=70, elevation=12)
def sliding_leg_curl_eccentric(fig):
    slide_setup(fig)
    start, end = slide(fig, 0, True), slide(fig, 1, True)
    fig.key(start, 0, 0.5)
    fig.key(end, 3.0, 0.3); e = fig.keys[-2][0]               # out slowly with the hips up
    fig.key(slide(fig, 1, False), 0.6)                         # hips down
    fig.key(slide(fig, 0, False), 1.0)                         # heels back without load
    fig.key(start, 0.6)
    return {"marks": {"start": 1, "end": e}}


@ex("sliding-leg-curl", azimuth=70, elevation=12)
def sliding_leg_curl(fig):
    slide_setup(fig)
    return {"marks": rep(fig, slide(fig, 0, True), slide(fig, 1, True), to_end=2.5, back=1.5)}


@ex("sliding-leg-curl-single", azimuth=70, elevation=12)
def sliding_leg_curl_single(fig):
    slide_setup(fig, legs=("l",))
    return {"marks": rep(fig, slide(fig, 0, True, ("l",)), slide(fig, 1, True, ("l",)), to_end=2.5, back=1.5)}


# ---- football prehab: Nordic curl ----
def nordic(fig, lean_deg, hands="chest"):
    """Kneeling on the mat, heels under the sofa; the body stays straight from the knees and tips forward."""
    a = math.radians(lean_deg)
    knee_y = -0.02
    knee = V(0, knee_y, 0.055)
    pel = knee + V(0, -math.sin(a), math.cos(a)) * fig.thigh
    q = fig.pose().body(pelvis=pel, rot=(lean_deg, 0, 0), neck=-5)
    for s, x in F.SIDES:
        q.foot(s, (0.10 * x, knee_y + fig.shin, 0.07), toes=(0.05 * x, 1, -0.25), sole=(0, 0.25, 1), knee=(0, -0.6, -1))
        if hands == "chest":                                    # arms crossed on the chest
            c = q.chest(0.13) + q.dir(-0.07 * x, 0, 0.06)
            q.hand(s, c, fingers=q.dir(-x, 0, 0.35), palm=q.dir(0, 1, 0), grip="flat", elbow=q.dir(x, -0.3, -1))
        else:                                                   # catching the fall
            sh = q.shoulder(s)
            q.hand(s, (sh.x + 0.06 * x, sh.y - 0.08, 0.03), fingers=(0.1 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.5 * x, 0.7, 0.4))
    return q.done()


def nordic_setup(fig):
    F.sofa((0, 0.40, 0))
    F.mat_floor((0, -0.35), size=(0.62, 1.3))


@ex("nordic-curl-partial", azimuth=76, elevation=8)
def nordic_curl_partial(fig):
    nordic_setup(fig)
    return {"marks": rep(fig, nordic(fig, 0), nordic(fig, 42), to_end=3.0, back=1.5)}


@ex("nordic-curl", azimuth=76, elevation=8)
def nordic_curl(fig):
    nordic_setup(fig)
    start, deep = nordic(fig, 0), nordic(fig, 62)
    floor = nordic(fig, 80, hands="floor")
    fig.key(start, 0, 0.4)
    fig.key(deep, 3.0)
    fig.key(floor, 0.8, 0.4); e = fig.keys[-2][0]
    fig.key(start, 1.6)
    return {"marks": {"start": 1, "end": e}}


@ex("nordic-curl-full", azimuth=76, elevation=8)
def nordic_curl_full(fig):
    nordic_setup(fig)
    start, deep = nordic(fig, 0), nordic(fig, 66)
    floor = nordic(fig, 80, hands="floor")
    fig.key(start, 0, 0.4)
    fig.key(deep, 3.0)
    fig.key(floor, 0.6, 0.2); e = fig.keys[-2][0]
    fig.key(nordic(fig, 55), 0.8)
    fig.key(start, 1.6)
    return {"marks": {"start": 1, "end": e}}


# ---- warm-up ----
@ex("arm-circles", azimuth=40, elevation=8, min_z=0.6)
def arm_circles(fig):
    def p(phase):
        q = standing(fig)
        a = math.radians(phase)
        for s, x in F.SIDES:
            d = V(x, 0.3 * math.cos(a), 0.3 * math.sin(a))
            q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, 0, -1), grip="flat", elbow=(0, 1, 0))
        return q.done()
    for i, ph in enumerate((0, 90, 180, 270, 360)):
        fig.key(p(ph), 0 if i == 0 else 0.35)
    for ph in (90, 180, 270, 360):
        fig.key(p(ph), 0.35)
    return {"marks": {"start": fig.keys[1][0], "end": fig.keys[3][0]}}


@ex("hip-flexor-stretch", kind="hold", azimuth=74, elevation=8)
def hip_flexor_stretch(fig):
    F.mat_floor((0, 0.0), size=(0.62, 1.2))
    q = fig.pose().body(pelvis=(0, -0.02, 0.47), rot=(-4, 0, 0))
    q.foot("l", (0.12, -0.52, fig.ankle_z), toes=(0.08, -1, 0), sole=(0, 0, -1), knee=(0.1, -1, 0.3))
    q.knee_fixed("r", (-0.01, 0.42, -0.9), (0, 1, -0.05), toes=(0, 1, -0.25), sole=(0, 0.25, 1))
    hands_on_hips(q)
    return {"marks": hold(fig, q.done())}


# ---- needs equipment that is inactive at the moment (pull-up bar, door anchor) ----
BAR = V(0, 0, 1.98)


def hang(fig, sh_z, palms_forward, width):
    """Hanging from a doorway bar at BAR, knees bent and feet behind; the shoulders slightly behind the bar."""
    q = fig.pose().body(pelvis=(0, 0.05, sh_z - L_TORSO), rot=(-4, 0, 0), neck=-6)
    pf = V(0, -1 if palms_forward else 1, 0)
    for s, x in F.SIDES:
        w = BAR + V(width * x, 0, 0) - V(0, 0, 0.07) - pf * 0.03
        q.hand(s, w, fingers=(0, 0, 1), palm=pf, grip="grip", elbow=(x, -0.25 if palms_forward else -0.6, -0.6))
        q.knee_fixed(s, (0.03 * x, -0.2, -1), (0, 0.75, -0.66), toes=(0, 0.55, -0.83), sole=(0, 0.83, 0.55))
    return q.done()


def pull_up_setup():
    F.doorframe((0, 0.30, 0), bar=True)


@ex("pull-up", azimuth=28, elevation=4, min_z=0.3)
def pull_up(fig):
    pull_up_setup()
    return {"marks": rep(fig, hang(fig, 1.39, True, 0.27), hang(fig, 1.74, True, 0.27), to_end=1.0, back=2.0)}


@ex("chin-up", azimuth=28, elevation=4, min_z=0.3)
def chin_up(fig):
    pull_up_setup()
    return {"marks": rep(fig, hang(fig, 1.39, False, 0.17), hang(fig, 1.76, False, 0.17), to_end=1.0, back=2.0)}


@ex("pallof-press", azimuth=-20, elevation=44)   # from above the front: band sideways, press forward
def pallof_press(fig):
    o = F.doorframe((-1.0, 0.43, 0)); o.rotation_euler = (0, 0, math.pi / 2)
    anchor = V(-0.95, 0.0, 1.22)
    F.box("anchor", (0.07, 0.05, 0.05), anchor, F.material("anchor", "#2b2b2b", 0.6), 0.005)
    F.Band(fig, lambda: anchor, lambda: (F.fist(fig, "l") + F.fist(fig, "r")) / 2)
    def p(out):
        q = standing(fig, z=0.93, stance=0.16)
        c = q.chest(0.2)
        for s, x in F.SIDES:
            if out:
                sh = q.shoulder(s)
                dx = sh.x - 0.04 * x
                reach = math.sqrt(((fig.upper + fig.fore) * 0.975) ** 2 - dx ** 2 - 0.04 ** 2)
                w = V(0.04 * x, sh.y - reach, sh.z - 0.04)
                q.hand(s, w, fingers=(-0.15 * x, -1, 0), palm=(-x, 0, 0), grip="fist", elbow=(x, 0, -0.5))
            else:
                q.hand(s, c + V(0.04 * x, 0, -0.03), fingers=(-0.3 * x, -1, 0.1), palm=(-x, 0, 0), grip="fist",
                       elbow=(x, 0.2, -1))
        return q.done()
    return {"marks": rep(fig, p(False), p(True), to_end=1.0, back=2.0, pause=0.8)}


# ---- D19: leg swings, calves on the stair, jumps and intervals ----
def wall(x):
    """A wall section to lean on, its face at x (the figure's side)."""
    return F.box("wall", (0.08, 1.2, 2.0), (x + (0.04 if x > 0 else -0.04), 0, 1.0), F.material("wall", "#d9d4cc", 0.9),
                 0.005)


def rail(x, y, top=1.05):
    """A stair railing post the hand holds at `top`."""
    return F.cylinder("rail", 0.022, top, (x, y, top / 2), F.material("railwood", "#8a6a4a", 0.5))


def run_arms(q, left_forward, swing=1.0):
    """Arms bent about 90°, swinging opposite to the legs: the forward arm's hand at chest height."""
    for s, x in F.SIDES:
        fwd = (s == "l") == left_forward
        a = math.radians(45 * swing) * (1 if fwd else -1)
        upper = q.dir(0.12 * x, -math.sin(a), -math.cos(a))
        fore = q.dir(0.05 * x, -math.cos(a) if fwd else -0.6, math.sin(a) if fwd else 0.4)
        q.elbow_fixed(s, upper, fore, fingers=fore, palm=q.dir(-x, 0, 0), grip="fist")
    return q


def ball_foot(q, s, ball, angle, ankle_rest):
    """A foot standing on its ball at `ball`, turned by `angle` degrees about the ball (+ lifts the heel)."""
    a = math.radians(angle)
    rest = V(0, 0.14, ankle_rest - 0.025)                 # ball -> ankle at rest
    ankle = V(ball) + V(0, rest.y * math.cos(a) - rest.z * math.sin(a), rest.y * math.sin(a) + rest.z * math.cos(a))
    q.foot(s, ankle, toes=(0, -math.cos(a), -math.sin(a)), sole=(0, math.sin(a), -math.cos(a)), knee=q.dir(0, -1, 0))
    return ankle


@ex("leg-swing", azimuth=78, elevation=8)
def leg_swing(fig):
    wall(-0.50)
    def p(deg):
        q = fig.pose().body(pelvis=(-0.03, 0, PELVIS_STAND), rot=(-0.12 * deg, 0, 0))
        q.stand("r", 0.10, 0.0, 6)
        a = math.radians(deg)
        # nearly straight; a little shorter where the foot passes the floor
        free = q.hip("l") + V(0.02, -math.sin(a), -math.cos(a)) * (fig.thigh + fig.shin) * (0.985 - 0.02 * math.cos(a))
        q.foot("l", free, toes=(0, -math.cos(a) * 0.4 - 0.2, 0.5 * math.sin(a) - 0.1), knee=(0, -math.cos(a), math.sin(a)))
        q.hand("r", (-0.47, -0.02, 1.30), fingers=(0, 0, 1), palm=(-1, 0, 0), grip="flat", elbow=(0, 1, -0.3))
        w = q.shoulder("l") + V(0.35, -0.05, -1).normalized() * (fig.upper + fig.fore) * 0.98
        q.hand("l", w, fingers=(0.3, 0, -1), palm=(-1, 0, 0), grip="relaxed")
        return q.done()
    # keys along the arc: between two keys the foot moves in a straight line, so few keys would bend the knee
    fig.key(p(55), 0, 0.15)
    for deg in (35, 15, -5, -20):
        fig.key(p(deg), 0.16)
    fig.key(p(-30), 0.12, 0.1); e = fig.keys[-2][0]
    for deg in (-20, -5, 15, 35):
        fig.key(p(deg), 0.16)
    fig.key(p(55), 0.12)
    return {"marks": {"start": 1, "end": e}}


def calf_raise(fig, angle, single=False, dumbbell=False):
    h = 0.18
    q = fig.pose()
    ankle_rest = fig.ankle_z
    lift = 0.14 * math.sin(math.radians(angle)) + (ankle_rest - 0.025) * (math.cos(math.radians(angle)) - 1)
    q.body(pelvis=(0.03 if single else 0, 0.12, PELVIS_STAND + h + lift - 0.005), rot=(3, 0, 0))
    ball_foot(q, "l", (0.10 if not single else 0.08, -0.02, h + 0.025), angle, ankle_rest)
    if single:
        q.knee_fixed("r", q.dir(-0.02, 0.15, -1), q.dir(0, 1, -0.25), toes=(0, -0.2, -1), sole=(0, 1, -0.2))
    else:
        ball_foot(q, "r", (-0.10, -0.02, h + 0.025), angle, ankle_rest)
    q.hand("r", (-0.40, -0.10, 1.12 + lift), fingers=(0, -1, 0), palm=(-1, 0, 0), grip="grip", elbow=(-0.3, 1, -0.5))
    if dumbbell:
        w = q.shoulder("l") + V(0.07, 0, -1).normalized() * ((fig.upper + fig.fore) * 0.982)
        q.hand("l", w, fingers=(0, 0, -1), palm=(-1, 0, 0), grip="grip", elbow=(0.3, 1, 0))
    else:
        w = q.shoulder("l") + V(0.10, -0.02, -1).normalized() * ((fig.upper + fig.fore) * 0.98)
        q.hand("l", w, fingers=(0.1, 0, -1), palm=(-1, 0, 0), grip="relaxed")
    return q.done()


def calf_scene(fig, dumbbell=False):
    """The lowest stair step (front edge at y -0.28, back edge at y +0.04: the heels hang off) and the railing."""
    objs = [F.step((0, -0.12, 0), h=0.18), rail(-0.40, -0.10, 1.12)]
    if dumbbell:
        dumbbells(fig, 8, sides=("l",))
    return objs


@ex("calf-raise-step", azimuth=78, elevation=10)
def calf_raise_step(fig):
    objs = calf_scene(fig)
    return {"marks": rep(fig, calf_raise(fig, -18), calf_raise(fig, 32), to_end=1.0, back=2.0, pause=0.6),
            "extra": objs}


@ex("single-leg-calf-raise", azimuth=78, elevation=10)
def single_leg_calf_raise(fig):
    objs = calf_scene(fig)
    return {"marks": rep(fig, calf_raise(fig, -18, True), calf_raise(fig, 32, True), to_end=1.0, back=2.0, pause=0.6),
            "extra": objs}


@ex("single-leg-calf-raise-dumbbell", azimuth=78, elevation=10)
def single_leg_calf_raise_dumbbell(fig):
    objs = calf_scene(fig, dumbbell=True)
    return {"marks": rep(fig, calf_raise(fig, -18, True, True), calf_raise(fig, 32, True, True), to_end=1.0,
                         back=2.0, pause=0.6), "extra": objs}


@ex("pogo-jump", azimuth=60, elevation=8)
def pogo_jump(fig):
    def p(air):
        z = 0.11 if air else 0.0
        q = fig.pose().body(pelvis=(0, 0.01, PELVIS_STAND + 0.03 + z), rot=(3, 0, 0))
        for s, x in F.SIDES:
            if air:
                q.foot(s, (0.11 * x, 0.04, fig.ankle_z + 0.05 + z), toes=(0.1 * x, -0.45, -1), sole=(0, 1, -0.45),
                       knee=(0.1 * x, -1, 0))
            else:
                q.foot(s, (0.11 * x, 0.04, fig.ankle_z + 0.04), toes=(0.1 * x, -1, -0.3), sole=(0, 0.3, -1),
                       knee=(0.1 * x, -1, 0))
                q.toes_bent(s, 22)
        for s, x in F.SIDES:
            q.elbow_fixed(s, q.dir(0.15 * x, 0.1, -1), q.dir(0.1 * x, -1, -0.35), fingers=q.dir(0.1 * x, -1, -0.35),
                          palm=q.dir(-x, 0, 0), grip="relaxed")
        return q.done()
    ground, air = p(False), p(True)
    fig.key(ground, 0, 0.05)
    fig.key(air, 0.18, 0.04); e = fig.keys[-2][0]
    fig.key(ground, 0.18, 0.05)
    fig.key(air, 0.18, 0.04)
    fig.key(ground, 0.18)
    return {"marks": {"start": 1, "end": e}}


def one_leg_landing(fig, x):
    """Landed on the left leg at x: knee and hip bent, the right foot lifted beside the left ankle."""
    q = fig.pose().body(pelvis=(x - 0.05, 0.08, 0.78), rot=(30, -8, 0), spine=8)
    q.foot("l", (x + 0.05, -0.02, fig.ankle_z), toes=(0.15, -1, 0), sole=(0, 0, -1), knee=(0.1, -1, 0))
    # the free leg hangs behind, knee bent, the foot off the floor beside and behind the standing heel
    q.knee_fixed("r", q.dir(-0.10, -0.15, -1), q.dir(-0.05, 1, -0.55), toes=(-0.1, -0.3, -1), sole=(0, 1, -0.3))
    for s, xs in F.SIDES:
        d = V(0.30 * xs, -1, -0.45)
        q.hand(s, q.arm_to(s, d, bend=0.04), fingers=d, palm=(-xs, 0, 0), grip="relaxed", elbow=(xs, 0.4, -0.5))
    return q.done()


@ex("lateral-bound-stick", kind="alt", azimuth=14, elevation=8)
def lateral_bound_stick(fig):
    left = one_leg_landing(fig, 0.32)
    right = F.mirror(left)
    def air(to_left):
        q = fig.pose().body(pelvis=(0, 0.04, PELVIS_STAND - 0.02), rot=(14, -14 if to_left else 14, 0))
        lead, trail = ("l", "r") if to_left else ("r", "l")
        xl = 1 if to_left else -1
        q.foot(lead, (0.30 * xl, 0.0, 0.22), toes=(0.3 * xl, -1, -0.2), sole=(-0.3 * xl, 0, -1), knee=(0.3 * xl, -1, 0.2))
        q.foot(trail, (-0.18 * xl, 0.12, 0.28), toes=(-0.2 * xl, -0.6, -0.8), sole=(0, 0.8, -0.6), knee=(0, -1, -0.3))
        for s, xs in F.SIDES:
            d = V(0.5 * xs, -0.6, -0.3)
            q.hand(s, q.arm_to(s, d, bend=0.05), fingers=d, palm=(0, 0, -1), grip="relaxed", elbow=(xs, 0.4, -0.5))
        return q.done()
    fig.key(right, 0, 0.6)
    fig.key(air(True), 0.32); a1 = fig.keys[-1][0]
    fig.key(left, 0.28, 1.4); e1 = fig.keys[-2][0] + 12
    fig.key(air(False), 0.32); a2 = fig.keys[-1][0]
    fig.key(right, 0.28, 0.8); e2 = fig.keys[-2][0] + 12
    # the camera also fits the flight (higher than the landings)
    return {"marks": {"start": 1, "end": e1, "end2": e2}, "fit": [a1, a2]}


def half_squat(fig, depth=0.32, arms_back=True):
    q = fig.pose().body(pelvis=(0, depth * 0.40, PELVIS_STAND - depth), rot=(depth * 95, 0, 0))
    squat_feet(q, stance=0.14, turn=12, knees_out=0.3)
    for s, x in F.SIDES:
        d = V(0.12 * x, 0.6, -1) if arms_back else V(0.12 * x, -1, -0.4)
        q.hand(s, q.arm_to(s, d, bend=0.02), fingers=d, palm=(-x, 0, 0), grip="relaxed", elbow=(x, 0, 0))
    return q.done()


@ex("squat-jump-stick", azimuth=58, elevation=8)
def squat_jump_stick(fig):
    stand = hands_hanging(standing(fig, stance=0.14, turn=12)).done()
    load = half_squat(fig, 0.34)
    def air():
        q = fig.pose().body(pelvis=(0, 0.02, PELVIS_STAND + 0.24), rot=(-2, 0, 0))
        for s, x in F.SIDES:
            q.foot(s, (0.13 * x, 0.04, fig.ankle_z + 0.27), toes=(0.15 * x, -0.4, -1), sole=(0, 1, -0.4),
                   knee=(0.15 * x, -1, 0))
            d = V(0.25 * x, -0.25, 1)
            q.hand(s, q.arm_to(s, d), fingers=d, palm=(-x, 0, 0), grip="flat", elbow=(x, 0, 0))
        return q.done()
    land = half_squat(fig, 0.30, arms_back=False)
    fig.key(stand, 0, 0.3)
    fig.key(load, 0.6, 0.1)
    fig.key(air(), 0.28, 0.06); e = fig.keys[-2][0]
    fig.key(land, 0.3, 1.6); land_f = fig.keys[-2][0] + 10
    fig.key(stand, 0.7)
    return {"marks": {"start": land_f, "end": e}}


@ex("high-knees", azimuth=62, elevation=8)
def high_knees(fig):
    def p(left_up):
        q = fig.pose().body(pelvis=(0, 0.0, PELVIS_STAND + 0.03), rot=(-3, 0, 0))
        up, down = ("l", "r") if left_up else ("r", "l")
        xu = 1 if left_up else -1
        q.knee_fixed(up, q.dir(0.03 * xu, -1, 0.05), q.dir(0, 0.15, -1), toes=(0.05 * xu, -1, -0.5),
                     sole=(0, 0.5, -1))
        q.foot(down, (-0.10 * xu, 0.02, fig.ankle_z + 0.05), toes=(-0.05 * xu, -1, -0.35), sole=(0, 0.35, -1),
               knee=(0, -1, 0))
        q.toes_bent(down, 28)
        return run_arms(q, left_forward=not left_up).done()
    a, b = p(True), p(False)
    fig.key(a, 0, 0.05)
    fig.key(b, 0.3, 0.05); e = fig.keys[-2][0]
    fig.key(a, 0.3, 0.05)
    fig.key(b, 0.3, 0.05)
    fig.key(a, 0.3)
    return {"marks": {"start": 1, "end": e}}


def shuffle_stance(fig, x, wide):
    w = 0.30 if wide else 0.17
    q = fig.pose().body(pelvis=(x, 0.18, 0.78), rot=(32, 0, 0), spine=6)
    for s, xs in F.SIDES:
        q.foot(s, (x + w * xs, 0.0, fig.ankle_z + 0.02), toes=(0.15 * xs, -1, -0.15), sole=(0, 0.15, -1),
               knee=(0.4 * xs, -1, 0))
        q.toes_bent(s, 12)
        q.elbow_fixed(s, q.dir(0.2 * xs, -0.35, -1), q.dir(0.05 * xs, -1, 0.1), fingers=q.dir(0, -1, 0.1),
                      palm=q.dir(-xs, 0, 0), grip="relaxed")
    return q.done()


@ex("lateral-shuffle", azimuth=12, elevation=8)
def lateral_shuffle(fig):
    seq = [(0.0, True), (0.13, False), (0.26, True), (0.13, False), (0.0, True), (-0.13, False), (-0.26, True),
           (-0.13, False), (0.0, True)]
    for i, (x, wide) in enumerate(seq):
        fig.key(shuffle_stance(fig, x, wide), 0 if i == 0 else 0.22)
    return {"marks": {"start": fig.keys[0][0], "end": fig.keys[2][0]}}


@ex("mountain-climber", azimuth=72, elevation=12)
def mountain_climber(fig):
    F.mat_floor((0, 0.15))
    def p(left_in):
        q = prone_line(fig, 0.80, 0.115, 0.58, lift=0.04)
        for s, x in F.SIDES:
            q.hand(s, (0.22 * x, -0.46, 0.03), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.3 * x, 0.65, 0.5))
        s, x = ("l", 1) if left_in else ("r", -1)
        q.foot(s, (0.12 * x, 0.02, 0.17), toes=(0, -0.5, -1), sole=(0, 1, -0.5), knee=(0.1 * x, -0.4, -1))
        return q.done()
    a, b = p(True), p(False)
    fig.key(a, 0, 0.05)
    fig.key(b, 0.32, 0.05); e = fig.keys[-2][0]
    fig.key(a, 0.32, 0.05)
    fig.key(b, 0.32, 0.05)
    fig.key(a, 0.32)
    return {"marks": {"start": 1, "end": e}}


@ex("burpee", azimuth=70, elevation=10)
def burpee(fig):
    F.mat_floor((0, 0.30))
    stand = hands_hanging(standing(fig, stance=0.13, turn=10)).done()
    def crouch():
        q = fig.pose().body(pelvis=(0, 0.16, 0.50), rot=(58, 0, 0), spine=12)
        squat_feet(q, stance=0.15, turn=12, knees_out=0.35)
        for s, x in F.SIDES:
            q.hand(s, (0.20 * x, -0.32, 0.03), fingers=(0.1 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.4 * x, 0.6, 0.4))
        return q.done()
    def plank():
        q = prone_line(fig, 0.96, 0.115, 0.56)
        for s, x in F.SIDES:
            q.hand(s, (0.22 * x, -0.30, 0.03), fingers=(0.15 * x, -1, 0), palm=(0, 0, -1), grip="flat",
                   elbow=(0.3 * x, 0.65, 0.5))
        return q.done()
    def jump():
        q = fig.pose().body(pelvis=(0, 0.0, PELVIS_STAND + 0.18), rot=(-2, 0, 0))
        for s, x in F.SIDES:
            q.foot(s, (0.13 * x, 0.03, fig.ankle_z + 0.21), toes=(0.15 * x, -0.4, -1), sole=(0, 1, -0.4),
                   knee=(0.15 * x, -1, 0))
            d = V(0.2 * x, -0.15, 1)
            q.hand(s, q.arm_to(s, d), fingers=d, palm=(0, 1, 0), grip="flat", elbow=(x, 0, 0))
        return q.done()
    c = crouch()
    fig.key(stand, 0, 0.3)
    fig.key(c, 0.55, 0.05)
    fig.key(plank(), 0.3, 0.25); e = fig.keys[-2][0] + 3
    fig.key(c, 0.3, 0.05)
    fig.key(stand, 0.45)
    fig.key(jump(), 0.25, 0.05); j = fig.keys[-2][0]
    fig.key(stand, 0.3, 0.3)
    return {"marks": {"start": 1, "end": e}, "fit": [j]}
