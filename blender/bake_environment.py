"""
Bakes the studio of Authenticator_Master.blend (LIGHTING collection softboxes + world
gradient) into an equirectangular HDR environment map for the website.

    blender -b blender/Authenticator_Master.blend -P blender/bake_environment.py

Every pixel direction is traced analytically against the emissive softbox planes and the
world gradient, so the map is exact, noise-free and already in three.js's equirectangular
convention (u = atan2(z, x) / 2pi + 0.5, v = asin(y) / pi + 0.5, Y up), seen from the
middle of the product set. Output: Radiance RGBE with run-length encoding.

Writes blender/textures/studio_env.hdr and web/public/assets/textures/studio.hdr,
plus blender/textures/studio_env_preview.png (tone-mapped, for checking).
"""
import math
import os
import shutil
import sys

import bpy
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import authlib as A  # noqa: E402

W, H = 1024, 512
SS = 2                        # supersampling per axis
ORIGIN = np.array([0.0, 0.0, 0.1])   # Blender coords: centre of the product set


def directions():
    h, w = H * SS, W * SS
    u = (np.arange(w) + 0.5) / w
    v = 1.0 - (np.arange(h) + 0.5) / h          # file row 0 is the top (v = 1)
    phi = (u - 0.5) * 2 * np.pi                  # atan2(z, x) in three.js
    lat = (v - 0.5) * np.pi
    phi, lat = np.meshgrid(phi, lat)
    x3 = np.cos(phi) * np.cos(lat)
    y3 = np.sin(lat)
    z3 = np.sin(phi) * np.cos(lat)
    # three (x, y, z) -> Blender (x, -z, y)
    return np.stack([x3, -z3, y3], -1)


def softboxes():
    out = []
    for ob in bpy.data.objects:
        if not ob.name.startswith(("Softbox_", "Rim_")) or ob.type != "MESH":
            continue
        nt = ob.active_material.node_tree
        em = next(n for n in nt.nodes if n.type == "EMISSION")
        color = np.array(em.inputs["Color"].default_value[:3]) * em.inputs["Strength"].default_value
        mw = ob.matrix_world
        xs = [v.co.x for v in ob.data.vertices]
        ys = [v.co.y for v in ob.data.vertices]
        sx = mw.col[0].xyz.length
        sy = mw.col[1].xyz.length
        out.append({
            "name": ob.name,
            "c": np.array(mw.translation),
            "ax": np.array(mw.col[0].xyz.normalized()),
            "ay": np.array(mw.col[1].xyz.normalized()),
            "n": np.array(mw.col[2].xyz.normalized()),
            "hw": (max(xs) - min(xs)) * sx / 2,
            "hh": (max(ys) - min(ys)) * sy / 2,
            "rgb": color,
        })
    return out


def world_color(d):
    """The world_gradient() node setup, evaluated on direction Z (Blender up)."""
    w = bpy.context.scene.world
    nt = w.node_tree
    mr = next(n for n in nt.nodes if n.type == "MAP_RANGE")
    ramp = next(n for n in nt.nodes if n.type == "VALTORGB")
    bg = next(n for n in nt.nodes if n.type == "BACKGROUND")
    f0, f1 = mr.inputs["From Min"].default_value, mr.inputs["From Max"].default_value
    fac = np.clip((d[..., 2] - f0) / (f1 - f0), 0, 1)
    els = sorted(ramp.color_ramp.elements, key=lambda e: e.position)
    pos = np.array([e.position for e in els])
    cols = np.array([e.color[:3] for e in els])
    rgb = np.stack([np.interp(fac, pos, cols[:, k]) for k in range(3)], -1)
    return rgb * bg.inputs["Strength"].default_value


def bake():
    d = directions()
    img = world_color(d)
    for sb in softboxes():
        denom = d @ sb["n"]
        t = ((sb["c"] - ORIGIN) @ sb["n"]) / np.where(np.abs(denom) < 1e-9, 1e-9, denom)
        p = ORIGIN + d * t[..., None]
        rel = p - sb["c"]
        lx = np.abs(rel @ sb["ax"]) / sb["hw"]
        ly = np.abs(rel @ sb["ay"]) / sb["hh"]
        # soft edge over the outer 6 % of the box, like a real diffuser
        edge = np.clip((1 - lx) / 0.06, 0, 1) * np.clip((1 - ly) / 0.06, 0, 1)
        mask = (t > 0) * edge
        img = img * (1 - mask[..., None]) + sb["rgb"] * mask[..., None]
    img = img.reshape(H, SS, W, SS, 3).mean(axis=(1, 3))
    return img.astype(np.float32)


def rgbe(img):
    m = img.max(axis=-1)
    mant, exp = np.frexp(m)
    scale = np.where(m > 1e-32, mant * 256.0 / np.where(m > 1e-32, m, 1), 0)
    out = np.zeros(img.shape[:2] + (4,), np.uint8)
    out[..., :3] = np.clip(img * scale[..., None], 0, 255).astype(np.uint8)
    out[..., 3] = np.where(m > 1e-32, exp + 128, 0).astype(np.uint8)
    return out


def rle_channel(row):
    out = bytearray()
    i, n = 0, len(row)
    while i < n:
        run = 1
        while i + run < n and run < 127 and row[i + run] == row[i]:
            run += 1
        if run >= 3:
            out += bytes((128 + run, row[i]))
            i += run
            continue
        j = i
        lit = []
        while j < n and len(lit) < 128:
            if j + 2 < n and row[j] == row[j + 1] == row[j + 2]:
                break
            lit.append(row[j])
            j += 1
        out += bytes((len(lit),)) + bytes(lit)
        i = j
    return out


def write_hdr(path, img):
    data = rgbe(img)
    with open(path, "wb") as f:
        f.write(b"#?RADIANCE\n# Authenticator studio, baked by blender/bake_environment.py\n")
        f.write(b"FORMAT=32-bit_rle_rgbe\n\n")
        f.write(f"-Y {H} +X {W}\n".encode())
        for y in range(H):
            f.write(bytes((2, 2, W >> 8, W & 255)))
            for ch in range(4):
                f.write(rle_channel(data[y, :, ch].tolist()))


def main():
    img = bake()
    os.makedirs(A.TEX_DIR, exist_ok=True)
    path = os.path.join(A.TEX_DIR, "studio_env.hdr")
    write_hdr(path, img)
    web = os.path.join(A.ROOT, "web", "public", "assets", "textures", "studio.hdr")
    os.makedirs(os.path.dirname(web), exist_ok=True)
    shutil.copyfile(path, web)
    # tone-mapped preview
    prev = bpy.data.images.new("env_preview", W, H, alpha=False)
    tm = img / (1 + img)
    srgb = np.where(tm <= 0.0031308, tm * 12.92, 1.055 * np.power(tm, 1 / 2.4) - 0.055)
    px = np.concatenate([srgb, np.ones((H, W, 1), np.float32)], -1)[::-1]
    prev.pixels.foreach_set(px.ravel())
    prev.filepath_raw = os.path.join(A.TEX_DIR, "studio_env_preview.png")
    prev.file_format = "PNG"
    prev.save()
    print("BAKED", path, os.path.getsize(path), "bytes; max radiance", float(img.max()))


main()
