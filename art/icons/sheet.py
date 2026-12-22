"""Contact sheet of rendered icons on a tray colour: $PY art/icons/sheet.py out.png icon.png ...  (looking aid, not shipped)"""
import sys
from PIL import Image
out, files = sys.argv[1], sys.argv[2:]
ims = [Image.open(f).convert('RGBA') for f in files]
W = 1500
x = y = rowh = 0
pos = []
for im in ims:
    if x + im.width + 12 > W:
        x, y, rowh = 0, y + rowh + 12, 0
    pos.append((x, y)); x += im.width + 12; rowh = max(rowh, im.height)
sheet = Image.new('RGBA', (W, y + rowh + 12), (58, 64, 62, 255))
for im, (px, py) in zip(ims, pos):
    sheet.alpha_composite(im, (px + 6, py + 6))
sheet.convert('RGB').save(out)
