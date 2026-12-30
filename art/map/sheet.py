"""Contact sheet of sprites over mid grey: python sheet.py out.png scale prefix [prefix ...]"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw
out, scale, prefixes = sys.argv[1], float(sys.argv[2]), sys.argv[3:]
root = Path(__file__).resolve().parents[1] / 'sprites'
files = sorted(f for p in prefixes for f in root.glob(p + '*.a.png'))
ims = [(f.name[:-6], Image.open(f).convert('RGBA')) for f in files]
cell = int(max(max(i.size) for _, i in ims) * scale) + 12
cols = max(1, min(6, 1500 // cell))
rows = (len(ims) + cols - 1) // cols
sheet = Image.new('RGBA', (cols * cell, rows * (cell + 14)), (110, 108, 100, 255))
d = ImageDraw.Draw(sheet)
for n, (name, im) in enumerate(ims):
    im = im.resize((int(im.width * scale), int(im.height * scale)), Image.LANCZOS)
    x, y = (n % cols) * cell, (n // cols) * (cell + 14)
    sheet.alpha_composite(im, (x + 6, y + 14))
    d.text((x + 4, y + 1), name, fill=(240, 240, 230, 255))
sheet.convert('RGB').save(out)
print(len(ims), sheet.size)
