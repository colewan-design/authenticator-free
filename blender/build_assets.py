"""
Builds every 3D asset of the Authenticator website in Blender, from scratch, and
exports one GLB per asset for the browser.

    blender -b --factory-startup -P blender/build_assets.py -- [--no-export]

Writes
  blender/Authenticator_Master.blend     editable source (collections PRODUCT, FEATURE_CARDS,
                                         SECURITY, BACKUP, LIGHTING, CAMERAS, ANIMATION, EXPORT)
  blender/exports/<asset>.glb            uncompressed exports (web/scripts/optimize-models.mjs
                                         compresses them into web/public/assets/models/)
  blender/exports/asset-meta.json        dimensions the runtime needs (screen rect, pedestal top...)
  blender/textures/brushed_normal.png    baked brushed-metal normal map (shared)

Art direction: Reference C (modeling sheet) for shapes and materials, Reference B
(storyboard) for how assets combine. Generic Android phone: no brand's design is copied.
Animation clips: PhoneReveal, CardSpread, VaultOpen, EnclosureForm, ShieldAssemble,
FingerprintPulse, BackupSeal, FinalReveal (each an NLA track, merged per name on export).
"""
import json
import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import authlib as A  # noqa: E402

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
NO_EXPORT = "--no-export" in argv

T = Matrix.Translation
RX = lambda d: Matrix.Rotation(math.radians(d), 4, "X")  # noqa: E731
RY = lambda d: Matrix.Rotation(math.radians(d), 4, "Y")  # noqa: E731
RZ = lambda d: Matrix.Rotation(math.radians(d), 4, "Z")  # noqa: E731

scn = A.reset_scene()
M = A.materials()

COL = {n: A.collection(n) for n in ("PRODUCT", "FEATURE_CARDS", "SECURITY", "BACKUP",
                                     "LIGHTING", "CAMERAS", "ANIMATION", "EXPORT")}
EXPORTS = {}   # glb name -> list of objects
META = {}


def export_set(name, *objs):
    lst = EXPORTS.setdefault(name, [])
    for ob in objs:
        stack = [ob]
        while stack:
            o = stack.pop()
            if o not in lst:
                lst.append(o)
            stack.extend(o.children)


def padded(keys, length):
    """Every action of a clip spans [0, length], so NLA strips line up on export."""
    keys = sorted(keys, key=lambda k: k[0])
    if keys[0][0] > 0:
        keys.insert(0, (0, dict(keys[0][1])))
    if keys[-1][0] < length:
        keys.append((length, dict(keys[-1][1])))
    return keys


def anim(ob, clip, length, keys):
    A.animate(ob, clip, padded(keys, length))


# ================================================================ PHONE
PW, PH, PD, PR = 0.0745, 0.1625, 0.0088, 0.0105
SW = 0.0692
SH = SW * 20 / 9          # the app screenshots are 1080 x 2400 (9:20)
SR = 0.0072
FRONT_Y = -PD / 2          # flat front plane of the body
GLASS_T = 0.0007
SCREEN_Y = FRONT_Y - 0.0003 - 0.00004


def build_phone(col):
    root = A.empty("Phone", col)
    lift = T((0, 0, PH / 2))

    # frame: body + side buttons, anodized blue
    body = A.solid_mesh("tmp_body", [A.rrect(PW, PH, PR, seg=16)], PD, 0.0021, bevel_res=4)
    parts = [(body, lift @ A.ROT_FRONT)]
    for length, zc in ((0.024, 0.113), (0.012, 0.085)):
        b = A.solid_mesh("tmp_btn", [A.rrect(length, 0.0029, 0.00145, seg=6)], 0.0018, 0.0005, bevel_res=2)
        parts.append((b, T((PW / 2 - 0.0002, 0, zc)) @ RY(90)))
    frame = A.merge_meshes("Phone_Frame", parts)
    A.box_uv(frame, 18)
    A.mesh_object("Phone_Frame", frame, col, M["blue"], parent=root)

    # front: black glass plate + punch-hole camera (in front of the screen)
    glass = A.solid_mesh("tmp_front", [A.rrect(PW - 0.0018, PH - 0.0018, PR - 0.0009, seg=16)],
                         GLASS_T, 0.00025, bevel_res=2)
    hole = A.cylinder_mesh("tmp_hole", 0.0016, 0.0002, seg=24, axis="Y")
    module = A.solid_mesh("tmp_module", [A.rrect(0.0255, 0.0255, 0.0065, seg=8)], 0.0016, 0.0005, bevel_res=2)
    mx, mz = PW / 2 - 0.006 - 0.01275, PH - 0.006 - 0.01275
    front = A.merge_meshes("Phone_FrontGlass", [
        (glass, lift @ T((0, FRONT_Y + 0.00005, 0)) @ A.ROT_FRONT),
        (hole, T((0, SCREEN_Y - 0.00012, PH / 2 + SH / 2 - 0.0036))),
        (module, T((mx, PD / 2 + 0.0011, mz)) @ RX(-90)),
    ])
    A.mesh_object("Phone_FrontGlass", front, col, M["black"], parent=root)

    # back: frosted ice-white glass
    back = A.solid_mesh("tmp_back", [A.rrect(PW - 0.0018, PH - 0.0018, PR - 0.0009, seg=16)],
                        GLASS_T, 0.00025, bevel_res=2)
    back.transform(lift @ T((0, PD / 2 - 0.00005, 0)) @ RX(-90))
    back.name = "Phone_BackGlass"
    A.mesh_object("Phone_BackGlass", back, col, M["back"], parent=root)

    # camera lenses (back, top left seen from behind = +X)
    rings, lenses = [], []
    for dz in (0.0057, -0.0057):
        cx, cz = mx + 0.0040, mz + dz
        r = A.solid_mesh("tmp_ring", [A.circle_pts(0.0063, 40), A.circle_pts(0.0051, 40)], 0.0013, 0.0003, bevel_res=2)
        rings.append((r, T((cx, PD / 2 + 0.0022, cz)) @ RX(-90)))
        ln = A.cylinder_mesh("tmp_lens", 0.0052, 0.0006, seg=40, axis="Y")
        lenses.append((ln, T((cx, PD / 2 + 0.0021, cz))))
    A.mesh_object("Phone_LensRings", A.merge_meshes("Phone_LensRings", rings), col, M["silver"], parent=root)
    A.mesh_object("Phone_Lenses", A.merge_meshes("Phone_Lenses", lenses), col, M["lens"], parent=root)
    fl = A.cylinder_mesh("Phone_Flash", 0.0019, 0.0005, seg=20, axis="Y")
    fl.transform(T((mx - 0.0072, PD / 2 + 0.0020, mz + 0.0045)))
    A.mesh_object("Phone_Flash", fl, col, M["flash"], parent=root)

    # screen: separate plane, UVs exactly 0..1, swapped at runtime with real screenshots
    pts = [(x, z + PH / 2) for x, z in A.rrect(SW, SH, SR, seg=10)]
    scr = A.flat_mesh("Phone_Screen", pts, y=SCREEN_Y)
    A.planar_uv(scr, axes=(0, 2), bounds=(-SW / 2, SW / 2, PH / 2 - SH / 2, PH / 2 + SH / 2))
    A.mesh_object("Phone_Screen", scr, col, M["screen"], parent=root)

    META["phone"] = {"width": PW, "height": PH, "depth": PD,
                     "screen": {"width": SW, "height": SH, "centerY": PH / 2,
                                "frontZ": -SCREEN_Y, "aspect": "9:20"}}
    return root


# ================================================================ PEDESTAL / HERO SHIELD
PED_TOP = 0.026


def build_pedestal(col):
    root = A.empty("Pedestal", col)
    top = A.solid_mesh("Pedestal_Body", [A.circle_pts(0.090, 96)], PED_TOP - 0.004, 0.006, bevel_res=5)
    top.transform(T((0, 0, 0.004 + (PED_TOP - 0.004) / 2)))
    A.box_uv(top)
    A.mesh_object("Pedestal_Body", top, col, M["ceramic"], parent=root)
    glow = A.solid_mesh("Pedestal_Glow", [A.circle_pts(0.0955, 96)], 0.0042, 0.0012, bevel_res=2)
    glow.transform(T((0, 0, 0.0021)))
    A.mesh_object("Pedestal_Glow", glow, col, M["glow"], parent=root)
    META["pedestal"] = {"top": PED_TOP, "radius": 0.0955}
    return root


def shield_outline(w, h, n=40):
    """Heater shield, CCW, centred on its bounding box. Top edge gently arched."""
    def bez(p0, p1, p2, p3, k):
        return [tuple((1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d
                      for a, b, c, d in zip(p0, p1, p2, p3)) for t in (i / k for i in range(k + 1))]
    top, bot = h / 2, -h / 2
    right = bez((w / 2, top - 0.1 * h), (w / 2, -0.05 * h), (0.32 * w, bot + 0.18 * h), (0, bot), n)
    left = [(-x, y) for x, y in reversed(right)]
    arch = [(-w / 2 + w * i / n, top - 0.1 * h + 0.1 * h * math.sin(math.pi * i / n) ** 0.6) for i in range(n + 1)]
    corner_r = [(w / 2, top - 0.1 * h)]
    return A.dedupe(right + left[1:] + arch[1:-1] + corner_r)


def dome(w, h, depth_x, depth_z, zc=0.0):
    def fn(co):
        u = max(-1.0, min(1.0, co.x / (w / 2)))
        v = max(-1.0, min(1.0, (co.z - zc) / (h / 2)))
        return Vector((co.x, co.y - depth_x * (1 - u * u) - depth_z * (1 - v * v), co.z))
    return fn


def build_hero_shield(col):
    w, h = 0.158, 0.184
    me = A.solid_mesh("HeroShield", [shield_outline(w, h)], 0.011, 0.0042, bevel_res=4, smooth_angle=50)
    me.transform(T((0, 0, h / 2)) @ A.ROT_FRONT)
    A.displace(me, dome(w, h, 0.020, 0.007, zc=h / 2))
    ob = A.mesh_object("HeroShield", me, col, M["glass"], loc=(0.016, 0.040, PED_TOP))
    ob.rotation_euler = (0, 0, math.radians(-8))
    return ob


# ================================================================ LOGO
LOGO_BLADES = [
    [(46.3, 257.5), (46.3, 373.7), (158.9, 444.5), (317.7, 352.8), (205.6, 352.8)],
    [(465.6, 304.9), (354.9, 237.6), (354.9, 351.6), (175.5, 455.5), (256.2, 502.2), (465.6, 378.5)],
    [(191.2, 180.0), (300.0, 180.8), (465.7, 280.3), (465.6, 145.2), (431.1, 124.7), (280.3, 125.2)],
    [(349.4, 65.0), (255.3, 9.8), (47.4, 134.8), (46.6, 232.9), (154.6, 298.3), (154.6, 177.8)],
]
KEY_C, KEY_R = (254.95, 243.6), 32.1
KEY_TRAP = [(240.3, 261.3), (269.4, 261.3), (285.8, 320.9), (223.8, 320.9)]
LOGO_BBOX = (46.3, 9.8, 465.7, 502.2)


def keyhole_outline(n=48):
    cx, cy = KEY_C

    def exit_point(a, b):
        dx, dy = b[0] - a[0], b[1] - a[1]
        fx, fy = a[0] - cx, a[1] - cy
        AA = dx * dx + dy * dy
        B = 2 * (fx * dx + fy * dy)
        C = fx * fx + fy * fy - KEY_R * KEY_R
        t = (-B + math.sqrt(B * B - 4 * AA * C)) / (2 * AA)
        return (a[0] + t * dx, a[1] + t * dy)
    tl, tr, br, bl = KEY_TRAP
    pl, pr = exit_point(tl, bl), exit_point(tr, br)
    a_r = math.atan2(pr[1] - cy, pr[0] - cx)
    a_end = math.atan2(pl[1] - cy, pl[0] - cx) - 2 * math.pi
    pts = [pr] + [(cx + KEY_R * math.cos(a_r + (a_end - a_r) * i / n),
                   cy + KEY_R * math.sin(a_r + (a_end - a_r) * i / n)) for i in range(1, n)]
    return pts + [pl, bl, br]


def build_logo(col, height=0.07):
    """The original logo mark (site/assets/img/logo.svg, traced from the owner's PNG)."""
    x0, y0, x1, y1 = LOGO_BBOX
    s = height / (y1 - y0)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2

    def tr(p):
        return ((p[0] - cx) * s, -(p[1] - cy) * s)
    polys = [A.dedupe([tr(p) for p in blade]) for blade in LOGO_BLADES]
    polys.append(A.dedupe([tr(p) for p in keyhole_outline()]))
    me = A.solid_mesh("Logo", polys, 0.011, 0.0011, bevel_res=2, smooth_angle=40)
    me.transform(A.ROT_FRONT)
    A.box_uv(me, 18)
    return A.mesh_object("Logo", me, col, M["blue"])


# ================================================================ OTP CARDS
CARD_W, CARD_H, CARD_T = 0.104, 0.030, 0.0045


def face_material(name):
    m = A.mat(name, "#FFFFFF", rough=0.5)
    return m


def build_card(col, name, w, h, t, face_mat, parent=None, ring=False):
    me = A.solid_mesh(name, [A.rrect(w, h, min(0.0065, h / 3), seg=8)], t, 0.0011, bevel_res=3)
    me.transform(A.ROT_FRONT)
    card = A.mesh_object(name, me, col, M["frost"], parent=parent)
    fw, fh = w - 0.004, h - 0.004
    face = A.flat_mesh(name + "_Face", A.rrect(fw, fh, min(0.0055, fh / 3), seg=8), y=-t / 2 - 0.0002)
    A.planar_uv(face, axes=(0, 2), bounds=(-fw / 2, fw / 2, -fh / 2, fh / 2))
    A.mesh_object(name + "_Face", face, col, face_mat, parent=card)
    if ring:
        rx = w / 2 - 0.0125
        track = A.torus_mesh(name + "_Ring", 0.0078, 0.0011, seg=48, ring=8)
        A.mesh_object(name + "_Ring", track, col, M["ceramic"], parent=card, loc=(rx, -t / 2 - 0.0013, 0))
        arc = A.torus_mesh(name + "_Arc", 0.0078, 0.00145, seg=64, ring=8)
        A.mesh_object(name + "_Arc", arc, col, A.mat("M_RingArc", A.ROYAL, rough=0.3, emission=A.BLUE_LIGHT,
                                                        emission_strength=0.8),
                      parent=card, loc=(rx, -t / 2 - 0.0016, 0))
    return card


def build_otp_cards(col):
    root = A.empty("OTPCards", col)
    # rows of the real 2FA screenshot (account cards at y = 1100, 1405, 1710 of 2400 px)
    screen_bottom = PH / 2 - SH / 2
    rows = [screen_bottom + (1 - y / 2400) * SH for y in (1100, 1405, 1710)]
    ends = [((0.030, -0.040, 0.118), (6, 0, -9)),
            ((0.046, -0.055, 0.084), (6, 0, -9)),
            ((0.062, -0.070, 0.050), (6, 0, -9))]
    L = 54
    for i in range(3):
        card = build_card(col, f"OTPCard_{i + 1}", CARD_W, CARD_H, CARD_T, face_material(f"M_OTPFace_{i + 1}"),
                          parent=root, ring=True)
        start = (0.0, SCREEN_Y - CARD_T / 2 - 0.0008, rows[i])
        (ex, ey, ez), rot = ends[i]
        f0 = 6 * i
        card.location = (ex, ey, ez)
        card.rotation_euler = [math.radians(a) for a in rot]
        anim(card, "CardSpread", L, [
            (f0, {"loc": start, "rot": (0, 0, 0), "scale": 0.62}),
            (f0 + 14, {"loc": (start[0] + ex * 0.2, start[1] - 0.012, start[2]), "rot": (2, 0, -3), "scale": 0.8}),
            (f0 + 40, {"loc": (ex, ey, ez), "rot": rot, "scale": 1.0}),
        ])
    META["otpCards"] = {"rows": rows, "clip": "CardSpread", "faceSize": [CARD_W - 0.004, CARD_H - 0.004]}
    return root


# ================================================================ VAULT
VR_O, VR_I, V_DEPTH = 0.096, 0.073, 0.046
DOOR_R, DOOR_T = 0.081, 0.022
HINGE = (VR_O + 0.007, -V_DEPTH / 2 - DOOR_T / 2 - 0.001)


def ring_of(me_fn, n, radius, y, mtx_extra=Matrix()):
    parts = []
    for k in range(n):
        a = 2 * math.pi * (k + 0.5) / n
        parts.append((me_fn(), T((radius * math.cos(a), y, radius * math.sin(a))) @ mtx_extra))
    return parts


def build_vault(col):
    root = A.empty("Vault", col)
    ring = A.solid_mesh("Vault_Ring", [A.circle_pts(VR_O, 64), A.circle_pts(VR_I, 64)], V_DEPTH, 0.0045, bevel_res=3)
    ring.transform(A.ROT_FRONT)
    A.box_uv(ring)
    ring_ob = A.mesh_object("Vault_Ring", ring, col, M["ceramic"], parent=root)

    dome_bolt = lambda: A.sphere_mesh("tmp_bolt", 0.0034, 10, 6)  # noqa: E731
    bolts = ring_of(dome_bolt, 16, (VR_O + VR_I) / 2, -V_DEPTH / 2 - 0.0002,
                    Matrix.Diagonal((1, 0.55, 1, 1)))
    A.mesh_object("Vault_RingBolts", A.merge_meshes("Vault_RingBolts", bolts), col, M["silver"], parent=ring_ob)

    lining = A.solid_mesh("Vault_Lining", [A.circle_pts(VR_I + 0.0003, 64), A.circle_pts(VR_I - 0.0035, 64)],
                          V_DEPTH - 0.008, 0.0008, bevel_res=1)
    lining.transform(T((0, 0.002, 0)) @ A.ROT_FRONT)
    A.box_uv(lining)
    A.mesh_object("Vault_Lining", lining, col, M["blue"], parent=ring_ob)
    back = A.cylinder_mesh("Vault_Back", VR_I - 0.002, 0.003, seg=64, axis="Y")
    back.transform(T((0, V_DEPTH / 2 - 0.006, 0)))
    soft = A.mat("M_GlowSoft", "#2A63F0", rough=0.5, emission=A.BLUE_LIGHT, emission_strength=1.4)
    A.mesh_object("Vault_Back", back, col, soft, parent=ring_ob)

    # hinge on the right (+X), so the door swings away from the phone (Reference B)
    hx, hy = HINGE
    barrels, plates = [], []
    for z in (0.044, -0.044):
        barrels.append((A.cylinder_mesh("tmp_barrel", 0.0074, 0.030, seg=20, bevel=0.0012), T((hx, hy, z))))
        p = A.solid_mesh("tmp_plate", [A.rrect(0.022, 0.020, 0.003)], 0.005, 0.001, bevel_res=2)
        plates.append((p, T((VR_O - 0.006, hy + 0.004, z)) @ A.ROT_FRONT))
    A.mesh_object("Vault_Hinges", A.merge_meshes("Vault_Hinges", barrels + plates), col, M["silver"], parent=ring_ob)
    rod = A.cylinder_mesh("Vault_HingeRod", 0.0034, 0.124, seg=20, bevel=0.0008)
    rod.transform(T((hx, hy, 0)))
    A.mesh_object("Vault_HingeRod", rod, col, M["blue"], parent=ring_ob)

    # door, pivoting on the hinge axis
    door_c = Vector((0, -V_DEPTH / 2 - DOOR_T / 2 - 0.001, 0))
    pivot = Vector((hx, hy, 0))
    rim = A.solid_mesh("tmp_rim", [A.circle_pts(DOOR_R, 64), A.circle_pts(DOOR_R - 0.008, 64)], 0.005, 0.0015, bevel_res=2)
    disc = A.solid_mesh("tmp_disc", [A.circle_pts(DOOR_R, 64)], DOOR_T, 0.004, bevel_res=3)
    door_me = A.merge_meshes("Vault_Door", [
        (disc, T(door_c - pivot) @ A.ROT_FRONT),
        (rim, T(door_c - pivot + Vector((0, -DOOR_T / 2 - 0.0015, 0))) @ A.ROT_FRONT),
    ])
    A.box_uv(door_me)
    door = A.mesh_object("Vault_Door", door_me, col, M["ceramic"], parent=ring_ob, loc=pivot)
    dbolts = ring_of(dome_bolt, 12, DOOR_R - 0.004, door_c.y - DOOR_T / 2 - 0.0035, Matrix.Diagonal((1, 0.55, 1, 1)))
    dplates = []
    for z in (0.044, -0.044):
        p = A.solid_mesh("tmp_dplate", [A.rrect(0.030, 0.018, 0.003)], 0.0045, 0.001, bevel_res=2)
        dplates.append((p, T((DOOR_R - 0.004 + 0.011, door_c.y, z)) @ A.ROT_FRONT))
    hw = A.merge_meshes("Vault_DoorHardware", [(m, T(-pivot) @ x) for m, x in dbolts + dplates])
    A.mesh_object("Vault_DoorHardware", hw, col, M["silver"], parent=door)

    # locking bolts on the free (left) edge: they retract before the door swings
    lb = []
    for z in (-0.028, 0.0, 0.028):
        c = A.cylinder_mesh("tmp_lb", 0.0042, 0.024, seg=20, bevel=0.0012, axis="X")
        lb.append((c, T(Vector((-DOOR_R + 0.004, door_c.y, z)) - pivot)))
    lock = A.mesh_object("Vault_LockBolts", A.merge_meshes("Vault_LockBolts", lb), col, M["silver"], parent=door)

    # wheel: hub ring (blue), spokes, knobs and cap (silver); spins on the door axis
    wy = door_c.y - DOOR_T / 2 - 0.006
    spokes = []
    for k in range(4):
        a = math.radians(45 + 90 * k)
        cyl = A.cylinder_mesh("tmp_spoke", 0.0032, 0.050, seg=10, bevel=0.0008)
        spokes.append((cyl, T((0.025 * math.cos(a), 0, 0.025 * math.sin(a))) @ RY(-math.degrees(a) + 90)))
        spokes.append((A.sphere_mesh("tmp_knob", 0.0056, 12, 8), T((0.050 * math.cos(a), 0, 0.050 * math.sin(a)))))
    spokes.append((A.cylinder_mesh("tmp_cap", 0.012, 0.009, seg=28, bevel=0.003, axis="Y"), T((0, -0.002, 0))))
    wheel_me = A.merge_meshes("Vault_Wheel", spokes)
    A.box_uv(wheel_me)
    wheel = A.mesh_object("Vault_Wheel", wheel_me, col, M["silver"], parent=door,
                          loc=(Vector((0, wy, 0)) - pivot))
    hub = A.solid_mesh("Vault_Hub", [A.circle_pts(0.029, 48), A.circle_pts(0.0185, 48)], 0.009, 0.002, bevel_res=2)
    hub.transform(T((0, 0.003, 0)) @ A.ROT_FRONT)
    A.box_uv(hub)
    A.mesh_object("Vault_Hub", hub, col, M["blue"], parent=wheel)

    L = 90
    anim(wheel, "VaultOpen", L, [(0, {"rot": (0, 0, 0)}), (32, {"rot": (0, -270, 0)})])
    lock_rest = lock.location.copy()
    anim(lock, "VaultOpen", L, [(22, {"loc": tuple(lock_rest)}),
                                (38, {"loc": tuple(lock_rest + Vector((0.015, 0, 0)))})])
    anim(door, "VaultOpen", L, [(34, {"rot": (0, 0, 0)}), (88, {"rot": (0, 0, 72)})])
    META["vault"] = {"radius": VR_O, "clip": "VaultOpen", "frontY": -(door_c.y - DOOR_T / 2)}
    return root


def build_category_cards(col):
    """Real item types of the Passwords tab, as glass cards inside the vault."""
    root = A.empty("CategoryCards", col)
    L = 90
    zs = [0.0345, 0.0115, -0.0115, -0.0345]
    for i, z in enumerate(zs):
        card = build_card(col, f"CatCard_{i + 1}", 0.066, 0.0195, 0.0035, face_material(f"M_CatFace_{i + 1}"), parent=root)
        rest = (0.0, -0.004, z)
        end = (-0.006 + 0.004 * i, -0.040 - 0.004 * i, z * 1.08)
        card.location = end
        anim(card, "VaultOpen", L, [(44 + 3 * i, {"loc": rest, "rot": (0, 0, 0)}),
                                    (84 + 2 * i, {"loc": end, "rot": (0, 0, 4 - 2 * i)})])
    META["categoryCards"] = {"labels": ["Login", "Credit Card", "Notes", "Identities"], "clip": "VaultOpen"}
    return root


# ================================================================ SHIELD + FINGERPRINT
SH_W, SH_H = 0.150, 0.178


def build_shield(col):
    root = A.empty("Shield", col)
    outline = shield_outline(SH_W, SH_H, n=60)
    c = (0.0, 0.012)

    def ray(theta):
        d = (math.cos(theta), math.sin(theta))
        best = None
        for i in range(len(outline)):
            p, q = outline[i], outline[(i + 1) % len(outline)]
            ex, ey = q[0] - p[0], q[1] - p[1]
            den = d[0] * ey - d[1] * ex
            if abs(den) < 1e-12:
                continue
            t = ((p[0] - c[0]) * ey - (p[1] - c[1]) * ex) / den
            u = ((p[0] - c[0]) * d[1] - (p[1] - c[1]) * d[0]) / den
            if t > 0 and 0 <= u <= 1 and (best is None or t < best):
                best = t
        return (c[0] + d[0] * best, c[1] + d[1] * best)

    K_IN = 0.60
    bounds = [30, 90, 150, 220, 270, 320, 390]
    mats = ["silver", "blue", "silver", "blue", "silver", "blue"]
    fn = dome(SH_W, SH_H, 0.016, 0.006)
    L = 64
    for k in range(6):
        a0, a1 = math.radians(bounds[k] + 1.4), math.radians(bounds[k + 1] - 1.4)
        n = max(6, int((bounds[k + 1] - bounds[k]) / 3))
        outer = [ray(a0 + (a1 - a0) * i / n) for i in range(n + 1)]
        inner = [(c[0] + K_IN * (x - c[0]), c[1] + K_IN * (y - c[1])) for x, y in reversed(outer)]
        poly = A.dedupe(outer + inner)
        cx = sum(p[0] for p in poly) / len(poly)
        cy = sum(p[1] for p in poly) / len(poly)
        me = A.solid_mesh(f"ShieldSeg_{k + 1}", [poly], 0.012, 0.0022, bevel_res=3, smooth_angle=45)
        me.transform(A.ROT_FRONT)
        A.displace(me, fn)
        me.transform(T((-cx, 0, -cy)))
        A.box_uv(me)
        seg = A.mesh_object(f"ShieldSeg_{k + 1}", me, col, M[mats[k]], parent=root, loc=(cx, 0, cy))
        mid = (a0 + a1) / 2
        d = Vector((math.cos(mid), 0, math.sin(mid)))
        f0 = 4 * k
        side = 1 if k % 2 == 0 else -1
        anim(seg, "ShieldAssemble", L, [
            (f0, {"loc": tuple(Vector((cx, 0, cy)) + d * 0.10 + Vector((0, -0.05 * side, 0))),
                  "rot": (35 * side, 0, 28 * side), "scale": 0.7}),
            (f0 + 34, {"loc": (cx, 0, cy), "rot": (0, 0, 0), "scale": 1.0}),
        ])
    core_pts = [(c[0] + (K_IN - 0.035) * (x - c[0]), c[1] + (K_IN - 0.035) * (y - c[1]))
                for x, y in (ray(math.radians(a)) for a in range(0, 360, 3))]
    core = A.solid_mesh("Shield_Core", [A.dedupe(core_pts)], 0.016, 0.003, bevel_res=3, smooth_angle=45)
    core.transform(A.ROT_FRONT)
    A.displace(core, fn)
    core.transform(T((0, -0.002, -c[1])))
    A.box_uv(core)
    core_ob = A.mesh_object("Shield_Core", core, col, M["ceramic"], parent=root, loc=(0, 0, c[1]))
    anim(core_ob, "ShieldAssemble", L, [(18, {"scale": 0.35}), (58, {"scale": 1.0})])
    # front of the dome at the core's centre: where the fingerprint sits
    META["shield"] = {"width": SH_W, "height": SH_H, "coreCenter": [0, c[1]],
                      "coreFrontZ": 0.016 / 2 + 0.002 + 0.016 + 0.006, "clip": "ShieldAssemble"}
    return root


def build_fingerprint(col):
    root = A.empty("Fingerprint", col)
    paths = []
    for k in range(6):
        rx = 0.0030 + 0.0030 * k
        rz = rx * 1.28
        # open at the bottom; outer ridges broken once, like a real print
        spans = [(-35 + 6 * k, 215 - 4 * k)] if k < 2 else [(-40 + 5 * k, 70 + 9 * k), (82 + 9 * k, 218 - 5 * k)]
        for a0, a1 in spans:
            n = max(8, int((a1 - a0) / 6))
            paths.append([(rx * math.cos(math.radians(a0 + (a1 - a0) * i / n)), 0.0,
                           rz * math.sin(math.radians(a0 + (a1 - a0) * i / n)) - 0.002) for i in range(n + 1)])
    paths.append([(0.0, 0.0, -0.0030), (0.0, 0.0, 0.0010)])
    ridges = A.tube_mesh("Fingerprint_Ridges", paths, 0.00085, res=6)
    rid = A.mesh_object("Fingerprint_Ridges", ridges, col, M["print"], parent=root)
    ring = A.torus_mesh("Fingerprint_Ring", 0.0262, 0.0012, seg=64, ring=8)
    A.box_uv(ring)
    A.mesh_object("Fingerprint_Ring", ring, col, M["blue"], parent=root)
    pulse = A.torus_mesh("Fingerprint_Pulse", 0.0262, 0.0008, seg=64, ring=6)
    pul = A.mesh_object("Fingerprint_Pulse", pulse, col, M["glow"], parent=root)
    L = 40
    anim(pul, "FingerprintPulse", L, [(0, {"scale": 1.0}), (40, {"scale": 1.6})])
    anim(rid, "FingerprintPulse", L, [(0, {"scale": 1.0}), (10, {"scale": 1.05}), (40, {"scale": 1.0})])
    META["fingerprint"] = {"clip": "FingerprintPulse"}
    return root


# ================================================================ PRIVACY ENCLOSURE
EB_W, EB_D, EB_H = 0.132, 0.086, 0.020
EG_W, EG_D, EG_H, EG_C = 0.114, 0.070, 0.210, 0.015


def build_enclosure(col):
    root = A.empty("Enclosure", col)
    base = A.solid_mesh("Enclosure_Base", [A.rrect(EB_W, EB_D, 0.014, seg=8)], EB_H, 0.0045, bevel_res=4)
    base.transform(T((0, 0, EB_H / 2)))
    A.box_uv(base)
    A.mesh_object("Enclosure_Base", base, col, M["ceramic"], parent=root)
    strip = A.solid_mesh("Enclosure_Strip", [A.rrect(0.060, 0.0026, 0.0013, seg=4)], 0.0016, 0.0004, bevel_res=1)
    strip.transform(T((0, -EB_D / 2 - 0.0003, 0.0075)) @ A.ROT_FRONT)
    A.mesh_object("Enclosure_Strip", strip, col, M["glow"], parent=root)

    wall_h = EG_H - EG_C
    walls = []
    EDGE = A.mat("M_GlassEdge", "#A9C9FF", rough=0.12, coat=1.0, emission=A.SKY, emission_strength=0.35)
    # clearer than the hero shield's glass: the phone inside must stay readable
    CLEAR = A.mat("M_GlassClear", "#DCE9FF", rough=0.05, transmission=0.95, ior=1.45, coat=0.3)
    specs = [("Front", EG_W, (0, -EG_D / 2, 0), 0), ("Right", EG_D, (EG_W / 2, 0, 0), 90),
             ("Back", EG_W, (0, EG_D / 2, 0), 180), ("Left", EG_D, (-EG_W / 2, 0, 0), 270)]
    for nm, w, (x, y, _), rz in specs:
        me = A.solid_mesh(f"Enclosure_Wall{nm}", [A.rrect(w, wall_h, 0.0012, seg=2)], 0.0028, 0.0007, bevel_res=1)
        me.transform(RZ(rz) @ T((0, 0, wall_h / 2)) @ A.ROT_FRONT)
        wall = A.mesh_object(f"Enclosure_Wall{nm}", me, col, CLEAR, parent=root, loc=(x, y, EB_H))
        walls.append(wall)
        # bright glass edges (Reference C) so the case reads on a white page
        paths = [[(-w / 2, 0, 0.001), (w / 2, 0, 0.001)], [(-w / 2, 0, wall_h), (w / 2, 0, wall_h)]]
        if nm in ("Front", "Back"):
            paths += [[(-w / 2, 0, 0.001), (-w / 2, 0, wall_h)], [(w / 2, 0, 0.001), (w / 2, 0, wall_h)]]
        edge = A.tube_mesh(f"Enclosure_Wall{nm}_Edges", paths, 0.0011, res=4)
        edge.transform(RZ(rz))
        A.mesh_object(f"Enclosure_Wall{nm}_Edges", edge, col, EDGE, parent=wall)

    # cap: hollow frustum (chamfered top edges, Reference C)
    import bmesh
    bm = bmesh.new()
    w0, d0, w1, d1 = EG_W / 2, EG_D / 2, EG_W / 2 - EG_C, EG_D / 2 - EG_C
    lo = [bm.verts.new(p) for p in ((w0, -d0, 0), (w0, d0, 0), (-w0, d0, 0), (-w0, -d0, 0))]
    hi = [bm.verts.new(p) for p in ((w1, -d1, EG_C), (w1, d1, EG_C), (-w1, d1, EG_C), (-w1, -d1, EG_C))]
    for i in range(4):
        j = (i + 1) % 4
        bm.faces.new((lo[i], lo[j], hi[j], hi[i]))
    bm.faces.new(hi)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    cap_me = bpy.data.meshes.new("Enclosure_Cap")
    bm.to_mesh(cap_me)
    bm.free()
    tmp = bpy.data.objects.new("tmp_cap", cap_me)
    bpy.context.scene.collection.objects.link(tmp)
    sol = tmp.modifiers.new("solid", "SOLIDIFY")
    sol.thickness = 0.0028
    sol.offset = -1
    bev = tmp.modifiers.new("bevel", "BEVEL")
    bev.width = 0.0006
    bev.segments = 2
    bev.limit_method = "ANGLE"
    dg = bpy.context.evaluated_depsgraph_get()
    cap_final = bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    cap_final.name = "Enclosure_Cap"
    bpy.data.objects.remove(tmp)
    A.finish(cap_final, 30)
    cap = A.mesh_object("Enclosure_Cap", cap_final, col, CLEAR, parent=root, loc=(0, 0, EB_H + wall_h))
    lo_c = [(w0, -d0, 0), (w0, d0, 0), (-w0, d0, 0), (-w0, -d0, 0)]
    hi_c = [(w1, -d1, EG_C), (w1, d1, EG_C), (-w1, d1, EG_C), (-w1, -d1, EG_C)]
    cap_paths = [[lo_c[i], hi_c[i]] for i in range(4)] + [[hi_c[i], hi_c[(i + 1) % 4]] for i in range(4)]
    A.mesh_object("Enclosure_Cap_Edges", A.tube_mesh("Enclosure_Cap_Edges", cap_paths, 0.0011, res=4),
                  col, EDGE, parent=cap)

    # connection indicators (Reference B): Wi-Fi and mobile data, crossed out
    badges = []
    for nm, x in (("Wifi", -0.135), ("Cell", 0.135)):
        disc = A.solid_mesh(f"ConnBadge_{nm}", [A.circle_pts(0.023, 64)], 0.005, 0.0016, bevel_res=3)
        disc.transform(A.ROT_FRONT)
        b = A.mesh_object(f"ConnBadge_{nm}", disc, col, M["frost"], parent=root, loc=(x, 0, 0.125))
        fy = -0.0035
        if nm == "Wifi":
            paths = []
            for r in (0.0045, 0.0083, 0.0121):
                paths.append([(r * math.cos(math.radians(a)), fy, r * math.sin(math.radians(a)) - 0.0065)
                              for a in range(45, 136, 9)])
            icon = A.tube_mesh("tmp_wifi", paths, 0.0011)
            dot = A.sphere_mesh("tmp_dot", 0.0015, 12, 8)
            icon = A.merge_meshes(f"ConnBadge_{nm}_Icon", [(icon, Matrix()), (dot, T((0, fy, -0.0064)))])
        else:
            bars = []
            for i, hgt in enumerate((0.0045, 0.0075, 0.0105, 0.0135)):
                bar = A.solid_mesh("tmp_bar", [A.rrect(0.0030, hgt, 0.0008, seg=3)], 0.0016, 0.0004, bevel_res=1)
                bars.append((bar, T((-0.0075 + 0.005 * i, fy, -0.0075 + hgt / 2)) @ A.ROT_FRONT))
            icon = A.merge_meshes(f"ConnBadge_{nm}_Icon", bars)
        slash = A.tube_mesh("tmp_slash", [[(-0.0115, fy - 0.0008, -0.0115), (0.0115, fy - 0.0008, 0.0115)]], 0.0012)
        icon = A.merge_meshes(f"ConnBadge_{nm}_Icon", [(icon, Matrix()), (slash, Matrix())])
        A.mesh_object(f"ConnBadge_{nm}_Icon", icon, col, M["blue"], parent=b)
        badges.append(b)

    L = 80
    # walls rise, the cap seals the case, then the connection badges fade out
    for i, wall in enumerate(walls):
        f0 = 4 * i
        anim(wall, "EnclosureForm", L, [(f0, {"scale": (1, 1, 0.01)}), (f0 + 30, {"scale": (1, 1, 1)})])
    cap_rest = cap.location.copy()
    anim(cap, "EnclosureForm", L, [(32, {"loc": tuple(cap_rest + Vector((0, 0, 0.07))), "scale": 0.86}),
                                   (56, {"loc": tuple(cap_rest), "scale": 1.0})])
    for b in badges:
        rest = b.location.copy()
        out = rest + Vector((0.025 if rest.x > 0 else -0.025, 0, 0))
        anim(b, "EnclosureForm", L, [(60, {"loc": tuple(rest), "scale": 1.0}),
                                     (78, {"loc": tuple(out), "scale": 0.001})])
    META["enclosure"] = {"baseTop": EB_H, "clip": "EnclosureForm"}
    return root


# ================================================================ BACKUP CAPSULE
CAP_R, CAP_H = 0.048, 0.088


def build_capsule(col):
    root = A.empty("BackupCapsule", col)
    body = A.solid_mesh("Capsule_Body", [A.circle_pts(CAP_R, 64)], CAP_H, 0.004, bevel_res=3)
    body.transform(T((0, 0, CAP_H / 2)))
    A.box_uv(body)
    A.mesh_object("Capsule_Body", body, col, M["ceramic"], parent=root)
    bands = []
    for zc in (0.013, 0.077):
        b = A.solid_mesh("tmp_band", [A.circle_pts(CAP_R + 0.0016, 64), A.circle_pts(CAP_R - 0.002, 64)],
                         0.013, 0.0014, bevel_res=2)
        bands.append((b, T((0, 0, zc))))
    bands_me = A.merge_meshes("Capsule_Bands", bands)
    A.box_uv(bands_me)
    A.mesh_object("Capsule_Bands", bands_me, col, M["blue"], parent=root)
    lip = A.solid_mesh("Capsule_Lip", [A.circle_pts(CAP_R - 0.0008, 64), A.circle_pts(CAP_R - 0.009, 64)],
                       0.004, 0.0012, bevel_res=2)
    lip.transform(T((0, 0, CAP_H + 0.001)))
    A.box_uv(lip)
    A.mesh_object("Capsule_Lip", lip, col, M["silver"], parent=root)
    strip = A.solid_mesh("Capsule_Strip", [A.rrect(0.034, 0.0026, 0.0013, seg=4)], 0.0016, 0.0004, bevel_res=1)
    strip.transform(T((0, -CAP_R - 0.0004, 0.027)) @ A.ROT_FRONT)
    A.mesh_object("Capsule_Strip", strip, col, M["glow"], parent=root)

    # padlock emblem (Reference B)
    lock_body = A.solid_mesh("tmp_lockbody", [A.rrect(0.019, 0.015, 0.0032, seg=6)], 0.0034, 0.0009, bevel_res=2)
    shackle = A.torus_mesh("tmp_shackle", 0.0056, 0.0015, seg=40, ring=8, a0=-math.pi / 2, a1=math.pi / 2)
    legs = A.tube_mesh("tmp_legs", [[(-0.0056, 0, 0.0), (-0.0056, 0, 0.006)],
                                    [(0.0056, 0, 0.0), (0.0056, 0, 0.006)]], 0.0015)
    padlock = A.merge_meshes("Capsule_Padlock", [
        (lock_body, T((0, -CAP_R - 0.0004, 0.046)) @ A.ROT_FRONT),
        (shackle, T((0, -CAP_R - 0.0004, 0.0575))),
        (legs, T((0, -CAP_R - 0.0004, 0.0515))),
    ])
    A.box_uv(padlock, 18)
    A.mesh_object("Capsule_Padlock", padlock, col, M["blue"], parent=root)
    hole = A.cylinder_mesh("Capsule_Keyhole", 0.0018, 0.0012, seg=16, axis="Y")
    hole.transform(T((0, -CAP_R - 0.0024, 0.0465)))
    A.mesh_object("Capsule_Keyhole", hole, col, M["lens"], parent=root)

    lid_me = A.solid_mesh("Capsule_Lid", [A.circle_pts(CAP_R + 0.002, 8, a0=math.pi / 8)], 0.016, 0.004, bevel_res=4)
    cap_top = A.solid_mesh("tmp_lidcap", [A.circle_pts(0.021, 48)], 0.005, 0.0015, bevel_res=2)
    A.box_uv(lid_me)
    lid_rest = Vector((0, 0, CAP_H + 0.003 + 0.008))
    lid = A.mesh_object("Capsule_Lid", lid_me, col, M["ceramic"], parent=root, loc=lid_rest)
    cap_top.transform(T((0, 0, 0.0095)))
    A.box_uv(cap_top)
    A.mesh_object("Capsule_LidCap", cap_top, col, M["blue"], parent=lid)
    ring_me = A.torus_mesh("Capsule_Ring", CAP_R - 0.001, 0.0017, seg=64, ring=6)
    ring_me.transform(RX(-90))
    ring_rest = Vector((0, 0, CAP_H + 0.0035))
    ring = A.mesh_object("Capsule_Ring", ring_me, col, M["glow"], parent=root, loc=ring_rest)

    # cipher blocks travel from the phone (to the left) into the capsule
    L = 96
    cube_me = A.solid_mesh("CipherBlock", [A.rrect(0.011, 0.011, 0.0018, seg=4)], 0.011, 0.0016, bevel_res=2)
    path = [Vector((-0.165, -0.012, 0.088)), Vector((-0.10, -0.022, 0.128)),
            Vector((-0.035, -0.012, 0.135)), Vector((0, 0, 0.112)), Vector((0, 0, 0.074))]
    for i in range(6):
        ob = A.mesh_object(f"CipherBlock_{i + 1}", cube_me, col, M["cube"], parent=root, loc=path[-1])
        f0 = 4 + 7 * i
        anim(ob, "BackupSeal", L, [
            (f0, {"loc": tuple(path[0]), "rot": (0, 0, 0), "scale": 0.001}),
            (f0 + 4, {"loc": tuple(path[0] + Vector((0.006, -0.002, 0.004))), "rot": (10, 0, 15), "scale": 1.0}),
            (f0 + 14, {"loc": tuple(path[1]), "rot": (25, 10, 45)}),
            (f0 + 24, {"loc": tuple(path[2]), "rot": (35, 20, 80), "scale": 1.0}),
            (f0 + 30, {"loc": tuple(path[3]), "rot": (40, 25, 100), "scale": 0.8}),
            (f0 + 36, {"loc": tuple(path[4]), "rot": (45, 25, 120), "scale": 0.001}),
        ])
    anim(lid, "BackupSeal", L, [(0, {"loc": tuple(lid_rest + Vector((0, 0, 0.055))), "rot": (0, 0, 0)}),
                                (60, {"loc": tuple(lid_rest + Vector((0, 0, 0.055))), "rot": (0, 0, 0)}),
                                (88, {"loc": tuple(lid_rest), "rot": (0, 0, 45)})])
    anim(ring, "BackupSeal", L, [(0, {"loc": tuple(ring_rest + Vector((0, 0, 0.032))), "scale": 1.08}),
                                 (62, {"loc": tuple(ring_rest + Vector((0, 0, 0.032))), "scale": 1.08}),
                                 (86, {"loc": tuple(ring_rest), "scale": 1.0})])
    META["capsule"] = {"radius": CAP_R, "height": CAP_H, "blockStart": list(path[0]), "clip": "BackupSeal"}
    return root


# ================================================================ BUILD
phone = build_phone(COL["PRODUCT"])
pedestal = build_pedestal(COL["PRODUCT"])
hero_shield = build_hero_shield(COL["PRODUCT"])
logo = build_logo(COL["PRODUCT"])
otp = build_otp_cards(COL["FEATURE_CARDS"])
vault = build_vault(COL["FEATURE_CARDS"])
cats = build_category_cards(COL["FEATURE_CARDS"])
shield = build_shield(COL["SECURITY"])
fprint = build_fingerprint(COL["SECURITY"])
enclosure = build_enclosure(COL["SECURITY"])
capsule = build_capsule(COL["BACKUP"])

# PhoneReveal: phone and glass shield rise out of the pedestal (runtime clips them at the
# pedestal top), with a short settling spin.
phone.location = (0, 0, PED_TOP)
anim(phone, "PhoneReveal", 56, [
    (0, {"loc": (0, 0, PED_TOP - 0.15), "rot": (0, 0, -38)}),
    (42, {"loc": (0, 0, PED_TOP + 0.004), "rot": (0, 0, 3)}),
    (56, {"loc": (0, 0, PED_TOP), "rot": (0, 0, 0)}),
])
hs_rest = hero_shield.location.copy()
anim(hero_shield, "PhoneReveal", 56, [
    (8, {"loc": tuple(hs_rest - Vector((0, 0, 0.2))), "rot": (0, 0, 12), "scale": 0.9}),
    (52, {"loc": tuple(hs_rest), "rot": (0, 0, -8), "scale": 1.0}),
])

# FinalReveal: three slots (runtime puts a phone with a real screen in each)
slots = {}
for nm, end in (("L", ((-0.104, 0.034, 0.0), (0, 0, 17))),
                ("C", ((0.0, -0.012, PED_TOP), (0, 0, 0))),
                ("R", ((0.104, 0.034, 0.0), (0, 0, -17)))):
    s = A.empty(f"FinalSlot_{nm}", COL["ANIMATION"], loc=end[0])
    s.rotation_euler = [math.radians(a) for a in end[1]]
    anim(s, "FinalReveal", 54, [(0, {"loc": (0, 0.01, PED_TOP), "rot": (0, 0, 0), "scale": 0.92}),
                                (48 if nm != "C" else 30, {"loc": end[0], "rot": end[1], "scale": 1.0})])
    slots[nm] = s

META["clips"] = {"PhoneReveal": 56, "CardSpread": 54, "VaultOpen": 90, "EnclosureForm": 80,
                 "ShieldAssemble": 64, "FingerprintPulse": 40, "BackupSeal": 96, "FinalReveal": 54}
META["fps"] = A.FPS
META["units"] = "metres; glTF Y-up; models face +Z"

export_set("phone", phone, pedestal, hero_shield, *slots.values())
export_set("logo", logo)
export_set("otp-cards", otp)
export_set("vault", vault)
export_set("category-cards", cats)
export_set("shield", shield)
export_set("fingerprint", fprint)
export_set("enclosure", enclosure)
export_set("backup-capsule", capsule)

# EXPORT collection: one child collection per GLB, linking the same objects
for name, objs in EXPORTS.items():
    c = A.collection("EXPORT_" + name, COL["EXPORT"])
    for ob in objs:
        if ob.name not in c.objects:
            c.objects.link(ob)

# Studio lights live in the master file too, for look development and the posters
A.studio(COL["LIGHTING"])
A.world_gradient(scn)

# Evaluate every clip at its end, so exported rest poses are the assembled state
scn.frame_set(400)


def tri_count(objs):
    dg = bpy.context.evaluated_depsgraph_get()
    total = 0
    for ob in objs:
        if ob.type == "MESH":
            me = ob.evaluated_get(dg).data
            total += sum(len(p.vertices) - 2 for p in me.polygons)
    return total


def export(name, objs):
    os.makedirs(A.EXPORT_DIR, exist_ok=True)
    bpy.ops.object.select_all(action="DESELECT")
    for ob in objs:
        ob.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    path = os.path.join(A.EXPORT_DIR, name + ".glb")
    bpy.ops.export_scene.gltf(
        filepath=path, export_format="GLB", use_selection=True,
        export_yup=True, export_apply=False, export_materials="EXPORT",
        export_image_format="WEBP", export_image_quality=88,
        export_animations=True, export_animation_mode="NLA_TRACKS",
        export_anim_slide_to_zero=True, export_force_sampling=True,
        export_optimize_animation_size=True, export_cameras=False, export_lights=False,
        export_extras=False, export_normals=True, export_tangents=False)
    return path


if not NO_EXPORT:
    report = {}
    for name, objs in EXPORTS.items():
        p = export(name, objs)
        report[name] = {"triangles": tri_count(objs), "bytes": os.path.getsize(p)}
        print(f"EXPORTED {name}.glb  tris={report[name]['triangles']}  bytes={report[name]['bytes']}")
    META["exports"] = report
    with open(os.path.join(A.EXPORT_DIR, "asset-meta.json"), "w") as f:
        json.dump(META, f, indent=2)

bpy.ops.wm.save_as_mainfile(filepath=os.path.join(A.HERE, "Authenticator_Master.blend"), compress=True)
print("SAVED", os.path.join(A.HERE, "Authenticator_Master.blend"))
