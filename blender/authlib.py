"""
Shared helpers for the Authenticator website's Blender assets.

Imported by build_assets.py (models, animation clips, GLB export) and
render_fallbacks.py (Cycles poster renders, environment map). Blender 5.3.

Conventions
  * Units are metres, real-world scale (the phone is 74.5 x 162.5 x 8.8 mm).
  * Blender is Z-up; models face -Y (towards the front view). The glTF exporter turns
    this into Y-up facing +Z, which is three.js's default camera direction.
  * Mesh data carries its final orientation (transforms applied); object transforms are
    only used for pivots that animate (vault door, hinge, wheel, lid ...).
  * Materials are Principled BSDF only, so they export to glTF PBR plus the
    clearcoat / transmission / ior / emissive_strength extensions three.js reads.
"""
import math
import os

import bmesh
import bpy
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, ".."))
TEX_DIR = os.path.join(HERE, "textures")
EXPORT_DIR = os.path.join(HERE, "exports")
RENDER_DIR = os.path.join(HERE, "fallback-renders")
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")

FPS = 30

# ---------------------------------------------------------------- palette
# Brand values from the existing site (site/assets/site.css), the app theme and the
# logo, aligned with the redesign plan's tokens (#155EEF royal blue, #10214A navy,
# #78B3FF sky, #F0F8FF ice, #E5E4FF lavender).
ROYAL = "#155EEF"
LOGO_BLUE = "#1345F5"
ACTION_BLUE = "#1268FF"
BLUE_LIGHT = "#3D8BFF"
SKY = "#78B3FF"
ICE = "#F0F8FF"
LAVENDER = "#E5E4FF"
NAVY = "#10214A"
SILVER = "#D9DEE6"
CERAMIC = "#F4F7FC"


def lin(hexstr):
    h = hexstr.lstrip("#")
    out = []
    for i in (0, 2, 4):
        v = int(h[i:i + 2], 16) / 255.0
        out.append(((v + 0.055) / 1.055) ** 2.4 if v > 0.04045 else v / 12.92)
    return tuple(out)


def rgba(hexstr, a=1.0):
    return (*lin(hexstr), a)


# ---------------------------------------------------------------- scene / collections
def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scn = bpy.context.scene
    scn.unit_settings.system = "METRIC"
    scn.unit_settings.scale_length = 1.0
    scn.render.fps = FPS
    scn.frame_start = 0
    scn.frame_end = 120
    return scn


def collection(name, parent=None):
    col = bpy.data.collections.get(name) or bpy.data.collections.new(name)
    par = parent or bpy.context.scene.collection
    if col.name not in [c.name for c in par.children]:
        par.children.link(col)
    return col


def link(ob, col):
    col.objects.link(ob)
    return ob


def empty(name, col, loc=(0, 0, 0), parent=None, size=0.02):
    ob = bpy.data.objects.new(name, None)
    ob.empty_display_type = "PLAIN_AXES"
    ob.empty_display_size = size
    link(ob, col)
    if parent:
        ob.parent = parent
    ob.location = loc
    return ob


# ---------------------------------------------------------------- materials
_MATS = {}


def _principled(m):
    m.use_nodes = True
    nt = m.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    p = nt.nodes.new("ShaderNodeBsdfPrincipled")
    nt.links.new(p.outputs[0], out.inputs["Surface"])
    return nt, p


def brushed_normal_image(size=512, seed=7):
    """Brushed-metal normal map (streaks along U), generated once and saved as PNG."""
    path = os.path.join(TEX_DIR, "brushed_normal.png")
    name = "T_BrushedNormal"
    if name in bpy.data.images:
        return bpy.data.images[name]
    if os.path.exists(path):
        img = bpy.data.images.load(path)
        img.name = name
        img.colorspace_settings.name = "Non-Color"
        return img
    import numpy as np
    rng = np.random.default_rng(seed)
    # height: per-row noise, stretched along x with slow wobble, two octaves
    rows = rng.random((size, 1)) * 0.6 + rng.random((size, 1)) ** 3 * 0.4
    wobble = rng.random((size, 16))
    xs = np.linspace(0, 15, size)
    wob = np.stack([np.interp(xs, np.arange(16), wobble[i]) for i in range(size)])
    h = rows + 0.15 * wob
    # smooth across rows a little so streaks have width
    k = np.array([0.25, 0.5, 0.25])
    h = np.apply_along_axis(lambda c: np.convolve(np.pad(c, 1, mode="wrap"), k, "valid"), 0, h)
    dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * 0.5
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * 0.5
    strength = 2.2
    n = np.stack([-dx * strength, -dy * strength, np.ones_like(h)], -1)
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    rgb = n * 0.5 + 0.5
    rgba_ = np.concatenate([rgb, np.ones((size, size, 1))], -1).astype(np.float32)
    img = bpy.data.images.new(name, size, size, alpha=False, float_buffer=False)
    img.colorspace_settings.name = "Non-Color"
    img.pixels.foreach_set(rgba_[::-1].ravel())
    os.makedirs(TEX_DIR, exist_ok=True)
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    return img


def mat(name, base, rough=0.35, metallic=0.0, coat=0.0, coat_rough=0.06, transmission=0.0,
        ior=1.45, spec=0.5, emission=None, emission_strength=0.0, normal_strength=0.0,
        alpha=1.0):
    """One cached Principled material. normal_strength > 0 adds the brushed normal map."""
    if name in _MATS:
        return _MATS[name]
    m = bpy.data.materials.new(name)
    nt, p = _principled(m)
    p.inputs["Base Color"].default_value = rgba(base)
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
    if alpha < 1.0:
        p.inputs["Alpha"].default_value = alpha
        m.surface_render_method = "BLENDED"
    if normal_strength > 0:
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = brushed_normal_image()
        tex.interpolation = "Linear"
        nm = nt.nodes.new("ShaderNodeNormalMap")
        nm.inputs["Strength"].default_value = normal_strength
        nt.links.new(tex.outputs["Color"], nm.inputs["Color"])
        nt.links.new(nm.outputs["Normal"], p.inputs["Normal"])
    if transmission > 0:
        # Thin-walled glass reads better at this scale and matches three.js's default.
        try:
            m.use_transparency_overlap = True
        except AttributeError:
            pass
    _MATS[name] = m
    return m


def materials():
    """The shared material set (minimal count, reused by every asset)."""
    return {
        "blue": mat("M_AnodizedBlue", ROYAL, rough=0.30, metallic=1.0, normal_strength=0.12),
        "silver": mat("M_BrushedSilver", SILVER, rough=0.28, metallic=1.0, normal_strength=0.25),
        "ceramic": mat("M_CeramicWhite", CERAMIC, rough=0.38, coat=0.6, coat_rough=0.08),
        "glass": mat("M_GlassBlue", "#C9DDFF", rough=0.07, transmission=0.86, ior=1.45, coat=0.4),
        "frost": mat("M_GlassFrost", "#EAF3FF", rough=0.32, transmission=1.0, ior=1.45),
        "cube": mat("M_GlassCipher", "#6FA6FF", rough=0.12, transmission=0.92, ior=1.45,
                    emission=SKY, emission_strength=0.6),
        "black": mat("M_BlackGlass", "#0A0E18", rough=0.05, coat=1.0, coat_rough=0.02, spec=0.6),
        "back": mat("M_BackGlass", "#E8EEF8", rough=0.22, coat=1.0, coat_rough=0.12),
        "lens": mat("M_Lens", "#04060B", rough=0.02, coat=1.0, coat_rough=0.0, spec=0.8),
        "glow": mat("M_GlowBlue", BLUE_LIGHT, rough=0.4, emission=BLUE_LIGHT, emission_strength=6.0),
        "print": mat("M_Fingerprint", ROYAL, rough=0.35, emission=BLUE_LIGHT, emission_strength=2.5),
        "screen": mat("M_Screen", "#05070C", rough=0.05, emission="#000000", emission_strength=1.0),
        "flash": mat("M_Flash", "#FFF6E6", rough=0.3, emission="#FFF6E6", emission_strength=0.4),
    }


def screen_material(name, image_path):
    """Poster-only material: the real screenshot as emission under a glossy coat."""
    if name in _MATS:
        return _MATS[name]
    m = bpy.data.materials.new(name)
    nt, p = _principled(m)
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(image_path, check_existing=True)
    tex.interpolation = "Cubic"
    p.inputs["Base Color"].default_value = rgba("#000000")
    p.inputs["Roughness"].default_value = 0.4
    p.inputs["Coat Weight"].default_value = 1.0
    p.inputs["Coat Roughness"].default_value = 0.03
    nt.links.new(tex.outputs["Color"], p.inputs["Emission Color"])
    p.inputs["Emission Strength"].default_value = 1.0
    _MATS[name] = m
    return m


# ---------------------------------------------------------------- 2D outlines
def dedupe(pts, eps=1e-7):
    out = []
    for p in pts:
        if not out or (abs(p[0] - out[-1][0]) > eps or abs(p[1] - out[-1][1]) > eps):
            out.append(p)
    if len(out) > 1 and abs(out[0][0] - out[-1][0]) < eps and abs(out[0][1] - out[-1][1]) < eps:
        out.pop()
    return out


def rrect(w, h, r, seg=12, cx=0.0, cy=0.0):
    r = min(r, w / 2, h / 2)
    pts = []
    for qx, qy, a0 in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90),
                       (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(seg + 1):
            a = math.radians(a0 + 90 * i / seg)
            pts.append((cx + qx + r * math.cos(a), cy + qy + r * math.sin(a)))
    return dedupe(pts)


def circle_pts(r, n=64, cx=0.0, cy=0.0, a0=0.0):
    return [(cx + r * math.cos(a0 + 2 * math.pi * i / n), cy + r * math.sin(a0 + 2 * math.pi * i / n))
            for i in range(n)]


def chamfer_rect(w, h, c_top, c_bottom=0.0):
    """Rectangle with chamfered top (and optionally bottom) corners, CCW."""
    pts = [(w / 2, -h / 2 + c_bottom), (w / 2, h / 2 - c_top), (w / 2 - c_top, h / 2),
           (-w / 2 + c_top, h / 2), (-w / 2, h / 2 - c_top), (-w / 2, -h / 2 + c_bottom)]
    if c_bottom:
        pts += [(-w / 2 + c_bottom, -h / 2), (w / 2 - c_bottom, -h / 2)]
    return dedupe(pts)


# ---------------------------------------------------------------- meshes
ROT_FRONT = Matrix.Rotation(math.radians(90), 4, "X")   # XY outline -> XZ, extrusion -> -Y front


def finish(me, smooth_angle=35.0, smooth=True):
    if smooth:
        me.shade_smooth()
        me.set_sharp_from_angle(angle=math.radians(smooth_angle))
    else:
        me.shade_flat()
    return me


def box_uv(me, scale=12.0):
    """Box-projected UVs (for the tiling brushed normal map)."""
    if not me.uv_layers:
        me.uv_layers.new(name="UVMap")
    uv = me.uv_layers.active.data
    for poly in me.polygons:
        n = poly.normal
        ax = max(range(3), key=lambda i: abs(n[i]))
        for li in poly.loop_indices:
            co = me.vertices[me.loops[li].vertex_index].co
            if ax == 0:
                u, v = co.y, co.z
            elif ax == 1:
                u, v = co.x, co.z
            else:
                u, v = co.x, co.y
            uv[li].uv = (u * scale, v * scale)


def planar_uv(me, axes=(0, 2), bounds=None):
    """UVs spanning exactly 0..1 over the mesh bounds on two axes (screens, card faces)."""
    if not me.uv_layers:
        me.uv_layers.new(name="UVMap")
    a, b = axes
    cos = [v.co for v in me.vertices]
    if bounds is None:
        bounds = (min(c[a] for c in cos), max(c[a] for c in cos),
                  min(c[b] for c in cos), max(c[b] for c in cos))
    a0, a1, b0, b1 = bounds
    uv = me.uv_layers.active.data
    for li, loop in enumerate(me.loops):
        co = me.vertices[loop.vertex_index].co
        uv[li].uv = ((co[a] - a0) / (a1 - a0), (co[b] - b0) / (b1 - b0))


def mesh_object(name, me, col, material, parent=None, loc=(0, 0, 0)):
    ob = bpy.data.objects.new(name, me)
    link(ob, col)
    if isinstance(material, (list, tuple)):
        for mm in material:
            ob.data.materials.append(mm)
    else:
        ob.data.materials.append(material)
    if parent:
        ob.parent = parent
    ob.location = loc
    return ob


def solid_mesh(name, polys, depth, bevel, bevel_res=3, smooth_angle=35.0):
    """Extruded, bevelled solid from closed 2D outlines (curve -> mesh), z-centred."""
    cu = bpy.data.curves.new(name + "_c", "CURVE")
    cu.dimensions = "2D"
    cu.fill_mode = "BOTH"
    cu.extrude = max(depth / 2 - bevel, 0.0)
    cu.bevel_depth = bevel
    cu.bevel_resolution = bevel_res
    cu.offset = -bevel if bevel > 0 else 0.0
    for pts in polys:
        sp = cu.splines.new("POLY")
        sp.points.add(len(pts) - 1)
        for i, (x, y) in enumerate(pts):
            sp.points[i].co = (x, y, 0.0, 1.0)
        sp.use_cyclic_u = True
    tmp = bpy.data.objects.new(name + "_tmp", cu)
    bpy.context.scene.collection.objects.link(tmp)
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    me.name = name
    bpy.data.objects.remove(tmp)
    bpy.data.curves.remove(cu)
    # weld the seams curve->mesh leaves behind
    bm = bmesh.new()
    bm.from_mesh(me)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-6)
    bm.to_mesh(me)
    bm.free()
    return finish(me, smooth_angle)


def tube_mesh(name, paths, radius, closed=False, res=6, caps=True):
    """Round tubes along 3D polylines (fingerprint ridges, icon strokes)."""
    cu = bpy.data.curves.new(name + "_c", "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = radius
    cu.bevel_resolution = max(1, res // 2)
    cu.use_fill_caps = caps
    for pts in paths:
        sp = cu.splines.new("POLY")
        sp.points.add(len(pts) - 1)
        for i, p in enumerate(pts):
            sp.points[i].co = (p[0], p[1], p[2] if len(p) > 2 else 0.0, 1.0)
        sp.use_cyclic_u = closed
    tmp = bpy.data.objects.new(name + "_tmp", cu)
    bpy.context.scene.collection.objects.link(tmp)
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    me.name = name
    bpy.data.objects.remove(tmp)
    bpy.data.curves.remove(cu)
    return finish(me, 60)


def torus_mesh(name, R, r, seg=64, ring=12, a0=0.0, a1=2 * math.pi, clockwise_from_top=True):
    """Torus or torus arc in the XZ plane (facing -Y). UV.x runs 0..1 along the arc,
    starting at 12 o'clock and running clockwise as seen from the front, so a shader can
    reveal a countdown ring by comparing uv.x with the remaining fraction."""
    bm = bmesh.new()
    full = abs(a1 - a0) >= 2 * math.pi - 1e-6
    n = seg if full else max(2, int(seg * abs(a1 - a0) / (2 * math.pi)))
    cols = n if full else n + 1
    grid = []
    for i in range(cols):
        t = i / n
        a = a0 + (a1 - a0) * t
        # angle measured clockwise from top when seen from -Y: x = sin, z = cos
        ang = a if clockwise_from_top else -a
        c = Vector((math.sin(ang), 0.0, math.cos(ang)))
        row = []
        for j in range(ring):
            b = 2 * math.pi * j / ring
            p = c * (R + r * math.cos(b)) + Vector((0, r * math.sin(b), 0))
            row.append(bm.verts.new(p))
        grid.append(row)
    uv_layer = bm.loops.layers.uv.new("UVMap")
    for i in range(n):
        i2 = (i + 1) % cols if full else i + 1
        for j in range(ring):
            j2 = (j + 1) % ring
            f = bm.faces.new((grid[i][j], grid[i2][j], grid[i2][j2], grid[i][j2]))
            u0, u1 = i / n, (i + 1) / n
            for loop, (u, v) in zip(f.loops, ((u0, j / ring), (u1, j / ring),
                                             (u1, (j + 1) / ring), (u0, (j + 1) / ring))):
                loop[uv_layer].uv = (u, v)
    if not full:
        for row in (grid[0], grid[-1]):
            bm.faces.new(row if row is grid[-1] else list(reversed(row)))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    return finish(me, 80)


def cylinder_mesh(name, r, depth, seg=32, bevel=0.0, axis="Z"):
    me = solid_mesh(name, [circle_pts(r, seg)], depth, bevel, bevel_res=2)
    if axis == "Y":
        me.transform(ROT_FRONT)
    elif axis == "X":
        me.transform(Matrix.Rotation(math.radians(90), 4, "Y"))
    return me


def sphere_mesh(name, r, seg=16, rings=10):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=seg, v_segments=rings, radius=r)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    return finish(me, 80)


def flat_mesh(name, pts, y=0.0):
    """Single n-gon in the XZ plane facing -Y (card faces, screens), triangulated."""
    bm = bmesh.new()
    vs = [bm.verts.new((x, y, z)) for x, z in pts]
    f = bm.faces.new(vs)
    f.normal_update()
    if f.normal.y > 0:
        f.normal_flip()
    bmesh.ops.triangulate(bm, faces=bm.faces)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    return finish(me, smooth=False)


def merge_meshes(name, parts):
    """Join (mesh, Matrix) pairs into one mesh (same material)."""
    bm = bmesh.new()
    for me, mtx in parts:
        tmp = me.copy()
        tmp.transform(mtx)
        bm.from_mesh(tmp)
        bpy.data.meshes.remove(tmp)
    out = bpy.data.meshes.new(name)
    bm.to_mesh(out)
    bm.free()
    for me, _ in parts:
        if me.users == 0:
            bpy.data.meshes.remove(me)
    return finish(out, 35)


def displace(me, fn):
    for v in me.vertices:
        v.co = fn(v.co)
    me.update()
    return me


# ---------------------------------------------------------------- animation
def _fcurves(act):
    fc = getattr(act, "fcurves", None)
    if fc is not None:
        try:
            return list(fc)
        except TypeError:
            pass
    out = []
    for layer in getattr(act, "layers", []):
        for strip in layer.strips:
            for cb in getattr(strip, "channelbags", []):
                out.extend(cb.fcurves)
    return out


def animate(ob, clip, keys, interp="BEZIER"):
    """keys: [(frame, {"loc": (x,y,z), "rot": (deg,deg,deg), "scale": s or (x,y,z)})].
    Creates action <clip>_<object>, then moves it to an NLA track named <clip> so the
    glTF exporter merges every object's track of that name into one animation clip."""
    ob.animation_data_create()
    ob.animation_data.action = None
    rest = (ob.location.copy(), ob.rotation_euler.copy(), ob.scale.copy())
    for frame, k in keys:
        if "loc" in k:
            ob.location = k["loc"]
            ob.keyframe_insert("location", frame=frame)
        if "rot" in k:
            ob.rotation_euler = [math.radians(a) for a in k["rot"]]
            ob.keyframe_insert("rotation_euler", frame=frame)
        if "scale" in k:
            s = k["scale"]
            ob.scale = (s, s, s) if isinstance(s, (int, float)) else s
            ob.keyframe_insert("scale", frame=frame)
    act = ob.animation_data.action
    act.name = f"{clip}_{ob.name}"
    for fc in _fcurves(act):
        for kp in fc.keyframe_points:
            kp.interpolation = interp
            kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
    track = ob.animation_data.nla_tracks.new()
    track.name = clip
    strip = track.strips.new(clip, 0, act)
    strip.extrapolation = "HOLD"
    if hasattr(strip, "action_slot") and getattr(act, "slots", None):
        try:
            strip.action_slot = act.slots[0]
        except Exception:
            pass
    ob.animation_data.action = None
    ob.location, ob.rotation_euler, ob.scale = rest
    return act


def ease(t):
    return t * t * (3 - 2 * t)


# ---------------------------------------------------------------- lighting / render
def studio(col, strength=1.0, blue_rim=True):
    """High-key softbox studio as emissive planes: they light the posters, show up in
    reflections, and are what the equirectangular environment bake sees."""
    def softbox(name, size, loc, target, power, color="#FFFFFF"):
        me = bpy.data.meshes.new(name)
        bm = bmesh.new()
        w, h = size
        vs = [bm.verts.new((x, y, 0)) for x, y in ((-w / 2, -h / 2), (w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2))]
        bm.faces.new(vs)
        bm.to_mesh(me)
        bm.free()
        m = bpy.data.materials.new("L_" + name)
        m.use_nodes = True
        nt = m.node_tree
        for n in list(nt.nodes):
            nt.nodes.remove(n)
        out = nt.nodes.new("ShaderNodeOutputMaterial")
        e = nt.nodes.new("ShaderNodeEmission")
        e.inputs["Color"].default_value = rgba(color)
        e.inputs["Strength"].default_value = power * strength
        nt.links.new(e.outputs[0], out.inputs["Surface"])
        ob = mesh_object(name, me, col, m, loc=loc)
        d = Vector(target) - Vector(loc)
        ob.rotation_euler = d.to_track_quat("Z", "Y").to_euler()
        ob.visible_shadow = False
        return ob

    lights = [
        softbox("Softbox_Key", (0.9, 0.7), (-0.55, -0.7, 0.75), (0, 0, 0.1), 7.0),
        softbox("Softbox_Fill", (1.1, 0.6), (0.85, -0.55, 0.35), (0, 0, 0.1), 3.2),
        softbox("Softbox_Top", (1.2, 1.2), (0.0, 0.05, 1.1), (0, 0, 0.0), 4.5),
        softbox("Softbox_Front", (1.6, 0.35), (0.0, -1.2, 0.18), (0, 0, 0.12), 1.6),
    ]
    if blue_rim:
        lights += [
            softbox("Rim_Left", (0.12, 0.9), (-0.6, 0.55, 0.3), (0, 0, 0.12), 6.0, SKY),
            softbox("Rim_Right", (0.12, 0.9), (0.6, 0.55, 0.3), (0, 0, 0.12), 5.0, "#5D8DF7"),
        ]
    return lights


def world_gradient(scn, strength=0.75):
    """Ice-white to lavender sky; fills shadows and keeps glass from going grey."""
    w = bpy.data.worlds.new("W_Studio")
    scn.world = w
    w.use_nodes = True
    nt = w.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputWorld")
    bg = nt.nodes.new("ShaderNodeBackground")
    tc = nt.nodes.new("ShaderNodeTexCoord")
    sep = nt.nodes.new("ShaderNodeSeparateXYZ")
    ramp = nt.nodes.new("ShaderNodeValToRGB")
    mr = nt.nodes.new("ShaderNodeMapRange")
    mr.inputs["From Min"].default_value = -0.4
    mr.inputs["From Max"].default_value = 0.8
    # On the world, Generated coordinates are the ray direction: use its Z (up)
    nt.links.new(tc.outputs["Generated"], sep.inputs[0])
    nt.links.new(sep.outputs["Z"], mr.inputs["Value"])
    nt.links.new(mr.outputs["Result"], ramp.inputs["Fac"])
    cr = ramp.color_ramp
    cr.elements[0].position = 0.0
    cr.elements[0].color = rgba("#DADCF2")
    cr.elements[1].position = 1.0
    cr.elements[1].color = rgba("#FFFFFF")
    mid = cr.elements.new(0.45)
    mid.color = rgba(ICE)
    nt.links.new(ramp.outputs["Color"], bg.inputs["Color"])
    bg.inputs["Strength"].default_value = strength
    nt.links.new(bg.outputs[0], out.inputs["Surface"])
    return w


def setup_cycles(scn, samples=256, w=1200, h=1000, transparent=True):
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
    scn.cycles.adaptive_threshold = 0.01
    scn.cycles.use_denoising = True
    scn.cycles.max_bounces = 12
    scn.cycles.glossy_bounces = 6
    scn.cycles.transmission_bounces = 12
    scn.cycles.transparent_max_bounces = 12
    scn.cycles.sample_clamp_indirect = 6.0
    scn.render.resolution_x = w
    scn.render.resolution_y = h
    scn.render.resolution_percentage = 100
    scn.render.film_transparent = transparent
    scn.render.image_settings.file_format = "PNG"
    scn.render.image_settings.color_mode = "RGBA" if transparent else "RGB"
    scn.render.image_settings.color_depth = "8"
    scn.display_settings.display_device = "sRGB"
    try:
        scn.view_settings.view_transform = "Khronos PBR Neutral"
    except TypeError:
        scn.view_settings.view_transform = "Standard"
    scn.view_settings.look = "None"
    return device


# ---------------------------------------------------------------- three.js <-> Blender
# three.js (Y-up, +Z towards viewer) -> Blender (Z-up, -Y towards viewer):
#   (x, y, z)_three = (x, z, -y)_blender, so blender = (x, -z, y)
def three_to_blender(v):
    return Vector((v[0], -v[2], v[1]))


C_T2B = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))


def three_matrix(pos, rot_deg, scale):
    """World matrix of a three.js object (Euler XYZ, degrees) in Blender space."""
    from mathutils import Euler
    e = Euler([math.radians(a) for a in rot_deg], "XYZ")
    s = scale if isinstance(scale, (list, tuple)) else (scale, scale, scale)
    m = Matrix.Translation(Vector(pos)) @ e.to_matrix().to_4x4() @ Matrix.Diagonal((*s, 1.0))
    return C_T2B @ m @ C_T2B.inverted()
