"""Stitch baked chunks into one picture: python mosaic.py <dir> <layer.a|layer.s> <out.png> [scale]"""
import sys
from pathlib import Path
from PIL import Image
d, kind, out = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
scale = float(sys.argv[4]) if len(sys.argv) > 4 else 1.0
files = {tuple(map(int, f.name.split('.')[0].split('_'))): f for f in d.glob(f'*.{kind.split(".")[-1]}.png')}
xs, ys = [k[0] for k in files], [k[1] for k in files]
img = Image.new('RGBA', ((max(xs) - min(xs) + 1) * 512, (max(ys) - min(ys) + 1) * 512))
for (cx, cy), f in files.items():
    img.paste(Image.open(f).convert('RGBA'), ((cx - min(xs)) * 512, (cy - min(ys)) * 512))
if scale != 1:
    img = img.resize((int(img.width * scale), int(img.height * scale)), Image.LANCZOS)
img.save(out)
print(img.size)
