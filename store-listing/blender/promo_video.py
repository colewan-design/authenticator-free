"""
YouTube promo video for Salidumay Authenticator, built and rendered in Blender (Cycles).
1920 x 1080, 30 fps, 33 s (990 frames). Reuses the building blocks of feature_graphic.py.

Storyboard (frames):
    1-120    logo blades swirl together, name and tagline
  138-288    2FA codes: live countdown rings, one code expires (red) and refreshes, copy toast
  306-456    add accounts: QR scan becomes a new account card
  474-624    password vault: item cards, the generator cycles to a strong password
  642-792    private by design: a padlock snaps shut, feature list
  810-990    end card: logo, name, website
Between beats the camera whip-pans (motion blur) to the next set.

Render the frames, then build the soundtrack and encode (see store-listing/video/README.md):

  blender -b --factory-startup -P store-listing/blender/promo_video.py -- [options]

Options (after "--"):
  --preview          480 x 270, 16 samples: a quick motion check
  --still F[,F...]   render only these frames to store-listing/video/still-F.png
  --frames A-B       render only frames A..B
  --samples N        Cycles samples (default 64)
  --out DIR          folder for the PNG frames (default store-listing/video/frames)
  --resume           skip frames that already exist in --out
  --save             save store-listing/video/promo.blend
"""
import bpy
import bmesh
import math
import os
import random
import sys
from mathutils import Vector
from bpy_extras import anim_utils

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import feature_graphic as fg  # noqa: E402
from feature_graphic import (  # noqa: E402
    emit_mat, pbr_mat, rrect, circle_pts, solid, flat, arc, text, width_of, rot,
    logo_polys, keyhole_icon, check_icon, copy_icon, edit_icon, code_card, chip,
    LIGHT_UI, POPPINS_CAP, LOGO_BLUE, ACTION_BLUE, SOFT, SOFT_STRONG, PAGE, NAVY,
    DARK_TEXT, TEXT, MUTED, ORANGE, WHITE,
)

# ---------------------------------------------------------------- settings
FPS = 30
RES = (1920, 1080)
fg.W_PX, fg.H_PX = RES
fg.FRAME_W, fg.FRAME_H = RES[0] / 100.0, RES[1] / 100.0   # 1 unit = 100 px
fg.AO_SAMPLES = int(fg.arg("--ao", "2"))   # path samples average the AO out anyway
FRAME_END = 990
SX = [0, 26, 52, 78, 104, 130]                            # x of each beat's set
SCENES = [(1, 120), (138, 288), (306, 456), (474, 624), (642, 792), (810, 990)]
GREEN = "#22B07D"
RED = "#E5373D"          # WarningRed, the app's colour for the last 5 seconds
PURPLE = "#7B61FF"
INVERSE = "#1C2638"      # inverseSurface (snackbar)

argv = fg.argv
PREVIEW = "--preview" in argv
STILLS = [int(v) for v in fg.arg("--still").split(",")] if fg.arg("--still") else None
FRAMES = fg.arg("--frames")
SAMPLES = int(fg.arg("--samples", "16" if PREVIEW else "64"))
VIDEO_DIR = os.path.join(fg.OUT_DIR, "video")
OUT = fg.arg("--out", os.path.join(VIDEO_DIR, "frames"))
RESUME = "--resume" in argv
SAVE = "--save" in argv

M = {}   # shared materials, filled in main()


# ---------------------------------------------------------------- animation helpers
def _fcurves(idb):
    ad = idb.animation_data
    if not ad or not ad.action:
        return []
    cb = anim_utils.action_get_channelbag_for_slot(ad.action, ad.action_slot)
    return cb.fcurves if cb else []


def _set_interp(idb, path, frame, interp, ease=None, index=-1):
    for fc in _fcurves(idb):
        if fc.data_path == path and (index < 0 or fc.array_index == index):
            for kp in fc.keyframe_points:
                if abs(kp.co.x - frame) < 0.01:
                    kp.interpolation = interp
                    if ease:
                        kp.easing = ease


def key(idb, path, frame, value=None, index=-1, interp=None, ease=None):
    if value is not None:
        if index >= 0:
            getattr(idb, path)[index] = value
        else:
            setattr(idb, path, value)
    idb.keyframe_insert(path, index=index, frame=frame)
    if interp:
        _set_interp(idb, path, frame, interp, ease, index)


def tween(idb, path, f0, v0, f1, v1, interp="BEZIER", ease="AUTO", index=-1):
    """Animate path from v0 at f0 to v1 at f1 (the segment's easing lives on the f0 key)."""
    key(idb, path, f0, v0, index)
    key(idb, path, f1, v1, index)
    _set_interp(idb, path, f0, interp, ease, index)


def tree(ob):
    return [ob] + list(ob.children_recursive)


def fade(ob, f0, f1, a0=0.0, a1=1.0, recursive=True):
    for o in tree(ob) if recursive else [ob]:
        tween(o, "color", f0, a0, f1, a1, index=3)


def show_between(ob, fa, fb=None):
    """In the render from frame fa up to (not including) fb, removed otherwise; hard cuts.
    Uses hide_render rather than alpha: stacked alternatives (codes, seconds, passwords)
    share one depth, and a transparent copy there would punch holes in the visible one."""
    for o in tree(ob):
        key(o, "hide_render", min(0, fa - 1), True)
        key(o, "hide_render", fa, False)
        if fb is not None:
            key(o, "hide_render", fb, True)


def reveal(ob, f, dur=16, dy=0.45):
    """Flat things (type, flat pills): slide up and fade in."""
    x, y, z = ob.location
    tween(ob, "location", f, (x, y - dy, z), f + dur, (x, y, z), "EXPO", "EASE_OUT")
    fade(ob, f, f + int(dur * 0.7))


def pop(ob, f, dur=18, interp="BACK"):
    """3D things: scale up from nothing (a faded-out solid would still cast its AO shadow)."""
    s = tuple(ob.scale)
    tween(ob, "scale", f, (0.001, 0.001, 0.001), f + dur, s, interp, "EASE_OUT")


def fly_in(ob, f, dur, offset, rot_from=None, interp="EXPO"):
    loc = Vector(ob.location)
    tween(ob, "location", f, tuple(loc + Vector(offset)), f + dur, tuple(loc), interp, "EASE_OUT")
    if rot_from is not None:
        r = tuple(ob.rotation_euler)
        tween(ob, "rotation_euler", f, rot_from, f + dur, r, interp, "EASE_OUT")


def at(si, x, y, z=0.0):
    return (SX[si] + x, y, z)


def empty(name, loc, parent=None):
    ob = fg.link(bpy.data.objects.new(name, None))
    ob.parent = parent
    ob.location = loc
    return ob


# ---------------------------------------------------------------- type helpers
def eyebrow(name, label, x0, y, f):
    t = text(f"{name} text", label, "semibold", 0.19, ACTION_BLUE, (0, 0, 0), spacing=1.25)
    tw = width_of(t)
    h, w = 0.44, tw + 0.5
    pill = flat(name, rrect(w, h, h / 2, 12), emit_mat(WHITE), loc=(x0 + w / 2, y, 0.01))
    t.parent = pill
    t.location = (-tw / 2, -0.19 * POPPINS_CAP / 2, 0.002)
    reveal(pill, f)
    return pill


def headline(si, yE, label, l1, l2, subs, f, x0=-8.2, S=0.84, s_sub=0.3):
    """Eyebrow pill, two-line headline (navy / blue) and sub lines. Returns the next baseline."""
    X = SX[si] + x0
    eyebrow(f"S{si} eyebrow", label, X, yE, f)
    y1 = yE - 1.05
    y2 = y1 - S * 1.13
    reveal(text(f"S{si} line 1", l1, "bold", S, NAVY, (X, y1, 0.01)), f + 5)
    reveal(text(f"S{si} line 2", l2, "bold", S, ACTION_BLUE, (X, y2, 0.01)), f + 10)
    y = y2 - 0.86
    for i, s in enumerate(subs):
        reveal(text(f"S{si} sub {i}", s, "medium", s_sub, TEXT, (X, y, 0.01)), f + 17 + 4 * i)
        y -= s_sub * 1.55
    return y


def two_tone(name, parts, size, cx, y, weight="bold"):
    obs = [text(f"{name} {i}", s, weight, size, c, (0, 0, 0.01)) for i, (s, c) in enumerate(parts)]
    ws = [width_of(o) for o in obs]
    gap = size * 0.28
    x = cx - (sum(ws) + gap * (len(ws) - 1)) / 2
    for o, w in zip(obs, ws):
        o.location = (x, y, 0.01)
        x += w + gap
    return obs


def chip_row(si, labels, x0, y, f, scale=1.35, gap=0.18, step=5):
    cx = SX[si] + x0
    for i, label in enumerate(labels):
        pill, w = chip(f"S{si} chip {i}", label, 0.0, y, M["pill"])
        pill.scale = (scale, scale, scale)
        pill.location.x = cx + w * scale / 2
        cx += w * scale + gap
        pop(pill, f + step * i, 16)


# ---------------------------------------------------------------- props
def logo_rig(name, loc, height, depth=0.34, bevel=0.045):
    """The logo as separate solids (four blades + keyhole) under one empty."""
    rig = empty(name, loc)
    blades, keyp, _ = logo_polys(height)
    obs = []
    for i, poly in enumerate(blades):
        ob = solid(f"{name} blade {i}", [poly], depth, bevel, M["logo"])
        ob.parent = rig
        obs.append(ob)
    cx = sum(p[0] for p in keyp) / len(keyp)
    cy = sum(p[1] for p in keyp) / len(keyp)
    kob = solid(f"{name} keyhole", [[(x - cx, y - cy) for x, y in keyp]], depth, bevel, M["logo"])
    kob.parent = rig
    kob.location = (cx, cy, 0)
    return rig, obs, kob


def assemble_logo(blades, keyhole, f, stagger=5, dur=28, dist=7.0, grow=10, lift=1.5):
    """Blades swirl in from outside, then the keyhole pops. Each blade grows from nothing as
    it sets off: left at full size, the later blades waited frozen in their start poses,
    in view during the whip-pan onto the end card, and some of those poses dipped into the
    backdrop. lift raises the start of the flight above the backdrop; BACK overshoots by
    about a tenth of it below the rest pose at the end, so keep it as small as will clear."""
    for i, ob in enumerate(blades):
        pts = [v.co for v in ob.data.vertices]
        c = sum(pts, Vector()) / len(pts)
        d = Vector((c.x, c.y, 0)).normalized()
        sign = 1 if i % 2 == 0 else -1
        fs = f + stagger * i
        fly_in(ob, fs, dur, tuple(d * dist + Vector((0, 0, lift))),
               rot_from=rot(50 * sign, -40 * sign, 110 * sign), interp="BACK")
        tween(ob, "scale", fs, (0.001, 0.001, 0.001), fs + grow, tuple(ob.scale), "EXPO",
              "EASE_OUT")
    pop(keyhole, f + stagger * len(blades) + 12, 18)


def ring_curve(name, r_mid, thick, color, parent, loc):
    """Countdown arc: starts at 12 o'clock and runs clockwise; animate cu.bevel_factor_end."""
    cu = bpy.data.curves.new(name, "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = thick / 2
    cu.bevel_resolution = 2
    cu.use_fill_caps = True
    cu.bevel_factor_mapping_start = "SPLINE"
    cu.bevel_factor_mapping_end = "SPLINE"
    n = 120
    sp = cu.splines.new("POLY")
    sp.points.add(n)
    for i in range(n + 1):
        a = math.radians(90 - 360 * i / n)
        sp.points[i].co = (r_mid * math.cos(a), r_mid * math.sin(a), 0.0, 1.0)
    ob = fg.link(bpy.data.objects.new(name, cu))
    ob.data.materials.append(emit_mat(color))
    ob.parent = parent
    ob.location = loc
    ob.visible_shadow = False
    return ob


def card_shell(name, w, h, depth, loc, rotation, scale, mat=None, r=0.2):
    card = solid(name, [rrect(w, h, r)], depth, 0.04, mat or M["card"])
    card.location = loc
    card.rotation_euler = rotation
    card.scale = (scale, scale, scale)
    return card, depth / 2 + 0.003


def _groups(states, keyfn):
    out = []
    for s in states:
        k = keyfn(s)
        if out and out[-1]["key"] == k:
            out[-1]["fb"] = s["f"] + 1
            out[-1]["last"] = s
        else:
            out.append({"key": k, "fa": s["f"], "fb": s["f"] + 1, "first": s, "last": s})
    return out


def live_code_card(name, loc, rotation, scale, issuer, initial, avatar, codes, r0, f0, f1):
    """AccountCard with a running TOTP clock: r0 seconds remain at frame f0. The ring and
    the seconds count down in real time; in the last 5 s ring, seconds and code turn red;
    at 0 the next code appears. States are computed for f0..f1, the last one then holds."""
    card, z = card_shell(name, 2.62, 1.08, 0.12, loc, rotation, scale)
    row1 = 0.23
    flat(f"{name} avatar", circle_pts(0.17), emit_mat(avatar), card, (-1.02, row1, z))
    text(f"{name} initial", initial, "semibold", 0.15, WHITE,
         (-1.02, row1 - 0.15 * POPPINS_CAP / 2, z + 0.002), align_x="CENTER", parent=card)
    text(f"{name} issuer", issuer, "semibold", 0.155, DARK_TEXT,
         (-0.76, row1 - 0.155 * POPPINS_CAP / 2, z), parent=card)
    rc = (1.0, row1)
    arc(f"{name} ring track", 0.15, 0.185, 0, 360, emit_mat(SOFT_STRONG), card,
        (rc[0], rc[1], z), caps=False)
    for i, x in enumerate((0.62, 1.0)):
        flat(f"{name} action {i}", rrect(0.3, 0.3, 0.08, 6), emit_mat(SOFT), card, (x, -0.25, z))
    copy_icon(f"{name} copy", 0.17, ACTION_BLUE, SOFT, card, (0.62, -0.25, z + 0.001))
    edit_icon(f"{name} edit", 0.17, ACTION_BLUE, card, (1.0, -0.25, z + 0.001))

    states = []
    for f in range(f0, f1 + 1):
        rem = r0 - (f - f0) / FPS
        period = 0
        while rem <= 1e-6:
            rem += 30.0
            period += 1
        states.append({"f": f, "rem": rem, "period": period, "warn": rem <= 5.0})

    code_groups = _groups(states, lambda s: (s["period"], s["warn"]))
    for gi, g in enumerate(code_groups):
        period, warn = g["key"]
        last = gi == len(code_groups) - 1
        col = RED if warn else DARK_TEXT
        t = text(f"{name} code {period}{'w' if warn else ''}", codes[period % len(codes)],
                 "semibold", 0.36, col, (-1.19, -0.37, z), parent=card, spacing=1.18)
        show_between(t, g["fa"], None if last else g["fb"])
        ring = ring_curve(f"{name} ring {period}{'w' if warn else ''}", 0.1675, 0.035,
                          RED if warn else ACTION_BLUE, card, (rc[0], rc[1], z + 0.02))
        key(ring.data, "bevel_factor_end", g["fa"], g["first"]["rem"] / 30.0, interp="LINEAR")
        key(ring.data, "bevel_factor_end", g["fb"] - 1, g["last"]["rem"] / 30.0, interp="LINEAR")
        show_between(ring, g["fa"], None if last else g["fb"])

    sec_groups = _groups(states, lambda s: (math.ceil(s["rem"] - 1e-6), s["warn"]))
    for i, g in enumerate(sec_groups):
        sec, warn = g["key"]
        t = text(f"{name} sec {i}", str(sec), "semibold", 0.115, RED if warn else DARK_TEXT,
                 (rc[0], rc[1] - 0.115 * POPPINS_CAP / 2, z + 0.04), align_x="CENTER", parent=card)
        show_between(t, g["fa"], None if i == len(sec_groups) - 1 else g["fb"])
    return card


def glyph(kind, size, color, parent, loc):
    """Tiny white icons drawn inside avatar circles."""
    x, y, z = loc
    if kind == "keyhole":
        keyhole_icon(f"{parent.name} keyhole", size, emit_mat(color), parent, loc)
    elif kind == "card":
        flat(f"{parent.name} card", rrect(size * 1.3, size * 0.9, size * 0.14, 4), emit_mat(color),
             parent, loc)
        flat(f"{parent.name} stripe", [(-size * 0.65, 0), (size * 0.65, 0),
                                        (size * 0.65, size * 0.16), (-size * 0.65, size * 0.16)],
             emit_mat(ACTION_BLUE), parent, (x, y + size * 0.12, z + 0.001))


def item_card(name, loc, rotation, scale, title, icon, icon_color, digits=None):
    """Password-vault item row: icon, title, masked secret."""
    card, z = card_shell(name, 2.6, 0.95, 0.11, loc, rotation, scale, r=0.2)
    flat(f"{name} icon", circle_pts(0.22), emit_mat(icon_color), card, (-0.92, 0.0, z))
    glyph(icon, 0.22, WHITE, card, (-0.92, 0.0, z + 0.002))
    text(f"{name} title", title, "semibold", 0.16, DARK_TEXT, (-0.58, 0.06, z), parent=card)
    n = 4 if digits else 10
    for i in range(n):
        flat(f"{name} dot {i}", circle_pts(0.032, 24), emit_mat(DARK_TEXT), card,
             (-0.545 + i * 0.1, -0.15, z))
    if digits:
        text(f"{name} digits", digits, "semibold", 0.14, DARK_TEXT,
             (-0.545 + n * 0.1 + 0.02, -0.15 - 0.14 * POPPINS_CAP / 2, z), parent=card)
    return card


def qr_matrix(n=25, seed=11):
    """A fictional QR-style pattern (finder, timing and alignment marks over random data)."""
    rnd = random.Random(seed)
    m = [[rnd.random() < 0.5 for _ in range(n)] for _ in range(n)]

    def finder(r0, c0):
        for r in range(-1, 8):
            for c in range(-1, 8):
                rr, cc = r0 + r, c0 + c
                if 0 <= rr < n and 0 <= cc < n:
                    if r in (-1, 7) or c in (-1, 7):
                        v = False
                    elif r in (0, 6) or c in (0, 6) or (2 <= r <= 4 and 2 <= c <= 4):
                        v = True
                    else:
                        v = False
                    m[rr][cc] = v

    finder(0, 0)
    finder(0, n - 7)
    finder(n - 7, 0)
    for i in range(8, n - 8):
        m[6][i] = m[i][6] = i % 2 == 0
    a = n - 9
    for r in range(-2, 3):
        for c in range(-2, 3):
            m[a + r][a + c] = max(abs(r), abs(c)) != 1
    return m


def qr_mesh(name, size, mat, parent, loc):
    m = qr_matrix()
    n = len(m)
    ms = size / n
    me = bpy.data.meshes.new(name)
    bm = bmesh.new()
    for r in range(n):
        for c in range(n):
            if m[r][c]:
                x0 = -size / 2 + c * ms
                y0 = size / 2 - (r + 1) * ms
                vs = [bm.verts.new(v) for v in ((x0, y0, 0), (x0 + ms, y0, 0),
                                                 (x0 + ms, y0 + ms, 0), (x0, y0 + ms, 0))]
                bm.faces.new(vs)
    bm.to_mesh(me)
    bm.free()
    ob = fg.link(bpy.data.objects.new(name, me))
    ob.data.materials.append(mat)
    ob.parent = parent
    ob.location = loc
    ob.visible_shadow = False
    return ob


def glow_mat(hexstr, peak):
    """Soft band: opacity peaks along the middle (Generated Y = 0.5) and falls to 0 at the edges."""
    m = bpy.data.materials.new(f"Glow {hexstr}")
    nt = fg.new_nodes(m)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    tc = nt.nodes.new("ShaderNodeTexCoord")
    sep = nt.nodes.new("ShaderNodeSeparateXYZ")
    nt.links.new(tc.outputs["Generated"], sep.inputs[0])
    d = fg.math_node(nt, "SUBTRACT", sep.outputs["Y"], 0.5)
    d = fg.math_node(nt, "ABSOLUTE", d)
    d = fg.math_node(nt, "MULTIPLY", d, 2.0)
    a = fg.math_node(nt, "SUBTRACT", 1.0, d, clamp=True)
    a = fg.math_node(nt, "POWER", a, 2.0)
    a = fg.math_node(nt, "MULTIPLY", a, peak)
    info = nt.nodes.new("ShaderNodeObjectInfo")
    a = fg.math_node(nt, "MULTIPLY", a, info.outputs["Alpha"])
    e = nt.nodes.new("ShaderNodeEmission")
    e.inputs["Color"].default_value = fg.rgba(hexstr)
    t = nt.nodes.new("ShaderNodeBsdfTransparent")
    mx = nt.nodes.new("ShaderNodeMixShader")
    nt.links.new(a, mx.inputs[0])
    nt.links.new(t.outputs[0], mx.inputs[1])
    nt.links.new(e.outputs[0], mx.inputs[2])
    nt.links.new(mx.outputs[0], out.inputs["Surface"])
    return m


def bar_from_left(name, length, thick, mat, parent, loc):
    """Rounded bar whose origin is its left end, so scale.x grows it to the right."""
    pts = [(x + length / 2, y) for x, y in rrect(length, thick, thick / 2, 6)]
    return flat(name, pts, mat, parent, loc)


# ---------------------------------------------------------------- beats
def beat_logo():
    si, (f0, f1) = 0, SCENES[0]
    rig, blades, keyhole = logo_rig("Intro logo", at(si, 0, 1.05, 0.8), 5.0)
    tween(rig, "rotation_euler", f0, rot(-10, -28, 0), f1, rot(-8, 14, 0), "SINE", "EASE_OUT")
    assemble_logo(blades, keyhole, f0 + 7, lift=2.5)   # at 1.5 blade 3 dips into the backdrop
    for o in two_tone("Intro title", [("Salidumay", NAVY), ("Authenticator", ACTION_BLUE)],
                      0.74, SX[si], -2.75):
        reveal(o, f0 + 62)
    reveal(text("Intro tagline", "2FA codes and passwords. Offline. Encrypted.", "medium", 0.3,
                TEXT, (SX[si], -3.6, 0.01), align_x="CENTER"), f0 + 74)
    # a light sweep across the glossy logo once it has assembled
    li = bpy.data.lights.new("Glint", "AREA")
    li.shape = "RECTANGLE"
    li.size, li.size_y = 0.6, 16.0
    glint = fg.link(bpy.data.objects.new("Glint", li))
    glint.location = at(si, -9.0, 1.0, 14.0)
    glint.rotation_euler = rot(0, 0, 12)
    try:
        glint.visible_camera = False
    except AttributeError:
        pass
    tween(glint, "location", f0 + 56, at(si, -9.0, 1.0, 14.0), f0 + 92, at(si, 9.0, 1.0, 14.0),
          "SINE", "EASE_IN_OUT")
    key(li, "energy", f0 + 55, 0.0)
    key(li, "energy", f0 + 60, 650.0)
    key(li, "energy", f0 + 88, 650.0)
    key(li, "energy", f0 + 94, 0.0)


def beat_codes():
    si, (f0, f1) = 1, SCENES[1]
    headline(si, 1.65, "TWO-FACTOR CODES", "Your 2FA codes,", "always offline.",
             ["Time and counter codes for any service", "that supports authenticator apps."],
             f0 + 10)
    specs = [
        ("Work email", "W", ACTION_BLUE, ["318407", "582146"], 3.4, 2.05),
        ("Cloud storage", "C", ORANGE, ["904173", "117560"], 17.6, 0.0),
        # first code must leave room for the copy button: "265830" is the widest digit run
        # and touched it (gap 0.06 vs ~0.15 for the others); it never shows in this beat now
        ("Game account", "G", GREEN, ["731904", "265830"], 26.2, -2.05),
    ]
    cards = []
    for i, (issuer, ini, col, codes, r0, y) in enumerate(specs):
        c = live_code_card(f"Code card {i}", at(si, 4.4, y, 1.3 + 0.15 * (i == 1)),
                           rot(-5, 14, 0), 1.42, issuer, ini, col, codes, r0, f0, f1 + 12)
        fly_in(c, f0 + 8 + 6 * i, 24, (9.0, 0.0, 0.0), rot_from=rot(-5, 70, 0))
        cards.append(c)
    # tap to copy: ripple on the first card, then the snackbar
    rip = flat("Copy ripple", circle_pts(1.0, 64), emit_mat(ACTION_BLUE, alpha=0.22), cards[0],
               (-0.55, -0.25, 0.07))
    tween(rip, "scale", f0 + 112, (0.05, 0.05, 1), f0 + 130, (0.9, 0.9, 1), "EXPO", "EASE_OUT")
    show_between(rip, f0 + 112, f0 + 133)
    fade(rip, f0 + 118, f0 + 132, 1.0, 0.0)
    lbl = text("Toast text", "Copied  ·  clears in 30 s", "medium", 0.2, WHITE, (0, 0, 0))
    tw = width_of(lbl)
    toast = solid("Toast", [rrect(tw + 0.8, 0.62, 0.31, 16)], 0.08, 0.025, M["toast"])
    toast.location = at(si, 4.4, -3.75, 0.5)
    lbl.parent = toast
    lbl.location = (-tw / 2, -0.2 * POPPINS_CAP / 2, 0.045)
    pop(toast, f0 + 118, 16)


def beat_add():
    si, (f0, f1) = 2, SCENES[2]
    y = headline(si, 2.25, "ADD ACCOUNTS", "Add accounts", "in seconds.",
                 ["Scan a QR code, pick a screenshot", "from your gallery, or type the key."],
                 f0 + 10)
    chip_row(si, ["Scan QR code", "Screenshot", "Setup key"], -8.2, y - 0.25, f0 + 32)

    qr, z = card_shell("QR card", 4.0, 4.0, 0.16, at(si, 4.4, 0.0, 1.2), rot(-5, 12, 0), 1.0,
                       r=0.32)
    pop(qr, f0 + 6, 20)
    qr_mesh("QR modules", 3.0, emit_mat(DARK_TEXT), qr, (0, 0, z))
    brackets = empty("QR brackets", (0, 0, z + 0.004), qr)
    L, T, e = 0.55, 0.09, 1.78
    for sx in (-1, 1):
        for sy in (-1, 1):
            flat(f"Bracket h{sx}{sy}", rrect(L, T, T / 2, 4), emit_mat(ACTION_BLUE), brackets,
                 (sx * (e - L / 2 + T / 2), sy * e, 0))
            flat(f"Bracket v{sx}{sy}", rrect(T, L, T / 2, 4), emit_mat(ACTION_BLUE), brackets,
                 (sx * e, sy * (e - L / 2 + T / 2), 0))
    tween(brackets, "scale", f0 + 18, (1.12, 1.12, 1), f0 + 32, (1, 1, 1), "BACK", "EASE_OUT")
    scanner = empty("Scanner", (0, 1.55, z + 0.008), qr)
    flat("Scan line", rrect(3.5, 0.05, 0.025, 4), emit_mat(ACTION_BLUE), scanner, (0, 0, 0.001))
    flat("Scan glow", [(-1.75, -0.35), (1.75, -0.35), (1.75, 0.35), (-1.75, 0.35)],
         glow_mat(ACTION_BLUE, 0.45), scanner, (0, 0, 0))
    fade(scanner, f0 + 20, f0 + 24)
    tween(scanner, "location", f0 + 24, (0, 1.55, z + 0.008), f0 + 46, (0, -1.55, z + 0.008),
          "SINE", "EASE_IN_OUT")
    tween(scanner, "location", f0 + 46, (0, -1.55, z + 0.008), f0 + 68, (0, 1.55, z + 0.008),
          "SINE", "EASE_IN_OUT")
    fade(scanner, f0 + 68, f0 + 72, 1.0, 0.0)
    # success: the QR card collapses into a new account card with a green check
    tween(qr, "scale", f0 + 74, (1, 1, 1), f0 + 86, (0.001, 0.001, 0.001), "EXPO", "EASE_IN")
    th = dict(LIGHT_UI, avatar=PURPLE)
    new = code_card("New account", at(si, 4.4, 0.0, 1.5), rot(-5, 12, 0), M["card"], scale=1.55,
                    issuer="Online store", initial="O", code="640275", seconds="29",
                    progress=0.97, theme=th)
    pop(new, f0 + 80, 20)
    badge = solid("Added badge", [circle_pts(0.25)], 0.1, 0.03, M["green"])
    badge.parent = new
    badge.location = (1.36, 0.58, 0.12)
    check_icon("Added check", 0.3, emit_mat(WHITE), badge, (0, 0, 0.053))
    pop(badge, f0 + 94, 16)


def beat_vault():
    si, (f0, f1) = 3, SCENES[3]
    headline(si, 1.65, "PASSWORD VAULT", "Every password,", "encrypted.",
             ["Logins, cards, notes and identities,", "with a built-in password generator."],
             f0 + 10)
    a = item_card("Item login", at(si, 2.85, 2.6, 1.3), rot(-5, 14, 0), 1.35, "Bank login",
                  "keyhole", ORANGE)
    b = item_card("Item card", at(si, 5.75, 1.75, 1.7), rot(-5, 14, 0), 1.35, "Credit card",
                  "card", ACTION_BLUE, digits="4242")
    fly_in(a, f0 + 8, 22, (7.0, 4.0, 0.0), rot_from=rot(-5, 60, 0))
    fly_in(b, f0 + 14, 22, (7.0, 4.0, 0.0), rot_from=rot(-5, 60, 0))

    gen, z = card_shell("Generator", 5.6, 2.9, 0.14, at(si, 4.4, -1.35, 1.5), rot(-4, 10, 0), 1.0,
                        r=0.28)
    fly_in(gen, f0 + 20, 24, (0.0, -7.0, 0.0), rot_from=rot(-40, 10, 0))
    text("Gen title", "Password generator", "semibold", 0.2, DARK_TEXT, (-2.5, 0.92, z), parent=gen)
    text("Gen length", "16 characters", "medium", 0.16, MUTED, (2.5, 0.92, z), align_x="RIGHT",
         parent=gen)
    flat("Gen field", rrect(5.0, 0.85, 0.18, 8), emit_mat(SOFT), gen, (0, 0.2, z))
    rnd = random.Random(5)
    chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789#!@$%&*?"
    finals = "k7#Vq9!mZ2@xP4&t"
    seq = ["".join(rnd.choice(chars) for _ in range(16)) for _ in range(12)] + [finals]
    fstart = f0 + 38
    for i, s in enumerate(seq):
        t = text(f"Gen pw {i}", s, "semibold", 0.34, DARK_TEXT,
                 (-2.3, 0.2 - 0.34 * POPPINS_CAP / 2, z + 0.001), parent=gen, spacing=1.06)
        fa = fstart + 3 * i
        show_between(t, fa, None if i == len(seq) - 1 else fa + 3)
    fdone = fstart + 3 * (len(seq) - 1)
    flat("Gen track", rrect(3.6, 0.13, 0.065, 6), emit_mat(SOFT_STRONG), gen, (-0.7, -0.55, z))
    fill = bar_from_left("Gen strength", 3.6, 0.13, emit_mat(GREEN), gen, (-2.5, -0.55, z + 0.001))
    tween(fill, "scale", fdone, (0.001, 1, 1), fdone + 22, (1, 1, 1), "EXPO", "EASE_OUT")
    lbl = text("Gen strong", "Very strong", "semibold", 0.17, GREEN,
               (1.35, -0.55 - 0.17 * POPPINS_CAP / 2, z), parent=gen)
    show_between(lbl, fdone + 12)
    fade(lbl, fdone + 12, fdone + 20)
    x = -2.5
    for i, opt in enumerate(("A–Z", "a–z", "0–9", "!@#$")):
        t = text(f"Gen opt {i} text", opt, "semibold", 0.16, ACTION_BLUE, (0, 0, 0))
        tw = width_of(t)
        w = tw + 0.42
        p = flat(f"Gen opt {i}", rrect(w, 0.42, 0.21, 10), emit_mat(SOFT), gen,
                 (x + w / 2, -1.05, z))
        t.parent = p
        t.location = (-tw / 2, -0.16 * POPPINS_CAP / 2, 0.001)
        tween(p, "scale", f0 + 30 + 4 * i, (0.001, 0.001, 1), f0 + 44 + 4 * i, (1, 1, 1), "BACK",
              "EASE_OUT")
        x += w + 0.14


def beat_privacy():
    si, (f0, f1) = 4, SCENES[4]
    X = SX[si] - 8.2
    eyebrow("S4 eyebrow", "PRIVATE BY DESIGN", X, 2.6, f0 + 10)
    reveal(text("S4 line 1", "Your data stays", "bold", 0.84, NAVY, (X, 1.55, 0.01)), f0 + 15)
    reveal(text("S4 line 2", "on your phone.", "bold", 0.84, ACTION_BLUE,
                (X, 1.55 - 0.84 * 1.13, 0.01)), f0 + 20)
    rows = ["No internet permission", "AES-256 encryption on the device",
            "Fingerprint or face unlock", "Encrypted backups you control"]
    for i, r in enumerate(rows):
        y = -0.3 - 0.68 * i
        dot = flat(f"Row {i}", circle_pts(0.2), emit_mat(ACTION_BLUE), loc=(X + 0.2, y, 0.01))
        check_icon(f"Row {i} check", 0.24, emit_mat(WHITE), dot, (0, 0, 0.002))
        text(f"Row {i} text", r, "medium", 0.29, DARK_TEXT, (0.42, -0.29 * POPPINS_CAP / 2, 0.0),
             parent=dot)
        reveal(dot, f0 + 30 + 7 * i)

    rig = empty("Padlock", at(si, 4.6, -0.2, 1.2))
    tween(rig, "rotation_euler", f0, rot(-8, -24, 0), f1, rot(-8, 12, 0), "SINE", "EASE_OUT")
    pop(rig, f0 + 8, 22)
    body = solid("Lock body", [rrect(3.0, 2.5, 0.5)], 1.0, 0.14, M["logo"])
    body.parent = rig
    body.location = (0, -0.6, 0)
    keyhole_icon("Lock keyhole", 1.0, emit_mat(WHITE), body, (0, 0.0, 0.503))
    cu = bpy.data.curves.new("Shackle", "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = 0.2
    cu.bevel_resolution = 6
    cu.use_fill_caps = True
    r, top = 0.85, 1.95
    pts = [(0, 0.9), (0, top)]
    pts += [(r + r * math.cos(math.radians(a)), top + r * math.sin(math.radians(a)))
            for a in range(175, 0, -5)]
    pts += [(2 * r, top), (2 * r, 0.9)]
    sp = cu.splines.new("POLY")
    sp.points.add(len(pts) - 1)
    for i, (x, y) in enumerate(pts):
        sp.points[i].co = (x, y, 0, 1)
    shackle = fg.link(bpy.data.objects.new("Shackle", cu))
    shackle.data.materials.append(M["metal"])
    shackle.parent = body
    # opens to the left: lifted and swung round its left leg, then snaps shut. The free leg
    # swings out towards the camera: swung back (+160) it sank below the backdrop (z = 0)
    # while the padlock is turned, and the backdrop covered it
    tween(shackle, "location", f0, (-r, 0.7, 0), f0 + 64, (-r, 0.7, 0))
    tween(shackle, "rotation_euler", f0 + 48, rot(0, -160, 0), f0 + 64, rot(0, 0, 0), "SINE",
          "EASE_IN_OUT")
    tween(shackle, "location", f0 + 64, (-r, 0.7, 0), f0 + 74, (-r, 0.0, 0), "BOUNCE", "EASE_OUT")
    tween(body, "scale", f0 + 72, (1, 1, 1), f0 + 76, (1.05, 1.05, 1.05), "SINE", "EASE_OUT")
    tween(body, "scale", f0 + 76, (1.05, 1.05, 1.05), f0 + 86, (1, 1, 1), "SINE", "EASE_IN_OUT")
    ring = arc("Lock pulse", 0.93, 1.0, 0, 360, emit_mat(ACTION_BLUE), None,
               at(si, 4.6, -0.8, 0.05), caps=False)
    show_between(ring, f0 + 72, f0 + 105)
    tween(ring, "scale", f0 + 72, (1.7, 1.7, 1), f0 + 104, (3.4, 3.4, 1), "EXPO", "EASE_OUT")
    fade(ring, f0 + 72, f0 + 104, 0.6, 0.0)


def beat_end():
    si, (f0, f1) = 5, SCENES[5]
    rig, blades, keyhole = logo_rig("End logo", at(si, 0, 1.6, 0.8), 4.2)
    tween(rig, "rotation_euler", f0, rot(-10, 28, 0), f1, rot(-8, 6, 0), "SINE", "EASE_OUT")
    assemble_logo(blades, keyhole, f0 + 4, stagger=4, dur=24, dist=6.0)
    for o in two_tone("End title", [("Salidumay", NAVY), ("Authenticator", ACTION_BLUE)], 0.78,
                      SX[si], -1.6):
        reveal(o, f0 + 40)
    reveal(text("End tagline", "Free. No ads. No account.", "medium", 0.34, TEXT,
                (SX[si], -2.42, 0.01), align_x="CENTER"), f0 + 50)
    lbl = text("End url", "authenticator.salidumay.com", "semibold", 0.26, ACTION_BLUE, (0, 0, 0))
    tw = width_of(lbl)
    pill = solid("End url pill", [rrect(tw + 0.9, 0.66, 0.33, 16)], 0.08, 0.025, M["pill"])
    pill.location = at(si, 0, -3.42, 0.2)
    lbl.parent = pill
    lbl.location = (-tw / 2, -0.26 * POPPINS_CAP / 2, 0.045)
    pop(pill, f0 + 60, 18)


# ---------------------------------------------------------------- scene
def build():
    scn = fg.reset_scene()
    device = fg.setup_render(scn, SAMPLES)
    scn.render.resolution_x, scn.render.resolution_y = RES
    scn.render.resolution_percentage = 25 if PREVIEW else 100
    scn.render.fps = FPS
    scn.frame_start, scn.frame_end = 1, FRAME_END
    scn.cycles.adaptive_threshold = 0.01
    scn.render.use_persistent_data = True
    scn.render.use_motion_blur = "--no-mblur" not in argv
    scn.render.motion_blur_shutter = 0.5
    scn.render.filter_size = 1.3

    M["logo"] = pbr_mat("Logo blue", LOGO_BLUE, rough=0.26, coat=1.0, coat_rough=0.04)
    M["card"] = pbr_mat("Card white", WHITE, rough=0.34, coat=0.8, coat_rough=0.07)
    M["pill"] = pbr_mat("Chip white", WHITE, rough=0.4, coat=0.5, coat_rough=0.1)
    M["metal"] = pbr_mat("Shackle metal", "#E9EEF7", rough=0.2, metallic=1.0)
    M["green"] = pbr_mat("Badge green", GREEN, rough=0.3, coat=0.8, coat_rough=0.05)
    M["toast"] = pbr_mat("Toast", INVERSE, rough=0.4, coat=0.4, coat_rough=0.1)

    cam = fg.setup_camera(scn)
    bg = fg.background(
        stops=[(0.0, PAGE), (0.55, SOFT), (1.0, SOFT_STRONG)],
        direction=(0.45, -1.0),
        glows=[(4.6, 0.0, 5.5, WHITE, 0.7), (-8.5, 5.0, 4.6, WHITE, 0.5)],
        swooshes=[
            (14.5, 9.5, 7.5, 2.2, 0.6, "#CADFFF", 0.95, WHITE),
            (14.5, 9.5, 10.2, 1.4, 0.45, "#D3E5FF", 0.75, WHITE),
            (-13.5, -9.2, 6.8, 2.0, 0.6, "#CADFFF", 0.95, WHITE),
            (-13.5, -9.2, 9.2, 1.3, 0.4, "#D3E5FF", 0.7, WHITE),
        ],
        shadow=0.38,
    )
    bg.parent = cam                       # the backdrop travels with the camera
    bg.location = (0, 0, -cam.location.z)
    fg.setup_world(scn, strength=0.45, rot_z_deg=40)
    for name, loc, target, energy, size, glossy in (
            ("Key", (-4.0, 6.0, -17.0), (2.0, -0.5, -29.3), 1500, 9.0, False),
            ("Fill", (8.0, -6.0, -20.0), (2.0, 0.0, -29.3), 450, 7.0, True),
            ("Rim", (10.0, 6.0, -27.8), (4.0, 0.2, -29.2), 450, 4.0, True)):
        li = fg.area_light(name, loc, target, energy, size)
        li.parent = cam
        # the big key sits near the mirror direction of camera-facing glossy faces and
        # would wash the logo out at some sway angles: let it light diffusely only
        li.visible_glossy = glossy

    # camera: hold on each set, whip-pan between them, slow push-in during each beat
    for i, (a, b) in enumerate(SCENES):
        key(cam, "location", a, (SX[i], 0.0, 30.0))
        key(cam, "location", b, (SX[i], 0.0, 30.0), interp="QUINT", ease="EASE_IN_OUT")
        key(cam.data, "ortho_scale", a, fg.FRAME_W * 1.045)
        key(cam.data, "ortho_scale", b, fg.FRAME_W, interp="BEZIER")

    beat_logo()
    beat_codes()
    beat_add()
    beat_vault()
    beat_privacy()
    beat_end()
    return scn, device


def main():
    scn, device = build()
    os.makedirs(VIDEO_DIR, exist_ok=True)
    if SAVE:
        path = os.path.join(VIDEO_DIR, "promo.blend")
        bpy.ops.wm.save_as_mainfile(filepath=path, compress=True)
        print("SAVED", path)
    if STILLS:
        for f in STILLS:
            scn.frame_set(f)
            scn.render.filepath = os.path.join(VIDEO_DIR, f"still-{f}.png")
            bpy.ops.render.render(write_still=True)
            print("RENDERED", scn.render.filepath, device)
        return
    if "--no-render" in argv:
        return
    if FRAMES:
        a, b = (int(v) for v in FRAMES.split("-"))
        scn.frame_start, scn.frame_end = a, b
    os.makedirs(OUT, exist_ok=True)
    scn.render.filepath = os.path.join(OUT, "frame_")
    scn.render.use_overwrite = not RESUME
    scn.render.use_placeholder = RESUME
    bpy.ops.render.render(animation=True)
    print("RENDERED frames", scn.frame_start, "-", scn.frame_end, "to", OUT, device, SAMPLES)


main()
