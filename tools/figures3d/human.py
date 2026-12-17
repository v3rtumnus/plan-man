# Builds the figure once (MakeHuman CC0 body, skin, hair, clothes, game_engine rig) and saves it as human.blend.
# blender -b --python human.py -- <out.blend>
import bpy, importlib, sys

out = sys.argv[sys.argv.index("--") + 1]
HS = importlib.import_module("bl_ext.user_default.mpfb.services.humanservice").HumanService
TS = importlib.import_module("bl_ext.user_default.mpfb.services.targetservice").TargetService
MH = "/mh/"

bpy.ops.wm.read_factory_settings(use_empty=True)
macro = TS.get_default_macro_info_dict()
macro.update(gender=1.0, age=0.45, muscle=0.62, weight=0.48, height=0.6, proportions=0.6)
base = HS.create_human(scale=0.1, feet_on_ground=True, macro_detail_dict=macro)
rig = HS.add_builtin_rig(base, "game_engine")
rig.name = "rig"; base.name = "body"


def mat(name, hex_rgb, rough):
    m = bpy.data.materials.new(name); m.use_nodes = True
    p = m.node_tree.nodes["Principled BSDF"]
    p.inputs["Base Color"].default_value = (*[(int(hex_rgb[i:i + 2], 16) / 255) ** 2.2 for i in (1, 3, 5)], 1)
    p.inputs["Roughness"].default_value = rough
    return m


def asset(path, kind, mtype="MAKESKIN"):
    before = set(bpy.data.objects)
    HS.add_mhclo_asset(MH + path, base, asset_type=kind, material_type=mtype)
    return [o for o in bpy.data.objects if o not in before and o.type == "MESH"]


HS.set_character_skin(MH + "skins/young_caucasian_male/young_caucasian_male.mhmat", base, skin_type="ENHANCED_SSS")
asset("eyes/high-poly/high-poly.mhclo", "Eyes", "PROCEDURAL_EYES")
asset("eyebrows/eyebrow001/eyebrow001.mhclo", "Eyebrows")
asset("eyelashes/eyelashes01/eyelashes01.mhclo", "Eyelashes")
asset("hair/short02/short02.mhclo", "Hair")
suit = asset("clothes/male_casualsuit06/male_casualsuit06.mhclo", "Clothes")

# plain colours instead of the printed textures: shirt above the waist, training trousers below
shirt, pants = mat("shirt", "#3b5b9a", 0.85), mat("pants", "#2a3040", 0.85)
waist = (rig.matrix_world @ rig.data.bones["thigh_l"].head_local).z + 0.07
for o in suit:
    o.data.materials.clear(); o.data.materials.append(shirt); o.data.materials.append(pants)
    masks = [m for m in base.modifiers if m.type == "MASK"]
    dg = bpy.context.evaluated_depsgraph_get(); ev = o.evaluated_get(dg); me = ev.to_mesh()
    idx = [1 if (ev.matrix_world @ p.center).z < waist else 0 for p in me.polygons]
    ev.to_mesh_clear()
    assert len(idx) == len(o.data.polygons), "clothes topology changed during evaluation"
    for i, poly in enumerate(o.data.polygons):
        poly.material_index = idx[i]
for o in bpy.data.objects:
    if o.type == "MESH" and o.parent in (rig, base):
        for p in o.data.polygons:
            p.use_smooth = True

bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=out, compress=True)
print("saved", out, sorted(b.name for b in rig.data.bones if not any(f in b.name for f in ("index", "middle", "ring", "pinky", "thumb"))))
