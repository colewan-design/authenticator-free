"""
Multi-angle check renders of every asset in Authenticator_Master.blend (look development,
not shipped). Each asset is isolated, framed automatically and rendered from two angles
at the end of its animation clip and part-way through.

    blender -b blender/Authenticator_Master.blend -P blender/check_renders.py -- [--samples 64]

Writes blender/fallback-renders/check/<asset>-<frame>-<view>.png
"""
import math
import os
import sys

import bpy
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import authlib as A  # noqa: E402

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
SAMPLES = int(argv[argv.index("--samples") + 1]) if "--samples" in argv else 64
OUT = os.path.join(A.RENDER_DIR, "check")
os.makedirs(OUT, exist_ok=True)

scn = bpy.context.scene
A.setup_cycles(scn, samples=SAMPLES, w=700, h=700, transparent=False)

GROUPS = {
    "hero": ["Phone", "Pedestal", "HeroShield"],
    "phone-back": ["Phone"],
    "logo": ["Logo"],
    "otp-cards": ["OTPCards"],
    "vault": ["Vault", "CategoryCards"],
    "shield": ["Shield", "Fingerprint"],
    "enclosure": ["Enclosure"],
    "capsule": ["BackupCapsule"],
}
MID = {"hero": 30, "otp-cards": 24, "vault": 50, "shield": 26, "enclosure": 40, "capsule": 50}
VIEWS = {"a": (-28, 14), "b": (32, 8)}

screen = A.screen_material("M_Screen_check", os.path.join(A.TEX_DIR, "screens", "twofa.png"))
bpy.data.objects["Phone_Screen"].data.materials[0] = screen

# the fingerprint sits on the shield core for this check
fp = bpy.data.objects["Fingerprint"]
fp.location = (0, -0.032, 0.012)

cam = bpy.data.objects.new("CheckCam", bpy.data.cameras.new("CheckCam"))
scn.collection.objects.link(cam)
cam.data.lens = 85
cam.data.clip_start = 0.01
scn.camera = cam

roots = {n for g in GROUPS.values() for n in g}
all_roots = [o for o in bpy.data.objects if o.parent is None and o.type in ("EMPTY", "MESH")
             and not o.name.startswith(("Softbox", "Rim_", "CheckCam"))]


def show_only(names):
    keep = set()
    for n in names:
        ob = bpy.data.objects[n]
        keep.add(ob)
        keep.update(ob.children_recursive)
    for ob in bpy.data.objects:
        if ob.type in ("MESH", "EMPTY") and not ob.name.startswith(("Softbox", "Rim_")):
            ob.hide_render = ob not in keep
    return [o for o in keep if o.type == "MESH"]


def frame_camera(meshes, yaw, pitch):
    dg = bpy.context.evaluated_depsgraph_get()
    pts = []
    for ob in meshes:
        ev = ob.evaluated_get(dg)
        mw = ev.matrix_world
        for v in ev.data.vertices:
            pts.append(mw @ v.co)
    lo = Vector((min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts)))
    hi = Vector((max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts)))
    c = (lo + hi) / 2
    r = (hi - lo).length / 2
    fov = 2 * math.atan(18 / cam.data.lens)
    dist = r / math.sin(fov / 2) * 1.05
    y, p = math.radians(yaw), math.radians(pitch)
    d = Vector((math.sin(y) * math.cos(p), -math.cos(y) * math.cos(p), math.sin(p)))
    cam.location = c + d * dist
    cam.rotation_euler = (c - cam.location).to_track_quat("-Z", "Y").to_euler()


for name, members in GROUPS.items():
    meshes = show_only(members)
    frames = [400] + ([MID[name]] if name in MID else [])
    for f in frames:
        scn.frame_set(f)
        for view, (yaw, pitch) in VIEWS.items():
            if name == "phone-back":
                yaw += 180
            frame_camera(meshes, yaw, pitch)
            scn.render.filepath = os.path.join(OUT, f"{name}-{f}-{view}.png")
            bpy.ops.render.render(write_still=True)
            print("RENDERED", scn.render.filepath)
