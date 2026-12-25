"""Render what is in the scene to the two-image sprite or ground format (docs/ARCHITECTURE.md).

Exactness: materials write base color, bumped world normal and gloss to AOVs. An AOV is the raw shader value at the
first hit, so no light, view transform or denoiser can touch it. Frames are rendered 4x larger with a box filter and
averaged down in linear light, then color is encoded to sRGB and surface data is stored as it is.
"""
import json
import math
import os
from pathlib import Path

import bpy
import numpy as np
import OpenImageIO as oiio
from mathutils import Euler, Matrix, Vector

ROOT = Path(__file__).resolve().parents[2]
SPRITES = ROOT / 'art' / 'sprites'          # committed sprite sources, input of tools/pack-sprites.py
ICONS = ROOT / 'art' / 'icons'              # committed icon sources
SCRATCH = ROOT / 'art-build'                # ignored by git
SUPER = 4                                   # render this many times larger, then reduce
MARGIN = 3                                  # empty pixels kept round a sprite before trimming
AO_MAX = 0.35                               # art bible: contact occlusion at most 35% dark
VALUE = (0.12, 0.80)                        # art bible: albedo brightness range (sRGB)
SATURATION = 0.40                           # art bible: HSL saturation under 45%, kept a little below it
SKIRT = 0.045                               # width of the contact skirt in metres
CAMERA_Z = 50.0


def reset(samples=12, seed=1):
    """Empty scene, set up for Cycles on OptiX. Call first in every script."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = 'CYCLES'
    prefs = bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type = 'OPTIX'
    prefs.get_devices()
    for d in prefs.devices:
        d.use = d.type == 'OPTIX'
    s.cycles.device = 'GPU' if any(d.use for d in prefs.devices) else 'CPU'
    if s.cycles.device == 'CPU':
        print('WARNING: no OptiX device, rendering on the CPU')
    c = s.cycles
    c.samples, c.use_adaptive_sampling, c.use_denoising, c.seed = samples, False, False, seed
    c.max_bounces = 0
    c.pixel_filter_type = 'BOX'
    s.render.film_transparent = True
    s.view_settings.view_transform = 'Standard'
    s.world = bpy.data.worlds.new('none')
    for name in ('albedo', 'nrm', 'mat'):
        a = s.view_layers[0].aovs.add()
        a.name, a.type = name, 'COLOR'
    return s


def clear():
    """Remove all objects but keep materials and render settings, to build the next sprite."""
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    for block in (bpy.data.meshes, bpy.data.cameras, bpy.data.lights):
        for d in list(block):
            if d.users == 0:
                block.remove(d)


def _visible(o):
    return o.type == 'MESH' and not o.hide_render and o.visible_camera and len(o.data.vertices)


def bounds():
    """World bounds of all visible meshes: (x0, y0, x1, y1)."""
    bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get()
    lo, hi = np.full(2, np.inf), np.full(2, -np.inf)
    for o in filter(_visible, bpy.context.scene.objects):
        e = o.evaluated_get(dg)
        c = np.empty(len(e.data.vertices) * 3, np.float32)
        e.data.vertices.foreach_get('co', c)
        m = np.array(e.matrix_world)
        c = c.reshape(-1, 3) @ m[:2, :3].T + m[:2, 3]
        lo, hi = np.minimum(lo, c.min(0)), np.maximum(hi, c.max(0))
    if lo[0] > hi[0]:
        raise ValueError('nothing visible to render')
    return (*lo.tolist(), *hi.tolist())


def _camera(cx, cy, w, h):
    s = bpy.context.scene
    if s.camera is None:
        cam = bpy.data.cameras.new('cam')
        cam.type, cam.clip_end = 'ORTHO', 2 * CAMERA_Z
        s.camera = bpy.data.objects.new('cam', cam)
        s.collection.objects.link(s.camera)
    s.camera.location = (cx, cy, CAMERA_Z)
    s.camera.data.sensor_fit = 'AUTO'            # ortho_scale is then the longer side
    s.camera.data.ortho_scale = max(w, h)


def _passes(w, h, ss):
    """Render w x h final pixels. Returns premultiplied float arrays: alpha, albedo, nrm, mat."""
    r = bpy.context.scene.render
    r.resolution_x, r.resolution_y, r.resolution_percentage = w * ss, h * ss, 100
    f = r.image_settings
    f.media_type = 'MULTI_LAYER_IMAGE'
    f.file_format, f.color_depth = 'OPEN_EXR_MULTILAYER', '32'
    SCRATCH.mkdir(exist_ok=True)
    path = SCRATCH / f'_pass_{os.getpid()}.exr'
    r.filepath, r.use_file_extension = str(path), False
    bpy.ops.render.render(write_still=True)
    layers, names = [], []                       # Blender writes one EXR part per pass
    for i in range(oiio.ImageBuf(str(path)).nsubimages):
        buf = oiio.ImageBuf(str(path), i, 0)
        names += [n.lower() for n in buf.spec().channelnames]
        layers.append(np.asarray(buf.get_pixels(oiio.FLOAT)).reshape(h * ss, w * ss, -1))
    del buf
    px = np.concatenate(layers, -1)
    path.unlink()

    def pick(layer, options):
        for chans in options:
            idx = [[i for i, n in enumerate(names) if n.endswith(f'{layer}.{c}')] for c in chans]
            if all(idx):
                return px[..., [i[0] for i in idx]]
        raise RuntimeError(f'pass {layer} missing, file has {names}')

    out = {'alpha': pick('combined', ['a'])}
    out.update({k: pick(k, ['rgb', 'xyz']) for k in ('albedo', 'nrm', 'mat')})
    return {k: v.reshape(h, ss, w, ss, -1).mean((1, 3)) for k, v in out.items()}


def _srgb(x):
    x = np.clip(x, 0, 1)
    return np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(x, 1 / 2.4) - 0.055)


def _blur(a, r, times=2):
    for _ in range(times):
        for ax in (0, 1):
            q = np.pad(a, [(r, r) if i == ax else (0, 0) for i in (0, 1)])
            a = sum(np.roll(q, k, ax) for k in range(-r, r + 1)) / (2 * r + 1)
            a = a[r:-r] if ax == 0 else a[:, r:-r]
    return a


def limit_albedo(c, reserved=False):
    """Hold sRGB albedo inside the art bible's brightness and saturation limits.
    reserved=True lets Signal, Arterial and Lamp keep their full saturation."""
    if not reserved:
        hi, lo = c.max(-1, keepdims=True), c.min(-1, keepdims=True)
        mid = (hi + lo) / 2
        sat = (hi - lo) / np.maximum(1 - np.abs(2 * mid - 1), 1e-4)
        c = mid + (c - mid) * np.minimum(1, SATURATION / np.maximum(sat, 1e-4))
    y = (c * (0.2126, 0.7152, 0.0722)).sum(-1, keepdims=True)
    c = c * np.where(y > VALUE[1], VALUE[1] / np.maximum(y, 1e-4), 1)
    return np.clip(np.where(y < VALUE[0], c + (VALUE[0] - y), c), 0, 1)


def _images(p, ppt, contact, edge, reserved):
    a = np.clip(p['alpha'], 0, 1)
    div = np.maximum(a, 1e-4)
    mat = p['mat'] / div
    # An ordinary inside corner has an occlusion of about 0.5, which already earns most of the allowed darkening.
    t = np.clip((mat[..., 2:3] - 0.3) / 0.65, 0, 1)
    dark = 1 - AO_MAX * (1 - t * t * (3 - 2 * t))
    if edge > 0:                                    # darkened contact line just inside the outline
        near = _blur(a[..., 0], max(1, round(ppt / 100)))[..., None]
        dark = np.minimum(dark, 1 - edge * np.clip((1 - near) * 2, 0, 1))
    color = limit_albedo(_srgb(p['albedo'] / div) * dark, reserved)

    n = p['nrm'] / div
    n = n / np.maximum(np.linalg.norm(n, axis=-1, keepdims=True), 1e-4)
    # 128 is exactly zero, so flat ground stays flat. Image y runs down, world y runs north.
    xy = (np.round(n[..., :2] * (127, -127)) + 128) / 255
    surf = np.concatenate([xy, np.clip(mat[..., :2], 0, 1)], -1)
    surf = np.where(a > 1e-3, surf, (128 / 255, 128 / 255, 0, 0))

    if contact > 0:                                 # soft dark skirt on the ground outside the outline
        halo = _blur(a[..., 0], max(1, round(ppt * SKIRT / 2)))[..., None]
        total = a + np.clip(halo * 1.8, 0, 1) * contact * (1 - a)
        color = np.where(total > 1e-4, color * a / np.maximum(total, 1e-4), color)
        surf[..., 2:] *= a / np.maximum(total, 1e-4)
        a = total
    return np.concatenate([color, a], -1), surf


def _write(path, img):
    """8-bit PNG with straight alpha, values stored exactly as given."""
    path.parent.mkdir(parents=True, exist_ok=True)
    px = np.ascontiguousarray(np.round(np.clip(img, 0, 1) * 255).astype(np.uint8))
    spec = oiio.ImageSpec(px.shape[1], px.shape[0], px.shape[2], oiio.UINT8)
    spec.attribute('oiio:UnassociatedAlpha', 1)
    spec.attribute('png:compressionLevel', 9)
    out = oiio.ImageOutput.create(str(path))
    if not out or not out.open(str(path), spec) or not out.write_image(px) or not out.close():
        raise IOError(f'cannot write {path}: {out.geterror() if out else oiio.geterror()}')


def sprite(name, ppt=128, height=1.0, anchors=None, pivot=(0.0, 0.0), contact=0.3, edge=0.3, reserved=False,
           area=None, extra=None, out=SPRITES, ss=SUPER):
    """Render the scene as sprite `name`, for example 'prop/oil_drum'.

    height   metres above the ground, used for its cast shadow
    pivot    world (x, y) of the sprite's origin. It always lands on a pixel corner
    anchors  {name: (x, y)} in tiles from the pivot, +x right, +y DOWN, facing east
    contact  strength of the soft dark skirt on the ground. Use 0 for anything held, worn or in the air
    edge     strength of the 2 to 3 px darkened line inside the outline
    area     (x0, y0, x1, y1) to render instead of everything visible
    Writes <name>.a.png, <name>.s.png and <name>.json. Returns the sidecar dict.
    """
    if not (0 <= contact <= AO_MAX and 0 <= edge <= AO_MAX):
        raise ValueError(f'contact and edge must be 0..{AO_MAX}')
    x0, y0, x1, y1 = area or bounds()
    pad = MARGIN + (math.ceil(ppt * SKIRT) * 2 if contact else 0)
    l, r = math.floor((x0 - pivot[0]) * ppt) - pad, math.ceil((x1 - pivot[0]) * ppt) + pad
    t, b = math.floor((pivot[1] - y1) * ppt) - pad, math.ceil((pivot[1] - y0) * ppt) + pad
    w, h = r - l, b - t
    _camera(pivot[0] + (l + r) / 2 / ppt, pivot[1] - (t + b) / 2 / ppt, w / ppt, h / ppt)
    albedo, surf = _images(_passes(w, h, ss), ppt, contact, edge, reserved)
    on = np.argwhere(albedo[..., 3] > 1 / 255)
    if not len(on):
        raise ValueError(f'{name}: rendered empty')
    (ya, xa), (yb, xb) = np.maximum(on.min(0) - 1, 0), on.max(0) + 2
    albedo, surf = albedo[ya:yb, xa:xb], surf[ya:yb, xa:xb]
    side = {'name': name, 'w': albedo.shape[1], 'h': albedo.shape[0], 'px': float(-l - xa), 'py': float(-t - ya),
            'ppt': ppt, 'height': height, 'anchors': {k: list(v) for k, v in (anchors or {}).items()}, **(extra or {})}
    base = Path(out) / name
    _write(base.with_name(base.name + '.a.png'), albedo)
    _write(base.with_name(base.name + '.s.png'), surf)
    base.with_name(base.name + '.json').write_text(json.dumps(side, indent=1) + '\n', newline='\n')
    print(f'sprite {name}: {side["w"]}x{side["h"]} pivot {side["px"]:g},{side["py"]:g}')
    return side


def anim(name, frames, pose, fps=30, loop=True, anchors=None, **kw):
    """Render `name#00`, `name#01`... pose(i, i / frames) moves things before each frame.
    anchors may be a dict or a function of (i, i / frames). Other arguments go to sprite()."""
    for i in range(frames):
        pose(i, i / frames)
        a = anchors(i, i / frames) if callable(anchors) else anchors
        sprite(f'{name}#{i:02d}', anchors=a, extra={'fps': fps, 'loop': loop}, **kw)


def ground(path, area, ppt=64, ss=SUPER):
    """Render a rectangle of terrain (x0, y0, x1, y1) to opaque <path>.a.png and <path>.s.png. Build geometry past
    the edges, so occlusion and overhangs are right at chunk seams. Every pixel must be covered."""
    x0, y0, x1, y1 = area
    w, h = round((x1 - x0) * ppt), round((y1 - y0) * ppt)
    _camera((x0 + x1) / 2, (y0 + y1) / 2, w / ppt, h / ppt)
    p = _passes(w, h, ss)
    bare = int((p['alpha'] < 0.99).sum())
    if bare:
        raise ValueError(f'{path}: {bare} pixels have no ground under them')
    albedo, surf = _images(p, ppt, 0, 0, False)
    path = Path(path)
    _write(path.with_name(path.name + '.a.png'), albedo[..., :3])
    surf[..., 3] = 1
    _write(path.with_name(path.name + '.s.png'), surf)
    print(f'ground {path.name}: {w}x{h}')


def floor(z=0.0):
    """An unseen floor, so occlusion darkens the foot of a sprite as if it stood on the ground."""
    me = bpy.data.meshes.new('floor')
    me.from_pydata([(-50, -50, z), (50, -50, z), (50, 50, z), (-50, 50, z)], [], [(0, 1, 2, 3)])
    o = bpy.data.objects.new('floor', me)
    o.visible_camera = False
    bpy.context.scene.collection.objects.link(o)
    return o


def icon(item, cells, tilt=0.0, turn=0.0, fill=0.88, cell_px=128, samples=128, out=ICONS, exposure=1.0):
    """Lit item icon, transparent <item>.png at 128 px per grid cell, light from the top left.
    cells is (columns, rows). tilt 25 for objects, 0 for guns. turn spins the thing first, in degrees.
    exposure scales the lights; below 1 for dark kit that would otherwise read pale."""
    s = bpy.context.scene
    hidden = [o for o in s.objects if o.type == 'MESH' and not o.visible_camera and not o.hide_render]
    roots = [(o, o.matrix_world.copy()) for o in s.objects if o.parent is None and o.type in ('MESH', 'EMPTY')]
    turned = Euler((math.radians(-tilt), 0, 0)).to_matrix().to_4x4() @ Matrix.Rotation(math.radians(turn), 4, 'Z')
    old = s.cycles.samples, s.cycles.max_bounces, s.cycles.pixel_filter_type
    lights = []
    try:
        for o in hidden:
            o.hide_render = True
        for o, m in roots:
            o.matrix_world = turned @ m
        x0, y0, x1, y1 = bounds()
        w, h = cells[0] * cell_px, cells[1] * cell_px
        ppm = min(w * fill / (x1 - x0), h * fill / (y1 - y0))
        mid, size = Vector(((x0 + x1) / 2, (y0 + y1) / 2, 0)), max(x1 - x0, y1 - y0)
        _camera(mid.x, mid.y, w / ppm, h / ppm)
        for pos, watts, wide, color in (((-1.4, 1.5, 1.5), 135, 0.7, (1, 0.95, 0.88)),
                                        ((1.6, -0.8, 1.0), 22, 1.2, (0.75, 0.87, 1))):
            light = bpy.data.lights.new('icon', 'AREA')
            light.energy, light.size, light.color = watts * exposure * size * size, wide * size, color
            o = bpy.data.objects.new('icon', light)
            o.location = mid + Vector(pos) * size
            o.rotation_euler = (mid - o.location).to_track_quat('-Z', 'Y').to_euler()
            s.collection.objects.link(o)
            lights.append(o)
        bg = next(n for n in s.world.node_tree.nodes if n.type == 'BACKGROUND')
        bg.inputs[0].default_value, bg.inputs[1].default_value = (0.75, 0.85, 0.9, 1), 0.32 * exposure
        s.cycles.samples, s.cycles.max_bounces, s.cycles.pixel_filter_type = samples, 4, 'BLACKMAN_HARRIS'
        r = s.render
        r.resolution_x, r.resolution_y, r.resolution_percentage = w, h, 100
        r.image_settings.media_type = 'IMAGE'
        r.image_settings.file_format, r.image_settings.color_mode, r.image_settings.color_depth = 'PNG', 'RGBA', '8'
        path = Path(out) / f'{item}.png'
        path.parent.mkdir(parents=True, exist_ok=True)
        r.filepath = str(path)
        bpy.ops.render.render(write_still=True)
        bg.inputs[1].default_value = 0
    finally:
        s.cycles.samples, s.cycles.max_bounces, s.cycles.pixel_filter_type = old
        for o in lights:
            bpy.data.objects.remove(o)
        for o in hidden:
            o.hide_render = False
        for o, m in roots:
            o.matrix_world = m
    print(f'icon {item}: {w}x{h}')
