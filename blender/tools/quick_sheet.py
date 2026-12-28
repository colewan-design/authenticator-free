"""Contact sheet of blender/fallback-renders/quick/*.png on the page colour, with a frame line."""
import os, sys
from PIL import Image, ImageDraw
d = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "fallback-renders", "quick")
names = ["hero", "twofa", "passwords", "privacy", "security", "backup", "download"]
ims = [Image.open(os.path.join(d, n + ".png")) for n in names if os.path.exists(os.path.join(d, n + ".png"))]
w, h = ims[0].size
sheet = Image.new("RGB", (4 * (w + 8), 2 * (h + 8)), "white")
for i, im in enumerate(ims):
    bg = Image.new("RGBA", im.size, (234, 240, 253, 255)); bg.alpha_composite(im)
    x, y = (i % 4) * (w + 8) + 4, (i // 4) * (h + 8) + 4
    sheet.paste(bg.convert("RGB"), (x, y))
    ImageDraw.Draw(sheet).rectangle([x - 1, y - 1, x + w, y + h], outline=(255, 80, 80))
sheet.save(sys.argv[1]); print(sys.argv[1])
