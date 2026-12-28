"""
Prepare the real app screenshots used as phone-screen textures.

Input: 1080 x 2400 PNG captures from the Android emulator (Medium Phone, API 36.1)
running the release app 1.0.1 with fictional demo data only (Northwind Bank, Acme Mail,
Contoso Cloud, Lumen Chat; vault items Atlas Cloud, Nexus Mail, Orbit Store, Pioneer ID,
"Personal" identity, "Router setup" note). The status bar was put in demo mode (12:30,
full battery).

The only edit: two notification icons and the "3G" network label that demo mode would
not hide are painted over with the status bar's own background, interpolated per row
from the pixels on either side. The app's interface itself is untouched.

    python blender/tools/prepare_screens.py <capture-dir>

Writes blender/textures/screens/<name>.png (lossless sources, not shipped). The website's
WebP copies are made by `npm run screens` in web/.
"""
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "textures", "screens")
SCREENS = ["twofa", "passwords", "category", "settings", "backup"]

# (x0, x1) spans in the 64 px status bar to repaint, at 1080 px width.
SPANS = [(148, 264), (803, 866)]
BAR_H = 66


def repaint(im):
    px = im.load()
    for x0, x1 in SPANS:
        for y in range(BAR_H):
            a = px[x0 - 2, y]
            b = px[x1 + 2, y]
            for x in range(x0, x1 + 1):
                t = (x - x0) / (x1 - x0)
                px[x, y] = tuple(round(a[i] * (1 - t) + b[i] * t) for i in range(3))
    return im


def main():
    src = sys.argv[1]
    os.makedirs(OUT, exist_ok=True)
    for name in SCREENS:
        im = Image.open(os.path.join(src, name + ".png")).convert("RGB")
        assert im.size == (1080, 2400), (name, im.size)
        repaint(im).save(os.path.join(OUT, name + ".png"), optimize=True)
        print("wrote", name)


if __name__ == "__main__":
    main()
