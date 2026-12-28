"""
Google Play feature graphic (1024 x 500) for Salidumay Authenticator, built and
rendered in Blender (Cycles).

Run headless from anywhere:

  blender -b --factory-startup -P store-listing/blender/feature_graphic.py -- --variant light
  blender -b --factory-startup -P store-listing/blender/feature_graphic.py -- --variant blue
  blender -b --factory-startup -P store-listing/blender/feature_graphic.py -- --variant dark

Options (after "--"):
  --variant light|blue|dark   which composition to build (default light)
  --samples N                 Cycles samples (default 384)
  --preview                   64 samples, writes *-preview.png and no .blend
  --no-render                 build and save the .blend only

Outputs:
  store-listing/feature-graphic-<variant>.png    24-bit RGB PNG, 1024 x 500 (Play spec)
  store-listing/blender/feature-graphic-<variant>.blend

Scene units: the orthographic camera spans 10.24 x 5.00 units, so 1 unit = 100 px.
The background is an emission shader (exact brand colours under the Standard view
transform); soft drop shadows come from an ambient-occlusion term in that shader.
"""
import bpy
import bmesh
import math
import os
import sys
from mathutils import Vector

# ---------------------------------------------------------------- paths / args
try:
    HERE = os.path.dirname(os.path.abspath(__file__))
except NameError:
    HERE = os.getcwd()
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")
OUT_DIR = os.path.join(ROOT, "store-listing")

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []


def arg(name, default=None, flag=False):
    if flag:
        return name in argv
    if name in argv:
        return argv[argv.index(name) + 1]
    return default


VARIANT = arg("--variant", "light")
PREVIEW = arg("--preview", flag=True)
NO_RENDER = arg("--no-render", flag=True)
SAMPLES = int(arg("--samples", "64" if PREVIEW else "384"))

W_PX, H_PX = 1024, 500
FRAME_W, FRAME_H = W_PX / 100.0, H_PX / 100.0
AO_SAMPLES = 16   # rays per shading sample for the background's drop-shadow AO

# ---------------------------------------------------------------- brand palette
# From app/src/main/java/.../ui/theme/Color.kt, site/assets/site.css and logo.svg
LOGO_BLUE = "#1345F5"
ACTION_BLUE = "#1268FF"
BLUE_LIGHT = "#3D8BFF"
BLUE_DARK = "#0A4FD1"
SOFT = "#E7F3FF"
SOFT_STRONG = "#D6E9FF"
PAGE = "#F6F9FF"
NAVY = "#0B1F4D"
DARK_TEXT = "#0B1630"
TEXT = "#2B3350"
MUTED = "#7C8AA5"
ORANGE = "#FF8A3D"
WHITE = "#FFFFFF"


def lin(hexstr):
    h = hexstr.lstrip("#")
    out = []
    for i in (0, 2, 4):
        v = int(h[i:i + 2], 16) / 255.0
        out.append(((v + 0.055) / 1.055) ** 2.4 if v > 0.04045 else v / 12.92)
    return tuple(out)


def rgba(hexstr, a=1.0):
    return (*lin(hexstr), a)


# ---------------------------------------------------------------- logo geometry
# Traced logo mark (site/assets/img/logo.svg), 512 x 512 SVG space, y down.
LOGO_BLADES = [
    [(46.3, 257.5), (46.3, 373.7), (158.9, 444.5), (317.7, 352.8), (205.6, 352.8)],
    [(465.6, 304.9), (354.9, 237.6), (354.9, 351.6), (175.5, 455.5), (256.2, 502.2), (465.6, 378.5)],
    [(191.2, 180.0), (300.0, 180.8), (465.7, 280.3), (465.6, 145.2), (431.1, 124.7), (280.3, 125.2)],
    [(349.4, 65.0), (255.3, 9.8), (47.4, 134.8), (46.6, 232.9), (154.6, 298.3), (154.6, 177.8)],
]
KEY_C, KEY_R = (254.95, 243.6), 32.1
KEY_TRAP = [(240.3, 261.3), (269.4, 261.3), (285.8, 320.9), (223.8, 320.9)]
LOGO_BBOX = (46.3, 9.8, 465.7, 502.2)


def keyhole_outline(n=72):
    """Union of the keyhole circle and trapezoid as one simple polygon (SVG space)."""
    cx, cy = KEY_C

    def exit_point(a, b):
        # point where segment a->b (a inside the circle) leaves the circle
        dx, dy = b[0] - a[0], b[1] - a[1]
        fx, fy = a[0] - cx, a[1] - cy
        A = dx * dx + dy * dy
        B = 2 * (fx * dx + fy * dy)
        C = fx * fx + fy * fy - KEY_R * KEY_R
        t = (-B + math.sqrt(B * B - 4 * A * C)) / (2 * A)
        return (a[0] + t * dx, a[1] + t * dy)

    tl, tr, br, bl = KEY_TRAP
    pl = exit_point(tl, bl)
    pr = exit_point(tr, br)
    a_r = math.atan2(pr[1] - cy, pr[0] - cx)
    a_l = math.atan2(pl[1] - cy, pl[0] - cx)
    # go from the right exit, over the top (decreasing angle, y is down), to the left exit
    a_end = a_l - 2 * math.pi
    pts = [pr]
    for i in range(1, n):
        a = a_r + (a_end - a_r) * i / n
        pts.append((cx + KEY_R * math.cos(a), cy + KEY_R * math.sin(a)))
    pts += [pl, bl, br]
    return pts


def logo_polys(height):
    x0, y0, x1, y1 = LOGO_BBOX
    s = height / (y1 - y0)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2

    def tr(p):
        return ((p[0] - cx) * s, -(p[1] - cy) * s)

    polys = [[tr(p) for p in blade] for blade in LOGO_BLADES]
    key = [tr(p) for p in keyhole_outline()]
    return polys, key, s


# ---------------------------------------------------------------- scene helpers
COL = None
_mat_cache = {}


def reset_scene():
    global COL
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scn = bpy.context.scene
    COL = scn.collection
    _mat_cache.clear()
    return scn


def link(ob):
    COL.objects.link(ob)
    return ob


def new_nodes(idblock):
    try:
        idblock.use_nodes = True
    except Exception:
        pass
    nt = idblock.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    return nt


def sock(node, identifier):
    for s in list(node.inputs) + list(node.outputs):
        if s.identifier == identifier:
            return s
    raise KeyError(identifier)


def mix_rgb(nt, fac, a, b, blend="MIX"):
    m = nt.nodes.new("ShaderNodeMix")
    m.data_type = "RGBA"
    m.blend_type = blend
    m.clamp_result = True
    for target, src in ((sock(m, "Factor_Float"), fac), (sock(m, "A_Color"), a), (sock(m, "B_Color"), b)):
        if isinstance(src, (int, float)):
            target.default_value = src
        elif isinstance(src, tuple):
            target.default_value = src
        else:
            nt.links.new(src, target)
    return sock(m, "Result_Color")


def math_node(nt, op, a, b=None, clamp=False):
    n = nt.nodes.new("ShaderNodeMath")
    n.operation = op
    n.use_clamp = clamp
    for i, src in enumerate((a, b)):
        if src is None:
            continue
        if isinstance(src, (int, float)):
            n.inputs[i].default_value = src
        else:
            nt.links.new(src, n.inputs[i])
    return n.outputs[0]


def map_range(nt, value, f0, f1, t0=0.0, t1=1.0, interp="LINEAR", clamp=True):
    n = nt.nodes.new("ShaderNodeMapRange")
    n.interpolation_type = interp
    n.clamp = clamp
    nt.links.new(value, n.inputs["Value"])
    n.inputs["From Min"].default_value = f0
    n.inputs["From Max"].default_value = f1
    n.inputs["To Min"].default_value = t0
    n.inputs["To Max"].default_value = t1
    return n.outputs["Result"]


def emit_mat(hexstr, strength=1.0, alpha=1.0):
    """Flat colour. Opacity = alpha x the object's colour alpha (ob.color[3]), so any
    object using it can be faded by keyframing ob.color[3]."""
    key = ("emit", hexstr, strength, alpha)
    if key in _mat_cache:
        return _mat_cache[key]
    m = bpy.data.materials.new(f"Emit {hexstr}" + (f" a{alpha}" if alpha < 1 else ""))
    nt = new_nodes(m)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    e = nt.nodes.new("ShaderNodeEmission")
    e.inputs["Color"].default_value = rgba(hexstr)
    e.inputs["Strength"].default_value = strength
    info = nt.nodes.new("ShaderNodeObjectInfo")
    fac = math_node(nt, "MULTIPLY", info.outputs["Alpha"], alpha)
    t = nt.nodes.new("ShaderNodeBsdfTransparent")
    mx = nt.nodes.new("ShaderNodeMixShader")
    nt.links.new(fac, mx.inputs[0])
    nt.links.new(t.outputs[0], mx.inputs[1])
    nt.links.new(e.outputs[0], mx.inputs[2])
    nt.links.new(mx.outputs[0], out.inputs["Surface"])
    _mat_cache[key] = m
    return m


def pbr_mat(name, base, rough=0.3, coat=0.0, coat_rough=0.05, metallic=0.0,
            transmission=0.0, ior=1.45, spec=0.5, emission=None, emission_strength=0.0):
    m = bpy.data.materials.new(name)
    nt = new_nodes(m)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    p = nt.nodes.new("ShaderNodeBsdfPrincipled")
    p.inputs["Base Color"].default_value = rgba(base) if isinstance(base, str) else base
    p.inputs["Roughness"].default_value = rough
    p.inputs["Metallic"].default_value = metallic
    p.inputs["Coat Weight"].default_value = coat
    p.inputs["Coat Roughness"].default_value = coat_rough
    p.inputs["Transmission Weight"].default_value = transmission
    p.inputs["IOR"].default_value = ior
    p.inputs["Specular IOR Level"].default_value = spec
    if emission:
        p.inputs["Emission Color"].default_value = rgba(emission)
        p.inputs["Emission Strength"].default_value = emission_strength
    info = nt.nodes.new("ShaderNodeObjectInfo")
    nt.links.new(info.outputs["Alpha"], p.inputs["Alpha"])  # fade via ob.color[3]
    nt.links.new(p.outputs[0], out.inputs["Surface"])
    return m


def dedupe(pts, eps=1e-6):
    out = []
    for p in pts:
        if not out or (abs(p[0] - out[-1][0]) > eps or abs(p[1] - out[-1][1]) > eps):
            out.append(p)
    if len(out) > 1 and abs(out[0][0] - out[-1][0]) < eps and abs(out[0][1] - out[-1][1]) < eps:
        out.pop()
    return out


def rrect(w, h, r, seg=12):
    r = min(r, w / 2, h / 2)
    pts = []
    for cx, cy, a0 in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90),
                       (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(seg + 1):
            a = math.radians(a0 + 90 * i / seg)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return dedupe(pts)


def circle_pts(r, n=64, cx=0.0, cy=0.0):
    return [(cx + r * math.cos(2 * math.pi * i / n), cy + r * math.sin(2 * math.pi * i / n)) for i in range(n)]


def solid(name, polys, depth, bevel, mat, bevel_res=4, smooth_angle=30.0):
    """Extruded, bevelled solid from 2D polygons (curve -> mesh), centred on z = 0."""
    cu = bpy.data.curves.new(name + "_curve", "CURVE")
    cu.dimensions = "2D"
    cu.fill_mode = "BOTH"
    cu.extrude = max(depth / 2 - bevel, 0.0)
    cu.bevel_depth = bevel
    cu.bevel_resolution = bevel_res
    cu.offset = -bevel  # keep the outline where the polygon says it is
    for pts in polys:
        sp = cu.splines.new("POLY")
        sp.points.add(len(pts) - 1)
        for i, (x, y) in enumerate(pts):
            sp.points[i].co = (x, y, 0.0, 1.0)
        sp.use_cyclic_u = True
    tmp = link(bpy.data.objects.new(name + "_tmp", cu))
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    me.name = name
    bpy.data.objects.remove(tmp)
    bpy.data.curves.remove(cu)
    me.shade_smooth()
    me.set_sharp_from_angle(angle=math.radians(smooth_angle))
    ob = link(bpy.data.objects.new(name, me))
    ob.data.materials.append(mat)
    return ob


def flat(name, pts, mat, parent=None, loc=(0, 0, 0), rot_z=0.0):
    me = bpy.data.meshes.new(name)
    bm = bmesh.new()
    vs = [bm.verts.new((x, y, 0.0)) for x, y in pts]
    bm.faces.new(vs)
    bm.to_mesh(me)
    bm.free()
    ob = link(bpy.data.objects.new(name, me))
    ob.data.materials.append(mat)
    if parent:
        ob.parent = parent
    ob.location = loc
    ob.rotation_euler = (0, 0, rot_z)
    ob.visible_shadow = False
    return ob


def arc(name, r_in, r_out, a0_deg, a1_deg, mat, parent=None, loc=(0, 0, 0), seg=96, caps=True):
    me = bpy.data.meshes.new(name)
    bm = bmesh.new()
    n = max(2, int(seg * abs(a1_deg - a0_deg) / 360))
    outer, inner = [], []
    for i in range(n + 1):
        a = math.radians(a0_deg + (a1_deg - a0_deg) * i / n)
        outer.append(bm.verts.new((r_out * math.cos(a), r_out * math.sin(a), 0)))
        inner.append(bm.verts.new((r_in * math.cos(a), r_in * math.sin(a), 0)))
    for i in range(n):
        bm.faces.new((inner[i], outer[i], outer[i + 1], inner[i + 1]))
    if caps:
        rc = (r_out - r_in) / 2
        rm = (r_out + r_in) / 2
        for a_deg in (a0_deg, a1_deg):
            a = math.radians(a_deg)
            cx, cy = rm * math.cos(a), rm * math.sin(a)
            vs = [bm.verts.new((cx + rc * math.cos(2 * math.pi * k / 24),
                                cy + rc * math.sin(2 * math.pi * k / 24), 0.0005)) for k in range(24)]
            bm.faces.new(vs)
    bm.to_mesh(me)
    bm.free()
    ob = link(bpy.data.objects.new(name, me))
    ob.data.materials.append(mat)
    if parent:
        ob.parent = parent
    ob.location = loc
    ob.visible_shadow = False
    return ob


FONTS = {}
POPPINS_CAP = 0.697  # cap height / em (Poppins: 697 of 1000 units)
_font_scale = []


def font(weight):
    if weight not in FONTS:
        FONTS[weight] = bpy.data.fonts.load(os.path.join(FONT_DIR, f"poppins_{weight}.ttf"))
    return FONTS[weight]


def font_scale():
    """Blender normalises glyphs its own way; measure 'H' so `size` means the em size."""
    if not _font_scale:
        cu = bpy.data.curves.new("_measure", "FONT")
        cu.body = "H"
        cu.font = font("bold")
        cu.size = 1.0
        ob = link(bpy.data.objects.new("_measure", cu))
        bpy.context.view_layer.update()
        cap = ob.dimensions.y
        bpy.data.objects.remove(ob)
        bpy.data.curves.remove(cu)
        _font_scale.append(POPPINS_CAP / cap)
    return _font_scale[0]


def text(name, body, weight, size, color, loc, align_x="LEFT", align_y="BOTTOM_BASELINE",
         parent=None, spacing=1.0, mat=None):
    cu = bpy.data.curves.new(name, "FONT")
    cu.body = body
    cu.font = font(weight)
    cu.size = size * font_scale()
    cu.align_x = align_x
    cu.align_y = align_y
    cu.space_character = spacing
    cu.resolution_u = 16
    ob = link(bpy.data.objects.new(name, cu))
    ob.data.materials.append(mat or emit_mat(color))
    if parent:
        ob.parent = parent
    ob.location = loc
    ob.visible_shadow = False
    return ob


def width_of(ob):
    bpy.context.view_layer.update()
    return ob.dimensions.x


def aim(ob, target):
    d = Vector(target) - ob.location
    ob.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def area_light(name, loc, target, energy, size, color=WHITE, size_y=None):
    li = bpy.data.lights.new(name, "AREA")
    li.energy = energy
    li.color = lin(color)
    if size_y:
        li.shape = "RECTANGLE"
        li.size, li.size_y = size, size_y
    else:
        li.shape = "DISK"
        li.size = size
    ob = link(bpy.data.objects.new(name, li))
    ob.location = loc
    aim(ob, target)
    return ob


def rot(*deg):
    return tuple(math.radians(d) for d in deg)


# ---------------------------------------------------------------- render setup
def setup_render(scn, samples):
    scn.render.engine = "CYCLES"
    prefs = bpy.context.preferences.addons["cycles"].preferences
    device = None
    for dt in ("OPTIX", "CUDA", "HIP", "ONEAPI", "METAL"):
        try:
            prefs.compute_device_type = dt
            prefs.get_devices()
            devs = [d for d in prefs.devices if d.type == dt]
            if devs:
                for d in prefs.devices:
                    d.use = d.type == dt
                device = dt
                break
        except Exception:
            continue
    scn.cycles.device = "GPU" if device else "CPU"
    scn.cycles.samples = samples
    scn.cycles.use_adaptive_sampling = True
    scn.cycles.adaptive_threshold = 0.005
    scn.cycles.use_denoising = True
    scn.cycles.max_bounces = 16
    scn.cycles.glossy_bounces = 8
    scn.cycles.transmission_bounces = 16
    scn.cycles.transparent_max_bounces = 16
    scn.cycles.sample_clamp_indirect = 8.0
    scn.render.resolution_x = W_PX
    scn.render.resolution_y = H_PX
    scn.render.resolution_percentage = 100
    scn.render.filter_size = 1.2
    scn.render.film_transparent = False
    scn.render.image_settings.file_format = "PNG"
    scn.render.image_settings.color_mode = "RGB"
    scn.render.image_settings.color_depth = "8"
    scn.render.image_settings.compression = 15
    scn.display_settings.display_device = "sRGB"
    scn.view_settings.view_transform = "Standard"
    scn.view_settings.look = "None"
    scn.view_settings.exposure = 0.0
    scn.view_settings.gamma = 1.0
    return device


def setup_camera(scn):
    cam = bpy.data.cameras.new("Camera")
    cam.type = "ORTHO"
    cam.ortho_scale = FRAME_W
    cam.clip_start = 0.1
    cam.clip_end = 100
    ob = link(bpy.data.objects.new("Camera", cam))
    ob.location = (0, 0, 30)
    scn.camera = ob
    return ob


def setup_world(scn, strength=0.6, rot_z_deg=0.0, hdri="studio.exr"):
    w = bpy.data.worlds.new("World")
    scn.world = w
    nt = new_nodes(w)
    out = nt.nodes.new("ShaderNodeOutputWorld")
    bg = nt.nodes.new("ShaderNodeBackground")
    env = nt.nodes.new("ShaderNodeTexEnvironment")
    path = os.path.join(bpy.utils.system_resource("DATAFILES"), "studiolights", "world", hdri)
    env.image = bpy.data.images.load(path, check_existing=True)
    tc = nt.nodes.new("ShaderNodeTexCoord")
    mp = nt.nodes.new("ShaderNodeMapping")
    mp.inputs["Rotation"].default_value = (math.radians(90), 0, math.radians(rot_z_deg))
    nt.links.new(tc.outputs["Generated"], mp.inputs["Vector"])
    nt.links.new(mp.outputs[0], env.inputs["Vector"])
    nt.links.new(env.outputs["Color"], bg.inputs["Color"])
    bg.inputs["Strength"].default_value = strength
    nt.links.new(bg.outputs[0], out.inputs["Surface"])


# ---------------------------------------------------------------- background
def background(stops, direction=(0.3, -1.0), glows=(), swooshes=(), shadow=0.35,
               shadow_dist=2.4, shadow_tilt=0.45):
    """Emission plane behind everything.

    stops: [(pos, hex)] along `direction` across the frame (0 = start corner).
    glows: [(x, y, radius, hex, amount)] soft radial blends.
    swooshes: [(cx, cy, R, band_w, fill_alpha, fill_hex, edge_alpha, edge_hex)] arcs of
              big circles, drawn as a translucent band just outside the circle with a
              bright edge line on the circle itself.
    shadow: strength of the ambient-occlusion drop shadow under floating objects.
    """
    me = bpy.data.meshes.new("Background")
    bm = bmesh.new()
    s = 40.0
    vs = [bm.verts.new(v) for v in ((-s, -s, 0), (s, -s, 0), (s, s, 0), (-s, s, 0))]
    bm.faces.new(vs)
    bm.to_mesh(me)
    bm.free()
    ob = link(bpy.data.objects.new("Background", me))
    ob.visible_diffuse = False
    ob.visible_shadow = False

    m = bpy.data.materials.new("Background")
    nt = new_nodes(m)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    tc = nt.nodes.new("ShaderNodeTexCoord")
    p = tc.outputs["Object"]

    # linear gradient across the frame
    dx, dy = direction
    ln = math.hypot(dx, dy)
    dx, dy = dx / ln, dy / ln
    half = abs(dx) * FRAME_W / 2 + abs(dy) * FRAME_H / 2
    dot = nt.nodes.new("ShaderNodeVectorMath")
    dot.operation = "DOT_PRODUCT"
    nt.links.new(p, dot.inputs[0])
    dot.inputs[1].default_value = (dx, dy, 0)
    t = map_range(nt, dot.outputs["Value"], -half, half)
    ramp = nt.nodes.new("ShaderNodeValToRGB")
    els = ramp.color_ramp.elements
    els[0].position, els[0].color = stops[0][0], rgba(stops[0][1])
    els[1].position, els[1].color = stops[-1][0], rgba(stops[-1][1])
    for pos, hx in stops[1:-1]:
        e = els.new(pos)
        e.color = rgba(hx)
    ramp.color_ramp.interpolation = "EASE"
    nt.links.new(t, ramp.inputs["Fac"])
    col = ramp.outputs["Color"]

    for gx, gy, gr, ghex, amt in glows:
        dist = nt.nodes.new("ShaderNodeVectorMath")
        dist.operation = "DISTANCE"
        nt.links.new(p, dist.inputs[0])
        dist.inputs[1].default_value = (gx, gy, 0)
        g = map_range(nt, dist.outputs["Value"], 0.0, gr, 1.0, 0.0, interp="SMOOTHSTEP")
        g = math_node(nt, "MULTIPLY", g, amt)
        col = mix_rgb(nt, g, col, rgba(ghex))

    for cx, cy, R, bw, fa, fhex, ea, ehex in swooshes:
        dist = nt.nodes.new("ShaderNodeVectorMath")
        dist.operation = "DISTANCE"
        nt.links.new(p, dist.inputs[0])
        dist.inputs[1].default_value = (cx, cy, 0)
        sd = math_node(nt, "SUBTRACT", dist.outputs["Value"], R)  # >0 outside the circle
        inside_band = math_node(nt, "GREATER_THAN", sd, 0.0)
        fill = map_range(nt, sd, 0.0, bw, 1.0, 0.0, interp="SMOOTHSTEP")
        fill = math_node(nt, "MULTIPLY", fill, inside_band)
        fill = math_node(nt, "MULTIPLY", fill, fa)
        col = mix_rgb(nt, fill, col, rgba(fhex))
        ad = math_node(nt, "ABSOLUTE", sd)
        edge = map_range(nt, ad, 0.0, 0.03, 1.0, 0.0, interp="SMOOTHSTEP")
        edge = math_node(nt, "MULTIPLY", edge, ea)
        col = mix_rgb(nt, edge, col, rgba(ehex))

    # soft drop shadow: AO with a normal tilted up, so occluders above a point
    # (in screen space) darken it -> the shadow falls below the floating objects
    if shadow > 0:
        ao = nt.nodes.new("ShaderNodeAmbientOcclusion")
        ao.samples = AO_SAMPLES
        ao.inputs["Distance"].default_value = shadow_dist
        nrm = Vector((0.0, shadow_tilt, 1.0)).normalized()
        ao.inputs["Normal"].default_value = tuple(nrm)
        occ = math_node(nt, "SUBTRACT", 1.0, ao.outputs["AO"])
        occ = math_node(nt, "MULTIPLY", occ, shadow)
        shade = math_node(nt, "SUBTRACT", 1.0, occ, clamp=True)
        mul = nt.nodes.new("ShaderNodeVectorMath")
        mul.operation = "SCALE"
        nt.links.new(col, mul.inputs[0])
        nt.links.new(shade, mul.inputs["Scale"])
        col = mul.outputs[0]

    em = nt.nodes.new("ShaderNodeEmission")
    nt.links.new(col, em.inputs["Color"])
    em.inputs["Strength"].default_value = 1.0
    nt.links.new(em.outputs[0], out.inputs["Surface"])
    ob.data.materials.append(m)
    return ob


# ---------------------------------------------------------------- composite parts
def build_logo(height, depth, bevel, mat, loc, rotation):
    blades, key, s = logo_polys(height)
    blade_ob = solid("Logo", blades + [key], depth, bevel, mat)
    blade_ob.location = loc
    blade_ob.rotation_euler = rotation
    return blade_ob


def keyhole_icon(name, size, mat, parent, loc):
    """Small flat keyhole (from the logo) centred on loc, `size` = height."""
    pts = keyhole_outline()
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    s = size / (max(ys) - min(ys))
    return flat(name, [((x - cx) * s, -(y - cy) * s) for x, y in pts], mat, parent, loc)


def check_icon(name, size, mat, parent, loc):
    """Flat check mark made of two rounded bars."""
    t = size * 0.17
    a = (-0.36 * size, 0.02 * size)
    b = (-0.10 * size, -0.24 * size)
    c = (0.38 * size, 0.26 * size)
    obs = []
    for i, (p, q) in enumerate(((a, b), (b, c))):
        ln = math.hypot(q[0] - p[0], q[1] - p[1])
        ang = math.atan2(q[1] - p[1], q[0] - p[0])
        pts = rrect(ln + t, t, t / 2, seg=6)
        mid = ((p[0] + q[0]) / 2 + loc[0], (p[1] + q[1]) / 2 + loc[1], loc[2] + 0.0005 * i)
        obs.append(flat(f"{name}_{i}", pts, mat, parent, mid, rot_z=ang))
    return obs


def copy_icon(name, size, color, bg, parent, loc):
    """Two offset outlined rounded squares (Material 'content copy')."""
    t = size * 0.15
    s = size * 0.66
    x, y, z = loc
    # back square first, front square drawn above it
    for i, (ox, oy, dz) in enumerate(((size * 0.13, size * 0.13, 0.0), (-size * 0.13, -size * 0.13, 0.002))):
        cx, cy = x + ox, y + oy
        flat(f"{name} o{i}", rrect(s, s, s * 0.22, 6), emit_mat(color), parent, (cx, cy, z + dz))
        flat(f"{name} i{i}", rrect(s - 2 * t, s - 2 * t, s * 0.1, 6), emit_mat(bg), parent,
             (cx, cy, z + dz + 0.0005))


def edit_icon(name, size, color, parent, loc):
    """Pencil: a rotated bar with a pointed tip."""
    x, y, z = loc
    ang = math.radians(45)
    L, T = size * 0.66, size * 0.22
    c = (x + size * 0.07, y + size * 0.07, z)
    flat(f"{name} body", rrect(L, T, T * 0.15, 4), emit_mat(color), parent, c, rot_z=ang)
    tip = [(-L / 2 - T * 0.95, 0.0), (-L / 2 - T * 0.08, T / 2), (-L / 2 - T * 0.08, -T / 2)]
    flat(f"{name} tip", tip, emit_mat(color), parent, c, rot_z=ang)


# Card UI colours: the app's light theme and its dark theme (Color.kt)
LIGHT_UI = dict(text=DARK_TEXT, code=DARK_TEXT, track=SOFT_STRONG, ring=ACTION_BLUE,
                action_bg=SOFT, action_fg=ACTION_BLUE, avatar=ACTION_BLUE, dots=DARK_TEXT)
DARK_UI = dict(text="#EEF2FA", code=WHITE, track="#2A3B66", ring="#7DAFFF",
               action_bg="#22345F", action_fg="#A9C8FF", avatar=ACTION_BLUE, dots="#EEF2FA")


def code_card(name, loc, rotation, card_mat, scale=1.0, issuer="Work email", initial="W",
              code="482913", seconds="18", progress=0.62, theme=None):
    """A TOTP account card laid out like the app's AccountCard composable."""
    th = theme or LIGHT_UI
    w, h, depth = 2.62, 1.08, 0.12
    card = solid(name, [rrect(w, h, 0.2)], depth, 0.04, card_mat)
    card.location = loc
    card.rotation_euler = rotation
    card.scale = (scale, scale, scale)
    z = depth / 2 + 0.003
    s_issuer, s_code = 0.155, 0.36
    row1 = 0.23
    flat(f"{name} avatar", circle_pts(0.17), emit_mat(th["avatar"]), card, (-1.02, row1, z))
    text(f"{name} initial", initial, "semibold", 0.15, WHITE,
         (-1.02, row1 - 0.15 * POPPINS_CAP / 2, z + 0.002), align_x="CENTER", parent=card)
    text(f"{name} issuer", issuer, "semibold", s_issuer, th["text"],
         (-0.76, row1 - s_issuer * POPPINS_CAP / 2, z), parent=card)
    text(f"{name} code", code, "semibold", s_code, th["code"], (-1.19, -0.37, z), parent=card,
         spacing=1.18)
    # countdown ring, on the title row like the app
    rc = (1.0, row1, z)
    arc(f"{name} ring track", 0.15, 0.185, 0, 360, emit_mat(th["track"]), card, rc, caps=False)
    arc(f"{name} ring", 0.15, 0.185, 90 - 360 * progress, 90, emit_mat(th["ring"]), card,
        (rc[0], rc[1], z + 0.001))
    text(f"{name} seconds", seconds, "semibold", 0.115, th["text"],
         (rc[0], rc[1] - 0.115 * POPPINS_CAP / 2, z + 0.001), align_x="CENTER", parent=card)
    # copy / edit square actions
    sq = 0.3
    for i, x in enumerate((0.62, 1.0)):
        flat(f"{name} action{i}", rrect(sq, sq, 0.08, 6), emit_mat(th["action_bg"]), card,
             (x, -0.25, z))
    copy_icon(f"{name} copy", 0.17, th["action_fg"], th["action_bg"], card,
              (0.62, -0.25, z + 0.001))
    edit_icon(f"{name} edit", 0.17, th["action_fg"], card, (1.0, -0.25, z + 0.001))
    return card


def password_card(name, loc, rotation, card_mat, scale=1.0, title="Bank login",
                  icon_color=ORANGE, theme=None):
    th = theme or LIGHT_UI
    w, h, depth = 2.2, 0.86, 0.11
    card = solid(name, [rrect(w, h, 0.18)], depth, 0.035, card_mat)
    card.location = loc
    card.rotation_euler = rotation
    card.scale = (scale, scale, scale)
    z = depth / 2 + 0.003
    flat(f"{name} icon", circle_pts(0.19), emit_mat(icon_color), card, (-0.73, 0.0, z))
    keyhole_icon(f"{name} keyhole", 0.2, emit_mat(WHITE), card, (-0.73, 0.0, z + 0.002))
    text(f"{name} title", title, "semibold", 0.14, th["text"], (-0.44, 0.06, z), parent=card)
    for i in range(9):
        flat(f"{name} dot{i}", circle_pts(0.032, 24), emit_mat(th["dots"]), card,
             (-0.41 + i * 0.1, -0.15, z))
    return card


def chip(name, label, x_left, y_center, pill_mat, text_color=DARK_TEXT, check_bg=ACTION_BLUE,
         check_fg=WHITE, h=0.36, z=0.06, depth=0.05, size=0.148, flat_pill=False):
    lbl = text(f"{name} label", label, "medium", size, text_color, (0, 0, 0))
    tw = width_of(lbl)
    pad_l, icon_d, gap, pad_r = 0.08, 0.22, 0.09, 0.17
    w = pad_l + icon_d + gap + tw + pad_r
    if flat_pill:
        pill = flat(name, rrect(w, h, h / 2, seg=16), pill_mat, loc=(x_left + w / 2, y_center, 0.01))
        fz = 0.002
    else:
        pill = solid(name, [rrect(w, h, h / 2, seg=16)], depth, 0.018, pill_mat)
        pill.location = (x_left + w / 2, y_center, z)
        fz = depth / 2 + 0.003
    ix = -w / 2 + pad_l + icon_d / 2
    flat(f"{name} check bg", circle_pts(icon_d / 2), emit_mat(check_bg), pill, (ix, 0, fz))
    check_icon(f"{name} check", icon_d * 0.62, emit_mat(check_fg), pill, (ix, 0, fz + 0.002))
    lbl.parent = pill
    lbl.location = (ix + icon_d / 2 + gap, -size * POPPINS_CAP / 2, fz)
    return pill, w


# ---------------------------------------------------------------- variants
def build_light():
    """Light glass look of the app's UI reference: soft blue page, navy/blue type."""
    background(
        stops=[(0.0, PAGE), (0.55, SOFT), (1.0, SOFT_STRONG)],
        direction=(0.45, -1.0),
        glows=[(2.9, 0.1, 3.0, WHITE, 0.7), (-4.6, 2.6, 2.6, WHITE, 0.5)],
        swooshes=[
            (8.2, 5.8, 4.6, 1.4, 0.6, "#CADFFF", 0.95, WHITE),
            (8.2, 5.8, 6.4, 0.9, 0.45, "#D3E5FF", 0.75, WHITE),
            (-7.5, -5.5, 4.0, 1.2, 0.6, "#CADFFF", 0.95, WHITE),
            (-7.5, -5.5, 5.6, 0.8, 0.4, "#D3E5FF", 0.7, WHITE),
        ],
        shadow=0.38,
    )
    setup_world(bpy.context.scene, strength=0.45, rot_z_deg=40)

    logo_mat = pbr_mat("Logo blue", LOGO_BLUE, rough=0.26, coat=1.0, coat_rough=0.04)
    card_mat = pbr_mat("Card white", WHITE, rough=0.34, coat=0.8, coat_rough=0.07)
    pill_mat = pbr_mat("Chip white", WHITE, rough=0.4, coat=0.5, coat_rough=0.1)

    build_logo(3.7, 0.32, 0.04, logo_mat, (2.95, 0.02, 0.7), rot(-8, 22, 0))
    code_card("Code card", (1.74, -1.42, 1.7), rot(-6, 16, 0), card_mat)
    password_card("Password card", (3.92, 1.6, 1.25), rot(-6, 16, 0), card_mat, scale=0.8)

    # text block, sizes are em; T = cap top of the first line (block is centred on the frame)
    text_block(-4.5, 0.6, 0.215, 1.4, (NAVY, ACTION_BLUE), TEXT,
               ("Offline 2FA codes and an encrypted", "password vault, kept on your phone."),
               ("No ads", "No account", "Works offline"),
               dict(pill_mat=pill_mat))

    area_light("Key", (-3.0, 4.5, 12.0), (2.0, -0.4, 0.6), 1400, 7.0)
    area_light("Fill", (7.0, -5.0, 9.0), (2.0, 0.0, 0.6), 400, 6.0)
    area_light("Rim", (7.5, 5.0, 2.2), (3.0, 0.2, 0.8), 380, 3.0)


def text_block(x0, S, s_tag, T, title_colors, tag_color, lines, chips, chip_kw, anchor_right=None):
    """Two-line title, two-line tagline and a chip row; returns the chip row's right edge."""
    y1 = T - S * POPPINS_CAP
    y2 = y1 - S * 1.12
    y3 = y2 - 0.6
    y4 = y3 - s_tag * 1.5
    yc = y4 - 0.6
    text("Title 1", "Salidumay", "bold", S, title_colors[0], (x0, y1, 0.01))
    text("Title 2", "Authenticator", "bold", S, title_colors[1], (x0, y2, 0.01))
    text("Tagline 1", lines[0], "medium", s_tag, tag_color, (x0, y3, 0.01))
    text("Tagline 2", lines[1], "medium", s_tag, tag_color, (x0, y4, 0.01))
    cx = x0
    for i, label in enumerate(chips):
        _, w = chip(f"Chip {i}", label, cx, yc, **chip_kw)
        cx += w + 0.14
    return cx - 0.14


def build_blue():
    """Brand-blue field, white ceramic logo on the left, white type on the right."""
    background(
        stops=[(0.0, BLUE_LIGHT), (0.5, ACTION_BLUE), (1.0, BLUE_DARK)],
        direction=(0.6, -1.0),
        glows=[(-2.95, 0.1, 3.3, "#6FA8FF", 0.55), (4.8, 2.6, 2.4, "#4F95FF", 0.4)],
        swooshes=[
            (-8.2, 5.8, 4.6, 1.4, 0.10, WHITE, 0.45, WHITE),
            (-8.2, 5.8, 6.4, 0.9, 0.07, WHITE, 0.3, WHITE),
            (7.5, -5.5, 4.0, 1.2, 0.10, WHITE, 0.45, WHITE),
            (7.5, -5.5, 5.6, 0.8, 0.07, WHITE, 0.3, WHITE),
        ],
        shadow=0.42,
    )
    setup_world(bpy.context.scene, strength=0.45, rot_z_deg=-40)

    logo_mat = pbr_mat("Logo white", "#E4ECFF", rough=0.28, coat=1.0, coat_rough=0.03)
    card_mat = pbr_mat("Card white", WHITE, rough=0.34, coat=0.8, coat_rough=0.07)
    pill_mat = emit_mat(WHITE, alpha=0.16)

    build_logo(3.4, 0.3, 0.04, logo_mat, (-2.75, 0.05, 0.7), rot(-8, -22, 0))
    code_card("Code card", (-1.78, -1.45, 1.7), rot(-6, -16, 0), card_mat)
    password_card("Password card", (-3.55, 1.62, 1.25), rot(-6, -16, 0), card_mat, scale=0.78)

    text_block(-0.02, 0.58, 0.21, 1.4, (WHITE, WHITE), SOFT,
               ("Offline 2FA codes and an encrypted", "password vault, kept on your phone."),
               ("No ads", "No account", "Works offline"),
               dict(pill_mat=pill_mat, text_color=WHITE, check_bg=WHITE, check_fg=ACTION_BLUE,
                    flat_pill=True))

    area_light("Key", (3.0, 4.5, 12.0), (-2.0, -0.4, 0.6), 1150, 7.0)
    area_light("Fill", (-7.0, -5.0, 9.0), (-2.0, 0.0, 0.6), 300, 6.0)
    area_light("Rim", (-7.5, 5.0, 2.2), (-3.0, 0.2, 0.8), 380, 3.0)


def build_dark():
    """Navy, centred logo with the two cards orbiting it and a one-line name."""
    background(
        stops=[(0.0, "#132C66"), (0.55, NAVY), (1.0, "#06112E")],
        direction=(0.3, -1.0),
        glows=[(0.0, 0.5, 3.6, ACTION_BLUE, 0.42), (0.0, 0.5, 1.9, BLUE_LIGHT, 0.22)],
        swooshes=[
            (-8.2, 5.8, 4.6, 1.4, 0.22, "#1B3F8F", 0.55, BLUE_LIGHT),
            (-8.2, 5.8, 6.4, 0.9, 0.14, "#1B3F8F", 0.35, BLUE_LIGHT),
            (8.2, -5.8, 4.6, 1.4, 0.22, "#1B3F8F", 0.55, BLUE_LIGHT),
            (8.2, -5.8, 6.4, 0.9, 0.14, "#1B3F8F", 0.35, BLUE_LIGHT),
        ],
        shadow=0.5,
    )
    setup_world(bpy.context.scene, strength=0.14, rot_z_deg=10)

    logo_mat = pbr_mat("Logo blue", LOGO_BLUE, rough=0.22, coat=1.0, coat_rough=0.03,
                       emission=LOGO_BLUE, emission_strength=0.22)
    card_mat = pbr_mat("Card dark", "#102049", rough=0.6, coat=0.12, coat_rough=0.2, spec=0.08)

    build_logo(2.8, 0.28, 0.035, logo_mat, (0.0, 0.48, 0.7), rot(-10, 14, 0))
    code_card("Code card", (-3.32, -0.3, 1.4), rot(-6, 18, 0), card_mat, scale=0.9, theme=DARK_UI)
    password_card("Password card", (3.42, 0.75, 1.2), rot(-6, -18, 0), card_mat, scale=0.88,
                  theme=DARK_UI)

    # one centred two-tone line + tagline
    S = 0.4
    a = text("Title 1", "Salidumay", "bold", S, WHITE, (0, 0, 0.01))
    b = text("Title 2", "Authenticator", "bold", S, "#7DAFFF", (0, 0, 0.01))
    wa, wb = width_of(a), width_of(b)
    gap = S * 0.28
    x = -(wa + gap + wb) / 2
    a.location = (x, -1.52, 0.01)
    b.location = (x + wa + gap, -1.52, 0.01)
    text("Tagline", "Offline 2FA codes and an encrypted password vault", "medium", 0.18,
         "#B8C6E0", (0, -1.95, 0.01), align_x="CENTER")

    area_light("Key", (0.0, 5.0, 12.0), (0.0, 0.0, 0.8), 900, 7.0)
    area_light("Rim L", (-7.0, 4.0, 2.0), (0.0, 0.5, 0.8), 520, 3.0, color="#9CC2FF")
    area_light("Rim R", (7.0, 4.0, 2.0), (0.0, 0.5, 0.8), 520, 3.0, color="#9CC2FF")
    area_light("Fill", (0.0, -6.0, 8.0), (0.0, 0.0, 0.8), 250, 6.0)


VARIANTS = {"light": build_light, "blue": build_blue, "dark": build_dark}


# ---------------------------------------------------------------- main
def main():
    scn = reset_scene()
    device = setup_render(scn, SAMPLES)
    setup_camera(scn)
    VARIANTS[VARIANT]()
    os.makedirs(os.path.join(OUT_DIR, "blender"), exist_ok=True)
    suffix = "-preview" if PREVIEW else ""
    png = os.path.join(OUT_DIR, f"feature-graphic-{VARIANT}{suffix}.png")
    if not PREVIEW:
        blend = os.path.join(OUT_DIR, "blender", f"feature-graphic-{VARIANT}.blend")
        bpy.ops.wm.save_as_mainfile(filepath=blend, compress=True)
        print("SAVED", blend)
    if not NO_RENDER:
        scn.render.filepath = png
        bpy.ops.render.render(write_still=True)
        print("RENDERED", png, "device", device, "samples", SAMPLES)


if __name__ == "__main__":  # promo_video.py imports the helpers above
    main()
