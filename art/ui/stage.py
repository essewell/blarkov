"""Lit pictures for the interface: a real camera and real light, unlike the flat sprite render in art/lib/render.py.

    from stage import *
    start(2560, 1090)
    camera((0, -5, 1.5), (0, 2, 1.2), width=7.6)
    light('POINT', (0, 0, 2), 100, hexc('#FFB765')); shot('title/full')

Renders are linear and go to art-build/ui/<name>.npy. art/ui/finish.py (normal Python) grades them and writes WebP.
Set UI_SCALE=0.35 UI_SAMPLES=48 for a quick look.
"""
import math
import os
import sys
from pathlib import Path

import bpy
import numpy as np
import OpenImageIO as oiio
from bpy_extras.object_utils import world_to_camera_view
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from lib import fields, mats, model, render  # noqa: E402,F401
from lib.mats import PAL, Surf  # noqa: E402,F401
from lib.nodes import hexc, shade  # noqa: E402,F401

SCALE = float(os.environ.get('UI_SCALE', 1))
SAMPLES = int(os.environ.get('UI_SAMPLES', 256))
RAW = render.SCRATCH / 'ui'
V = Vector


def start(w, h, bounces=6):
    s = render.reset(SAMPLES)
    c = s.cycles
    c.use_adaptive_sampling, c.adaptive_threshold = True, 0.01
    c.use_denoising, c.denoiser = True, 'OPENIMAGEDENOISE'
    c.max_bounces, c.diffuse_bounces, c.glossy_bounces, c.transparent_max_bounces = bounces, bounces, 4, 16
    c.pixel_filter_type = 'BLACKMAN_HARRIS'
    c.sample_clamp_indirect = 6
    s.render.resolution_x, s.render.resolution_y = round(w * SCALE), round(h * SCALE)
    s.render.resolution_percentage = 100
    return s


def world(color=(0, 0, 0), strength=0.0):
    bg = next(n for n in bpy.context.scene.world.node_tree.nodes if n.type == 'BACKGROUND')
    bg.inputs[0].default_value, bg.inputs[1].default_value = (*color, 1), strength
    return bg


def camera(at, look, width, shift=(0, 0), fstop=None, focus=None):
    """width is how many metres across the picture is at the distance of look."""
    s = bpy.context.scene
    cam = bpy.data.cameras.new('cam')
    o = bpy.data.objects.new('cam', cam)
    s.collection.objects.link(o)
    o.location = at
    d = V(look) - V(at)
    o.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler()
    cam.sensor_fit, cam.sensor_width = 'HORIZONTAL', 36
    cam.lens = 36 * d.length / width
    cam.clip_start, cam.clip_end = 0.05, 4000
    cam.shift_x, cam.shift_y = shift
    if fstop:
        cam.dof.use_dof, cam.dof.aperture_fstop, cam.dof.focus_distance = True, fstop, focus or d.length
    s.camera = o
    return o


def light(kind, at, watts, color, size=0.1, look=None, group='lamp', size_y=None, spot=60, blend=0.5):
    """group lets lights_on() switch lights, so lamp light and window light become separate layers."""
    d = bpy.data.lights.new(group, kind)
    d.energy, d.color = watts, color
    if kind == 'AREA':
        d.size = size
        if size_y:
            d.shape, d.size_y = 'RECTANGLE', size_y
    elif kind == 'SUN':
        d.angle = size
    else:
        d.shadow_soft_size = size
    if kind == 'SPOT':
        d.spot_size, d.spot_blend = math.radians(spot), blend
    o = bpy.data.objects.new(group, d)
    o['group'] = group
    o.location = at
    if look is not None:
        o.rotation_euler = (V(look) - V(at)).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.scene.collection.objects.link(o)
    return o


def emission(name, color, strength, group='lamp'):
    """A glowing surface: lamp flame, embers, a dial. Follows its light group."""
    m = bpy.data.materials.new(name)
    m.node_tree.nodes.clear()
    e = m.node_tree.nodes.new('ShaderNodeEmission')
    e.inputs[0].default_value, e.inputs[1].default_value = (*color[:3], 1), strength
    out = m.node_tree.nodes.new('ShaderNodeOutputMaterial')
    m.node_tree.links.new(e.outputs[0], out.inputs[0])
    m['group'], m['strength'] = group, strength
    return m


def glass(rough=0.02, tint=(0.8, 0.88, 0.86)):
    m = bpy.data.materials.new('clear')
    nt = m.node_tree
    nt.nodes.clear()
    gl, tr, mix, fr, out = (nt.nodes.new(k) for k in (
        'ShaderNodeBsdfAnisotropic', 'ShaderNodeBsdfTransparent', 'ShaderNodeMixShader', 'ShaderNodeLayerWeight',
        'ShaderNodeOutputMaterial'))
    gl.inputs['Roughness'].default_value = rough
    tr.inputs[0].default_value = (*tint, 1)
    fr.inputs[0].default_value = 0.2
    nt.links.new(fr.outputs['Fresnel'], mix.inputs[0])
    nt.links.new(tr.outputs[0], mix.inputs[1])
    nt.links.new(gl.outputs[0], mix.inputs[2])
    nt.links.new(mix.outputs[0], out.inputs[0])
    return m


def tag(name, build, *args):
    """Everything build(*args) adds to the scene carries the tag, so show() can swap it."""
    before = set(bpy.context.scene.objects)
    build(*args)
    for o in bpy.context.scene.objects:
        if o not in before:
            o['tag'] = name


def show(tags):
    """Render everything untagged, plus the objects whose tag is in tags. Call before lights_on()."""
    for o in bpy.context.scene.objects:
        if o.get('tag') is not None:
            o.hide_render = o['tag'] not in tags


def lights_on(*groups):
    """Only these groups shine. Lights that show() hid stay hidden."""
    for o in bpy.context.scene.objects:
        if o.type == 'LIGHT':
            off = o['group'] not in groups
            o.hide_render = off or bool(o.get('tag') and o.hide_render)
    for m in bpy.data.materials:
        if m.get('group'):
            e = next(n for n in m.node_tree.nodes if n.type == 'EMISSION')
            e.inputs[1].default_value = m['strength'] if m['group'] in groups else 0


def shot(name, box=None, samples=None):
    """Render to art-build/ui/<name>.npy (h, w, rgba), linear, premultiplied. box is (x0, y0, x1, y1) in 0..1 of the
    picture, y down, to render only that part."""
    s = bpy.context.scene
    r = s.render
    s.cycles.samples = samples or SAMPLES
    r.use_border = r.use_crop_to_border = box is not None
    if box:
        r.border_min_x, r.border_max_x, r.border_min_y, r.border_max_y = box[0], box[2], 1 - box[3], 1 - box[1]
    f = r.image_settings
    f.media_type = 'IMAGE'
    f.file_format, f.color_mode, f.color_depth = 'OPEN_EXR', 'RGBA', '16'
    out = RAW / f'{name}.npy'
    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = RAW / f'_{os.getpid()}.exr'
    r.filepath, r.use_file_extension = str(tmp), False
    bpy.ops.render.render(write_still=True)
    buf = oiio.ImageBuf(str(tmp))
    px = np.asarray(buf.get_pixels(oiio.FLOAT)).astype(np.float16)
    del buf
    tmp.unlink()
    np.save(out, px[..., :4])
    print(f'shot {name}: {px.shape[1]}x{px.shape[0]}', flush=True)


def project(p):
    """World point to [x, y] in 0..1 of the picture, y down."""
    bpy.context.view_layer.update()
    q = world_to_camera_view(bpy.context.scene, bpy.context.scene.camera, V(p))
    return [round(q.x, 4), round(1 - q.y, 4)]


# -- building blocks -----------------------------------------------------------------


def panel(w, h, t, mat, at, face='front', bevel=0.004):
    """A slab standing up. at is the middle of its bottom edge on the wall side; its face looks to -y ('front'),
    +x ('right') or -x ('left'). Textures lie in the plane of the panel, so any flat material works."""
    ob = model.box((w, h, t), mat, bevel=bevel)
    ob.data.transform(Matrix.Translation((0, h / 2, 0)))
    ob.rotation_euler = (math.radians(90), 0, math.radians({'front': 0, 'right': 90, 'left': -90}[face]))
    ob.location = at
    return ob


def bar(a, b, r, mat, sides=16, square=False):
    """A straight rod, or a square batten, from a to b."""
    a, b = V(a), V(b)
    d = b - a
    ob = model.box((r * 2, r * 2, d.length), mat, bevel=min(0.004, r * 0.4)) if square \
        else model.cylinder(r, d.length, mat, segments=sides, bevel=min(0.004, r * 0.4))
    ob.location = a
    ob.rotation_mode = 'QUATERNION'
    ob.rotation_quaternion = d.to_track_quat('Z', 'Y')
    return ob


def ball(r, mat, at, squash=1.0, segments=32):
    prof = [(0, -r * squash)] + [(r * math.sin(a), -r * squash * math.cos(a)) for a in np.linspace(0.15, math.pi - 0.15, 14)] \
        + [(0, r * squash)]
    return model.lathe(prof, mat, at, segments=segments)


def arc(cx, cy, r, a0, a1, n=13):
    """Points on a circle, angles in degrees."""
    return [(cx + math.cos(a) * r, cy + math.sin(a) * r) for a in np.radians(np.linspace(a0, a1, n))]


def hurricane(at, s=1.0, group='lamp', watts=0, glow=30.0, seed=0, lit=True, color='bottle'):
    """Hurricane lamp, base at `at`, 0.42 s tall with its handle up. The one lamp of this world: it hangs in the
    cottage, the ferryman carries it, and it is the launcher icon."""
    x, y, z = at
    met = mats.painted_steel(color=color, rust=0.25, wear=0.6, edge=0.006, seed=seed)
    br = mats.brass(wear=0.4, edge=0.006, seed=seed)

    def turn(prof, mat, seg=48):
        ob = model.lathe([(r * s, h * s) for r, h in prof], mat, at, segments=seg)
        parts.append(ob)
        return ob

    def wire(pts, r, mat, sides=10, per=8):
        parts.append(model.tube([(x + a * s, y + b * s, z + c * s) for a, b, c in pts], r * s, mat, sides=sides, per=per))

    parts = []
    turn([(0, 0), (.088, 0), (.092, .006), (.092, .045), (.085, .056), (.05, .066), (.042, .078), (0, .08)], met)       # tank
    turn([(0, .078), (.036, .078), (.046, .09), (.046, .1), (.03, .112), (0, .114)], br)                                 # burner
    turn([(0, .245), (.04, .245), (.056, .252), (.056, .262), (.036, .276), (.034, .3), (.046, .306), (.046, .312),
          (.02, .33), (0, .332)], met)                                                                                 # chimney cap
    for side in (-1, 1):
        wire([(side * .078, 0, .045), (side * .105, 0, .1), (side * .108, 0, .2), (side * .085, 0, .28), (side * .04, 0, .292)], .0085, met)
    wire([(math.cos(a) * .115, 0, .2 + math.sin(a) * .22) for a in np.linspace(.05, math.pi - .05, 14)], .0032, met, 8, 2)
    for k in range(4):                                                                                                 # guard round the globe
        c, d = math.cos(k * math.pi / 2 + .785), math.sin(k * math.pi / 2 + .785)
        wire([(c * q, d * q, h) for q, h in ((.044, .1), (.066, .14), (.068, .18), (.05, .25))], .002, met, 6)
    turn([(.034, .105), (.052, .13), (.06, .16), (.056, .195), (.042, .23), (.036, .248)], glass()).visible_shadow = False
    if lit:
        flame = turn([(0, .114), (.012, .12), (.016, .135), (.012, .155), (.005, .175), (0, .19)],
                     emission('flame', hexc('#FFC27A'), glow, group), 20)
        flame.visible_shadow = False
        if watts:
            light('POINT', (x, y, z + .15 * s), watts, hexc('#FFC993'), .03 * s, group=group)
    return parts
