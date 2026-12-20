# Renders one exercise: blender -b /build/human.blend --python render.py -- <slug> <preview|final> <outdir> [samples]
#   preview: 480 x 320, few samples, only the marked frames (start, end, ...) as <slug>-<mark>.png
#   final:   720 x 480, every frame of one loop as <outdir>/<slug>/fNNNN.png plus <slug>.json (marks, kind)
import bpy, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import figure as F          # noqa: E402
import exercises as E       # noqa: E402

args = sys.argv[sys.argv.index("--") + 1:]
slug, mode, out = args[0], args[1], args[2]
samples = int(args[3]) if len(args) > 3 else (8 if mode == "preview" else 16)

ex = E.REGISTRY[slug]
sc = F.scene()
fig = F.Figure()
spec = ex.build(fig)                  # keyframes in fig.keys, returns marks, extra objects and frames to fit
fig.bake()
first, last = fig.keys[0][0], fig.keys[-1][0]
sc.frame_start = first
sc.frame_end = max(first, last - 1)   # the last key equals the first: the clip loops
marks = spec["marks"]
sc.render.resolution_x, sc.render.resolution_y = (480, 320) if mode == "preview" else (720, 480)
sc.cycles.samples = samples
F.frame_camera(sc, fig, ex.azimuth, ex.elevation, sorted(set(marks.values()) | set(spec.get("fit", []))),
               extra=spec.get("extra", []), margin=ex.margin, aim_z=ex.aim_z, min_z=ex.min_z)
sc.render.image_settings.file_format = "PNG"; sc.render.image_settings.color_mode = "RGBA"
os.makedirs(out, exist_ok=True)
if mode == "preview":
    for name, f in marks.items():
        sc.frame_set(f); sc.render.filepath = f"{out}/{slug}-{name}.png"
        bpy.ops.render.render(write_still=True)
else:
    with open(f"{out}/{slug}.json", "w") as fh:
        json.dump({"slug": slug, "kind": ex.kind, "marks": {k: v - first for k, v in marks.items()},
                   "frames": sc.frame_end - first + 1, "fps": sc.render.fps}, fh)
    if ex.kind == "hold":
        sc.frame_set(marks["start"]); sc.render.filepath = f"{out}/{slug}/f0001.png"
        bpy.ops.render.render(write_still=True)
    else:
        # Frame by frame, not render(animation=True): frame_set runs the frame handlers (the band) before each
        # render. An animation render does not pass their edits on to Cycles, and the band stayed in the pose of
        # the last frame_set (the camera framing) for the whole clip.
        for f in range(sc.frame_start, sc.frame_end + 1):
            path = f"{out}/{slug}/f{f:04d}.png"
            if os.path.exists(path):      # resumes an interrupted exercise
                continue
            sc.frame_set(f); sc.render.filepath = path
            bpy.ops.render.render(write_still=True)
print("rendered", slug, mode)
