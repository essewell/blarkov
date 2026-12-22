"""Look at raw sprite pairs: albedo and a normal/gloss view, magnified, on grey. python peek.py out.png zoom name..."""
import sys
from pathlib import Path
import numpy as np
from PIL import Image
ART = Path(__file__).resolve().parents[1]
out, zoom, names = sys.argv[1], int(sys.argv[2]), sys.argv[3:]
rows = []
for n in names:
    base = Path(n) if Path(n + '.a.png').exists() else ART / 'sprites' / n
    a = Image.open(f'{base}.a.png').convert('RGBA')
    s = Image.open(f'{base}.s.png').convert('RGBA')
    tiles = []
    for im in (a, s):
        bg = Image.new('RGBA', im.size, (110, 112, 108, 255))
        if im is s:
            alpha = a.getchannel('A')
            sv = np.asarray(s).copy(); sv[..., 3] = 255
            im = Image.fromarray(sv)
            bg.paste(im, mask=alpha)
        else:
            bg.alpha_composite(im)
        tiles.append(bg.resize((im.width * zoom, im.height * zoom), Image.NEAREST).convert('RGB'))
    rows.append(np.concatenate([np.asarray(t) for t in tiles], 1))
w = max(r.shape[1] for r in rows)
img = np.concatenate([np.pad(r, ((0, 6), (0, w - r.shape[1]), (0, 0)), constant_values=40) for r in rows], 0)
Image.fromarray(img).save(out); print(out, img.shape)
