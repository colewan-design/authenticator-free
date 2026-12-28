"""Contact sheet of screenshots (look development): python -I scripts/sheet.py <dir> <out.png> [cols] [thumb_w]"""
import glob
import os
import sys

from PIL import Image

src, out = sys.argv[1], sys.argv[2]
cols = int(sys.argv[3]) if len(sys.argv) > 3 else 2
tw = int(sys.argv[4]) if len(sys.argv) > 4 else 720
files = sorted(glob.glob(os.path.join(src, "*.png")), key=os.path.getmtime)
ims = [Image.open(f).convert("RGB") for f in files]
th = round(tw * ims[0].height / ims[0].width)
rows = (len(ims) + cols - 1) // cols
sheet = Image.new("RGB", (cols * tw, rows * th), "white")
for i, im in enumerate(ims):
    sheet.paste(im.resize((tw, th)), ((i % cols) * tw, (i // cols) * th))
sheet.save(out)
print(out, [os.path.basename(f) for f in files])
