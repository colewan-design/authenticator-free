"""
Poster renders for every chapter of the website (the static fallback for reduced motion,
no WebGL, context loss and slow devices), posed exactly like the live scene.

    blender -b blender/Authenticator_Master.blend -P blender/render_fallbacks.py -- [--samples 192] [--only hero,twofa] [--quick]

Reads web/src/three/poses.json (the runtime choreography): each chapter's "poster" pose
places the same actors, sets the same animation-clip progress (NLA strip time) and frames
the same subject box as web/src/three/CameraController.js. Phones show the real app
screenshots, cards show blender/textures/faces (run blender/tools/make_faces.py first).
Transparent film with a shadow catcher, so posters sit on the page background.

Writes blender/fallback-renders/<chapter>.png (1320 x 1200 RGBA). `npm run posters` in
web/ turns them into WebP.
"""
import json
import math
import os
import sys

import bmesh
import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import authlib as A  # noqa: E402

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
SAMPLES = int(argv[argv.index("--samples") + 1]) if "--samples" in argv else 192
ONLY = argv[argv.index("--only") + 1].split(",") if "--only" in argv else None
QUICK = "--quick" in argv          # framing check: small, few samples, separate folder
W, H = (330, 300) if QUICK else (1320, 1200)
if QUICK:
    SAMPLES = 12
PED_TOP = 0.026
ARC_PROGRESS = 0.72

POSES = json.load(open(os.path.join(A.ROOT, "web", "src", "three", "poses.json"), encoding="utf-8"))
META = json.load(open(os.path.join(A.EXPORT_DIR, "asset-meta.json"), encoding="utf-8"))
CLIPS = META["clips"]


def snapshot(chapter):
    hidden = POSES["hidden"]
    p = POSES["poses"][chapter]
    spec = p["poster"]
    base_pose = p[spec] if isinstance(spec, str) else p[spec["from"]]
    out = {k: {**hidden[k], **base_pose.get(k, {})} for k in hidden}
    if not isinstance(spec, str):
        for k, v in spec.items():
            if k != "from":
                out[k].update(v)
    return out


def rig(st):
    return A.three_matrix((st.get("x", 0), st.get("y", 0), st.get("z", 0)),
                          (st.get("rx", 0), st.get("ry", 0), st.get("rz", 0)), max(st.get("s", 1), 1e-4))


def fit_fov(cam, aspect):
    d = math.dist((cam["x"], cam["y"], cam["z"]), (cam["tx"], cam["ty"], cam["tz"]))
    t = max(cam["h"] / 2 / d, cam["w"] / 2 / (d * aspect))
    return 2 * math.atan(t)


# ---------------------------------------------------------------- scene setup
scn = bpy.context.scene
A.setup_cycles(scn, samples=SAMPLES, w=W, h=H, transparent=True)
scn.cycles.film_transparent_glass = True
scn.cycles.film_transparent_roughness = 0.12
OB = bpy.data.objects

for ob in OB:
    if ob.name.startswith(("Softbox_", "Rim_")):
        ob.visible_camera = False

bm = bmesh.new()
bmesh.ops.create_grid(bm, x_segments=1, y_segments=1, size=2.0)
fme = bpy.data.meshes.new("PosterFloor")
bm.to_mesh(fme)
bm.free()
floor = OB.new("PosterFloor", fme)
scn.collection.objects.link(floor)
floor.is_shadow_catcher = True

cam = OB.new("PosterCam", bpy.data.cameras.new("PosterCam"))
bpy.data.collections["CAMERAS"].objects.link(cam)
cam.data.sensor_fit = "VERTICAL"
cam.data.clip_start = 0.01
cam.data.clip_end = 10
scn.camera = cam

# clip control: every NLA strip of a clip evaluates at a chosen action frame
STRIPS = {}
for ob in OB:
    ad = ob.animation_data
    if not ad:
        continue
    for tr in ad.nla_tracks:
        for st in tr.strips:
            STRIPS.setdefault(tr.name, []).append(st)


def set_clip(name, p):
    for st in STRIPS.get(name, []):
        st.use_animated_time = True
        st.strip_time = max(0.0, min(1.0, p)) * CLIPS[name] * 0.9999


# the phone and the glass shield are placed directly (their PhoneReveal is complete)
for name in ("Phone", "HeroShield"):
    for tr in OB[name].animation_data.nla_tracks:
        tr.mute = True
PHONE_REST = Matrix.Translation((0, 0, PED_TOP))
HS = OB["HeroShield"]
HS_REST = Matrix.Translation((0.016, 0.040, PED_TOP)) @ Matrix.Rotation(math.radians(-8), 4, "Z")

# fingerprint on the shield core, like actors.js
core = OB["Shield_Core"]
cs = [v.co for v in core.data.vertices]
fp = OB["Fingerprint"]
fp.parent = core
fp.matrix_parent_inverse = Matrix()
fp.location = (0, min(c.y for c in cs) - 0.0006, (min(c.z for c in cs) + max(c.z for c in cs)) / 2 + 0.006)
OB["Fingerprint_Pulse"].hide_render = True


# ---------------------------------------------------------------- materials
def image_face_material(name, path):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(path, check_existing=True)
    tex.interpolation = "Cubic"
    em = nt.nodes.new("ShaderNodeEmission")
    nt.links.new(tex.outputs["Color"], em.inputs["Color"])
    tr = nt.nodes.new("ShaderNodeBsdfTransparent")
    mix = nt.nodes.new("ShaderNodeMixShader")
    nt.links.new(tex.outputs["Alpha"], mix.inputs[0])
    nt.links.new(tr.outputs[0], mix.inputs[1])
    nt.links.new(em.outputs[0], mix.inputs[2])
    nt.links.new(mix.outputs[0], out.inputs["Surface"])
    return m


def arc_material(src, progress):
    m = src.copy()
    m.name = "M_RingArc_Poster"
    nt = m.node_tree
    outn = next(n for n in nt.nodes if n.type == "OUTPUT_MATERIAL")
    bsdf = outn.inputs["Surface"].links[0].from_node
    tc = nt.nodes.new("ShaderNodeTexCoord")
    sep = nt.nodes.new("ShaderNodeSeparateXYZ")
    lt = nt.nodes.new("ShaderNodeMath")
    lt.operation = "LESS_THAN"
    lt.inputs[1].default_value = progress
    tr = nt.nodes.new("ShaderNodeBsdfTransparent")
    mix = nt.nodes.new("ShaderNodeMixShader")
    nt.links.new(tc.outputs["UV"], sep.inputs[0])
    nt.links.new(sep.outputs["X"], lt.inputs[0])
    nt.links.new(lt.outputs[0], mix.inputs[0])
    nt.links.new(tr.outputs[0], mix.inputs[1])
    nt.links.new(bsdf.outputs[0], mix.inputs[2])
    nt.links.new(mix.outputs[0], outn.inputs["Surface"])
    return m


def set_object_material(ob, mat):
    ob.material_slots[0].link = "OBJECT"
    ob.material_slots[0].material = mat


FACES = os.path.join(A.TEX_DIR, "faces")
SCREENS = {n: A.screen_material(f"M_Poster_{n}", os.path.join(A.TEX_DIR, "screens", f"{n}.png"))
           for n in ("twofa", "passwords", "category", "settings", "backup")}
OTP = [image_face_material(f"M_PosterOTP_{i}", os.path.join(FACES, f"otp-{i}.png")) for i in (1, 2, 3)]
OTP_COPIED = image_face_material("M_PosterOTP_1c", os.path.join(FACES, "otp-1-copied.png"))
for i in (1, 2, 3, 4):
    set_object_material(OB[f"CatCard_{i}_Face"], image_face_material(f"M_PosterCat_{i}", os.path.join(FACES, f"cat-{i}.png")))
arc = arc_material(OB["OTPCard_1_Arc"].active_material, ARC_PROGRESS)
for i in (1, 2, 3):
    set_object_material(OB[f"OTPCard_{i}_Arc"], arc)


# ---------------------------------------------------------------- finale phones
def clone_phone(slot):
    root = OB["Phone"].copy()
    root.animation_data_clear()
    scn.collection.objects.link(root)
    root.parent = slot
    root.matrix_parent_inverse = Matrix()
    root.matrix_basis = Matrix()
    screen = None
    for ch in OB["Phone"].children:
        c = ch.copy()
        scn.collection.objects.link(c)
        c.parent = root
        c.matrix_parent_inverse = ch.matrix_parent_inverse.copy()
        if ch.name.startswith("Phone_Screen"):
            screen = c
    return root, screen


FINALE = {k: clone_phone(OB[f"FinalSlot_{k}"]) for k in ("L", "R")}
PHONE_SCREEN = OB["Phone_Screen"]


# ---------------------------------------------------------------- posing
def show(ob, on):
    ob.hide_render = not on
    for c in ob.children_recursive:
        if c.name != "Fingerprint_Pulse":
            c.hide_render = not on


def pose(chapter):
    st = snapshot(chapter)
    vis = lambda a, lim=0.002: st[a].get("s", 1) > lim  # noqa: E731

    phone_m = rig(st["phone"]) @ PHONE_REST
    OB["Phone"].matrix_world = phone_m
    set_object_material(PHONE_SCREEN, SCREENS[POSES["screens"][chapter]])

    OB["Pedestal"].matrix_world = rig(st["pedestal"])
    show(OB["Pedestal"], vis("pedestal"))
    HS.matrix_world = rig(st["heroShield"]) @ HS_REST
    show(HS, vis("heroShield"))
    OB["Logo"].hide_render = True

    show(OB["OTPCards"], vis("cards", 0.02))
    OB["OTPCards"].matrix_world = phone_m
    set_clip("CardSpread", st["cards"]["p"])
    copied = st["cards"].get("copied", 0) > 0.5
    for i in (1, 2, 3):
        set_object_material(OB[f"OTPCard_{i}_Face"], OTP_COPIED if (i == 1 and copied) else OTP[i - 1])

    for root in ("Vault", "CategoryCards"):
        OB[root].matrix_world = rig(st["vault"])
        show(OB[root], vis("vault"))
    set_clip("VaultOpen", st["vault"]["open"])

    OB["Enclosure"].matrix_world = rig(st["enclosure"])
    show(OB["Enclosure"], vis("enclosure"))
    set_clip("EnclosureForm", st["enclosure"]["form"])

    OB["Shield"].matrix_world = rig(st["shield"])
    show(OB["Shield"], vis("shield"))
    set_clip("ShieldAssemble", st["shield"]["assemble"])
    set_clip("FingerprintPulse", 0.2)

    OB["BackupCapsule"].matrix_world = rig(st["capsule"])
    show(OB["BackupCapsule"], vis("capsule"))
    set_clip("BackupSeal", st["capsule"]["seal"])

    set_clip("FinalReveal", st["finale"]["reveal"])
    for k, (root, screen) in FINALE.items():
        show(root, vis("finale"))
        set_object_material(screen, SCREENS[POSES["finaleScreens"][k]])

    c = st["cam"]
    pos = A.three_to_blender((c["x"], c["y"], c["z"]))
    tgt = A.three_to_blender((c["tx"], c["ty"], c["tz"]))
    cam.location = pos
    cam.rotation_euler = (tgt - pos).to_track_quat("-Z", "Y").to_euler()
    cam.data.angle_y = fit_fov(c, W / H)
    scn.frame_set(1)


OUT = os.path.join(A.RENDER_DIR, "quick") if QUICK else A.RENDER_DIR
os.makedirs(OUT, exist_ok=True)
for chapter in POSES["chapters"]:
    if ONLY and chapter not in ONLY:
        continue
    pose(chapter)
    scn.render.filepath = os.path.join(OUT, f"{chapter}.png")
    bpy.ops.render.render(write_still=True)
    print("RENDERED", scn.render.filepath, flush=True)
