"""Modelling helpers. Metres, z up, +x east, +y NORTH (the top of the picture).

Makers take mat, at=(x, y, z) and rot (degrees about z, or an (x, y, z) triple) and return the object.
Random choices take a seed and never use global state.
"""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Matrix

from . import fields


# -- mesh plumbing -------------------------------------------------------------


def place(obj, at=(0, 0, 0), rot=0):
    obj.location = tuple(at) if len(at) == 3 else (*at, 0)
    r = rot if isinstance(rot, (tuple, list)) else (0, 0, rot)
    obj.rotation_euler = tuple(math.radians(a) for a in r)
    return obj


def _obj(name, me, mat, at, rot):
    for m in (mat if isinstance(mat, (list, tuple)) else [mat]):
        me.materials.append(m)
    ob = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(ob)
    return place(ob, at, rot)


def _smooth(me, angle):
    if angle is not None:
        me.shade_smooth()
        me.set_sharp_from_angle(angle=math.radians(angle))


def mesh(verts, faces, mat, at=(0, 0, 0), rot=0, name='mesh', smooth=None, attrs=None):
    """faces: list of index lists, or an (n, k) int array (fast). smooth: None is flat, else the sharp angle in
    degrees. attrs: {name: one float per vertex}."""
    me = bpy.data.meshes.new(name)
    verts = np.asarray(verts, np.float32)
    if isinstance(faces, np.ndarray):
        n, k = faces.shape
        me.vertices.add(len(verts))
        me.loops.add(n * k)
        me.polygons.add(n)
        me.vertices.foreach_set('co', verts.ravel())
        me.loops.foreach_set('vertex_index', faces.ravel().astype(np.int32))
        me.polygons.foreach_set('loop_start', np.arange(0, n * k, k, dtype=np.int32))
        me.update(calc_edges=True)
    else:
        me.from_pydata(verts.tolist(), [], [list(map(int, f)) for f in faces])
    for k, v in (attrs or {}).items():
        me.attributes.new(k, 'FLOAT', 'POINT').data.foreach_set('value', np.asarray(v, np.float32))
    _smooth(me, smooth)
    return _obj(name, me, mat, at, rot)


def _from_bm(bm, mat, at, rot, name, smooth=None):
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    _smooth(me, smooth)
    return _obj(name, me, mat, at, rot)


def deform(obj, fn):
    """Move vertices: fn(xyz array (n, 3)) -> xyz array, in the object's own space. Dents, bends, tapers."""
    me = obj.data
    co = np.empty(len(me.vertices) * 3, np.float32)
    me.vertices.foreach_get('co', co)
    me.vertices.foreach_set('co', np.asarray(fn(co.reshape(-1, 3).copy()), np.float32).ravel())
    me.update()
    return obj


def group(objs, at=(0, 0, 0), rot=0, name='group'):
    """Parent objects to an empty, to move an assembly as one. Returns the empty."""
    e = bpy.data.objects.new(name, None)
    bpy.context.scene.collection.objects.link(e)
    for o in objs:
        if o.parent is None:
            o.parent = e
    return place(e, at, rot)


# -- solids ----------------------------------------------------------------------


def box(size, mat, at=(0, 0, 0), rot=0, bevel=0.01, segments=2, name='box'):
    """Bevelled box. at is the middle of its BASE."""
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    for v in bm.verts:
        v.co = (v.co.x * size[0], v.co.y * size[1], (v.co.z + 0.5) * size[2])
    if bevel > 0:
        bmesh.ops.bevel(bm, geom=bm.edges[:], offset=min(bevel, min(size) * 0.45), segments=segments,
                        profile=0.5, affect='EDGES')
    return _from_bm(bm, mat, at, rot, name)


def slab(points, mat, z0=0.0, z1=0.1, bevel=0.01, at=(0, 0, 0), rot=0, name='slab'):
    """Extrude a 2D polygon from z0 to z1 with a bevelled top edge."""
    bm = bmesh.new()
    top = bm.faces.new([bm.verts.new((x, y, z1)) for x, y in points])
    low = [bm.verts.new((x, y, z0)) for x, y in points]
    vs = list(top.verts)
    for i in range(len(vs)):
        j = (i + 1) % len(vs)
        bm.faces.new((vs[j], vs[i], low[i], low[j]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])
    if top.normal.z < 0:
        bmesh.ops.reverse_faces(bm, faces=bm.faces[:])
    if bevel > 0:
        bmesh.ops.bevel(bm, geom=list(top.edges), offset=bevel, segments=2, profile=0.5, affect='EDGES')
    return _from_bm(bm, mat, at, rot, name)


def lathe(profile, mat, at=(0, 0, 0), rot=0, segments=64, smooth=35, name='lathe'):
    """Spin (radius, z) points about z. Order them from the bottom middle, round the outside, to the top middle."""
    prof = np.asarray(profile, float)
    a = np.linspace(0, 2 * math.pi, segments, endpoint=False)
    n = len(prof)
    v = np.stack([np.outer(np.cos(a), prof[:, 0]), np.outer(np.sin(a), prof[:, 0]),
                  np.tile(prof[:, 1], (segments, 1))], -1).reshape(-1, 3)
    i, j = np.meshgrid(np.arange(segments), np.arange(n - 1), indexing='ij')
    i2 = (i + 1) % segments
    f = np.stack([i * n + j, i2 * n + j, i2 * n + j + 1, i * n + j + 1], -1).reshape(-1, 4)
    ob = mesh(v, f, mat, at, rot, name)
    bm = bmesh.new()
    bm.from_mesh(ob.data)
    bmesh.ops.remove_doubles(bm, verts=bm.verts[:], dist=1e-5)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])
    bm.to_mesh(ob.data)
    bm.free()
    _smooth(ob.data, smooth)
    return ob


def cylinder(r, h, mat, at=(0, 0, 0), rot=0, bevel=0.008, segments=48, name='cylinder'):
    """Bevelled cylinder. at is the middle of its base."""
    b = min(bevel, r * 0.45, h * 0.45)
    return lathe([(0, 0), (r - b, 0), (r, b), (r, h - b), (r - b * 0.3, h - b * 0.3), (r - b, h), (0, h)],
                 mat, at, rot, segments, name=name)


# -- sweeps ----------------------------------------------------------------------


def _frames(p):
    """Tangents and two side vectors along a path, without twist."""
    t = np.gradient(p, axis=0)
    t /= np.linalg.norm(t, axis=1, keepdims=True) + 1e-12
    n = np.zeros_like(p)
    ref = np.array([0, 0, 1.0]) if abs(t[0, 2]) < 0.9 else np.array([1.0, 0, 0])
    for i in range(len(p)):
        prev = n[i - 1] if i else ref
        n[i] = prev - t[i] * prev.dot(t[i])
        n[i] /= np.linalg.norm(n[i]) + 1e-12
    return t, n, np.cross(t, n)


def smooth_path(points, per=12):
    """Catmull-Rom curve through (x, y) or (x, y, z) points, per steps between each pair."""
    p = np.asarray(points, float)
    if p.shape[1] == 2:
        p = np.column_stack([p, np.zeros(len(p))])
    ext = np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    out, t = [], np.linspace(0, 1, per, endpoint=False)[:, None]
    for i in range(1, len(ext) - 2):
        a, b, c, d = ext[i - 1:i + 3]
        out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3))
    return np.vstack(out + [p[-1:]])


def loft(path, radii, mat, sides=16, at=(0, 0, 0), rot=0, smooth=50, name='loft'):
    """Round-ended skin along a path: limbs, torsos, tubes, sacks. radii is one number, one per point, or an
    (up, side) pair per point for a flattened section. The mesh carries 't', 0 to 1 along the length."""
    p = np.asarray(path, float)
    r = np.asarray(radii, float)
    if r.ndim == 0:
        r = np.full((len(p), 2), float(r))
    if r.ndim == 1:
        r = np.column_stack([r, r])
    t, n, b = _frames(p)
    cap = [(0.35, 0.94), (0.7, 0.71), (0.95, 0.31)]                  # points on a quarter circle: (out, radius)
    c = np.vstack([p[0] - t[0] * r[0].min() * o for o, _ in reversed(cap)] + [p] +
                  [p[-1] + t[-1] * r[-1].min() * o for o, _ in cap])
    rr = np.vstack([r[0] * k for _, k in reversed(cap)] + [r] + [r[-1] * k for _, k in cap])
    nn, bb = (np.vstack([[q[0]] * 3, q, [q[-1]] * 3]) for q in (n, b))
    a = np.linspace(0, 2 * math.pi, sides, endpoint=False)
    v = (c[:, None] + nn[:, None] * (np.cos(a)[None, :, None] * rr[:, None, :1]) +
         bb[:, None] * (np.sin(a)[None, :, None] * rr[:, None, 1:])).reshape(-1, 3)
    m = len(c)
    f = [[i * sides + j, i * sides + (j + 1) % sides, (i + 1) * sides + (j + 1) % sides, (i + 1) * sides + j]
         for i in range(m - 1) for j in range(sides)]
    f += [list(range(sides))[::-1], [(m - 1) * sides + j for j in range(sides)]]
    return mesh(v, f, mat, at, rot, name, smooth, {'t': np.repeat(np.linspace(0, 1, m), sides)})


def tube(points, r, mat, sides=12, per=8, at=(0, 0, 0), rot=0, name='tube'):
    """Pipe or cable, curved through the points. per=0 keeps the corners."""
    p = np.asarray(points, float)
    return loft(smooth_path(p, per) if per else p, r, mat, sides, at, rot, name=name)


def rope(points, r, mat, strands=3, lay=None, per=0, sides=8, at=(0, 0, 0), rot=0, name='rope'):
    """Twisted strands along a path. lay is metres per full twist, 6 radii by default."""
    p = smooth_path(points, per) if per else np.asarray(points, float)
    d = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    lay = lay or r * 6
    s = np.linspace(0, d[-1], max(8, int(d[-1] / (lay / 10))))
    p = np.column_stack([np.interp(s, d, p[:, k]) for k in range(3)])
    _, n, b = _frames(p)
    objs = []
    for k in range(strands):
        a = (s / lay * 2 * math.pi + k * 2 * math.pi / strands)[:, None]
        objs.append(loft(p + (n * np.cos(a) + b * np.sin(a)) * r * 0.5, r * 0.56, mat, sides, name=name))
    return place(join(objs, name), at, rot)


# -- sheets ----------------------------------------------------------------------


def grid(size, z, mat, res=48, at=(0, 0, 0), rot=0, smooth=60, name='grid', inside=None):
    """A height field. z(x, y) takes arrays in the grid's own space and returns heights. res is cells per metre.
    inside(x, y) -> bool cuts the outline."""
    w, h = size
    nx, ny = max(2, round(w * res)) + 1, max(2, round(h * res)) + 1
    x, y = np.meshgrid(np.linspace(-w / 2, w / 2, nx), np.linspace(-h / 2, h / 2, ny))
    zz = np.broadcast_to(np.asarray(z(x, y), float), x.shape)
    i = (np.arange(ny - 1)[:, None] * nx + np.arange(nx - 1)).ravel()
    f = np.stack([i, i + 1, i + nx + 1, i + nx], -1)
    if inside is not None:
        f = f[np.asarray(inside(x, y), bool).ravel()[f].all(axis=1)]
    return mesh(np.stack([x, y, zz], -1).reshape(-1, 3), f, mat, at, rot, name, smooth)


def crumple(x, y, scale=3.0, amp=0.03, seed=0):
    """Cloth folds as heights: sharp ridges, broad soft valleys. For use inside a grid z function."""
    wx = x + (fields.noise(x, y, scale * 0.6, 2, seed) - 0.5) * 0.9 / scale
    wy = y + (fields.noise(x, y, scale * 0.6, 2, seed + 7) - 0.5) * 0.9 / scale
    a = 1 - np.abs(fields.noise(wx, wy, scale, 2, seed + 13) * 2 - 1)
    b = 1 - np.abs(fields.noise(wx, wy, scale * 2.3, 2, seed + 29) * 2 - 1)
    return (a ** 3 * 0.7 + b ** 3 * 0.3) * amp


def drape(size, over, mat, folds=0.03, scale=3.5, res=60, seed=0, corner=0.12, at=(0, 0, 0), rot=0, name='cloth'):
    """A tarp or blanket lying over things. over(x, y) is the height underneath. The cloth is pulled taut over it,
    hangs off its edges with folds running downhill, and lies creased where it is flat. corner rounds the outline."""
    w, h = size

    def z(x, y):
        def relax(o, floor, weight, times):
            for _ in range(times):
                q = np.pad(o, 1, mode='edge')
                o = np.maximum((q[2:, 1:-1] + q[:-2, 1:-1] + q[1:-1, 2:] + q[1:-1, :-2]) / 4 - weight, floor)
            return o
        under = np.asarray(over(x, y), float)
        o = relax(under, under, 3.5 / res ** 2, res * 8)         # taut over the thing, sagging under its own weight
        o = relax(o, -1, 0, 3)
        gy, gx = np.gradient(relax(o, -1, 0, res), 1 / res)
        slope = np.hypot(gx, gy)
        hang = fields.smooth(slope, 0.15, 0.8)
        along = (x * gy - y * gx) / np.maximum(slope, 1e-6)      # steps round the thing, so its folds run downhill
        r = fields.noise(along + (fields.noise(x, y, 3, 2, seed + 5) - 0.5) * 0.12, 0 * x, scale * 2.6, 2, seed + 11)
        pleat = (1 - np.abs(r * 2 - 1)) ** 2 * folds * 1.8 * hang
        pleat = relax(pleat, -1, 0, 6)                           # the direction flips between slopes, so soften there
        return o + 0.006 + pleat + crumple(x, y, scale * 0.6, folds * 0.55, seed) * (1 - hang * 0.7)

    def inside(x, y):
        wob = (fields.noise(x, y, 2.5, 3, seed + 3) - 0.5) * 0.07
        dx, dy = np.maximum(np.abs(x) - w / 2 + corner, 0), np.maximum(np.abs(y) - h / 2 + corner, 0)
        return np.hypot(dx, dy) < corner - 0.035 + wob

    return grid(size, z, mat, res, at, rot, name=name, inside=inside)


def wrinkle(obj, amp=0.012, scale=9.0, seed=0, subdivide=2):
    """Press cloth folds into any mesh along its normals: sleeves, coats, sacks."""
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    if subdivide:
        bmesh.ops.subdivide_edges(bm, edges=bm.edges[:], cuts=subdivide, use_grid_fill=True, smooth=0.5)
    bm.normal_update()
    co = np.array([v.co[:] for v in bm.verts])
    d = crumple(co[:, 0] + co[:, 2] * 0.7, co[:, 1] - co[:, 2] * 0.5, scale, amp, seed) - amp * 0.35
    normals = [v.normal.copy() for v in bm.verts]
    for v, n, k in zip(bm.verts, normals, d):
        v.co += n * float(k)
    bm.to_mesh(obj.data)
    bm.free()
    obj.data.shade_smooth()
    return obj


# -- many of something -------------------------------------------------------------


def _arrays(obj):
    """(verts, triangles, material index per triangle), with the object's transform applied."""
    bpy.context.view_layer.update()
    me = obj.data
    me.calc_loop_triangles()
    nt = len(me.loop_triangles)
    v, f, m = np.empty(len(me.vertices) * 3, np.float32), np.empty(nt * 3, np.int32), np.empty(nt, np.int32)
    me.vertices.foreach_get('co', v)
    me.loop_triangles.foreach_get('vertices', f)
    me.loop_triangles.foreach_get('material_index', m)
    w = np.array(obj.matrix_world)
    return v.reshape(-1, 3) @ w[:3, :3].T + w[:3, 3], f.reshape(-1, 3), m


def _merge(copies, sources, name, smooth):
    """copies: (source index, verts) pairs. sources: objects, deleted afterwards."""
    mats, arrays, maps = [], [_arrays(o) for o in sources], []
    for o in sources:
        for m in o.data.materials:
            if m not in mats:
                mats.append(m)
        maps.append(np.array([mats.index(m) for m in o.data.materials]))
    vs, fs, ms, base = [], [], [], 0
    for k, place_fn in copies:
        v, f, m = arrays[k]
        vs.append(place_fn(v))
        fs.append(f + base)
        ms.append(maps[k][m])
        base += len(v)
    for o in sources:
        bpy.data.objects.remove(o)
    ob = mesh(np.vstack(vs), np.vstack(fs), mats, name=name)
    ob.data.polygons.foreach_set('material_index', np.concatenate(ms).astype(np.int32))
    _smooth(ob.data, smooth)
    return ob


def join(objs, name='joined', smooth=35):
    """Merge into one object at the origin, keeping materials. The mesh attribute 't' is dropped.
    Loose parts stay separate for Graph.part."""
    return _merge([(k, lambda v: v) for k in range(len(objs))], objs, name, smooth)


def scatter(variants, points, seed=0, scale=(0.8, 1.2), spin=360, tilt=0, name='scatter', smooth=35):
    """Copies of the variant objects at points (n, 2) or (n, 3), merged into one mesh. Deletes the variants.
    spin and tilt are in degrees. Each copy is a loose part, so materials vary it through Graph.part.
    Returns None when there are no points."""
    rng = np.random.default_rng(seed)
    pts = np.asarray(points, float)
    if not len(pts):
        for o in variants:
            bpy.data.objects.remove(o)
        return None
    if pts.shape[1] == 2:
        pts = np.column_stack([pts, np.zeros(len(pts))])
    copies = []
    for q in pts:
        a = math.radians(rng.uniform(-spin / 2, spin / 2))
        tx, ty = np.radians(rng.normal(0, tilt, 2)) if tilt else (0.0, 0.0)
        turn = np.array([[math.cos(a), -math.sin(a), 0], [math.sin(a), math.cos(a), 0], [0, 0, 1]])
        m = np.array([[1, 0, ty], [0, 1, -tx], [-ty, tx, 1]]) @ turn * rng.uniform(*scale)     # small-angle lean
        copies.append((int(rng.integers(len(variants))), lambda v, m=m, q=q: v @ m.T + q))
    return _merge(copies, variants, name, smooth)


def points_in(bounds, density, mask=None, seed=0, min_gap=0.0):
    """Random (n, 2) points, density per square metre, thinned by mask(x, y) in 0..1. min_gap keeps them apart."""
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    n = round((x1 - x0) * (y1 - y0) * density)
    p = rng.uniform((x0, y0), (x1, y1), (n, 2))
    if mask is not None and n:
        p = p[rng.random(n) < mask(p[:, 0], p[:, 1])]
    if min_gap > 0:
        cells, out = {}, []
        for q in p:
            cx, cy = (q // min_gap).astype(int)
            near = (r for i in (-1, 0, 1) for j in (-1, 0, 1) for r in cells.get((cx + i, cy + j), ()))
            if all((q[0] - r[0]) ** 2 + (q[1] - r[1]) ** 2 >= min_gap ** 2 for r in near):
                cells.setdefault((cx, cy), []).append(q)
                out.append(q)
        p = np.array(out).reshape(-1, 2)
    return p


def pebble(r, mat, seed=0, flat=0.6, name='pebble'):
    """One irregular stone or lump of rubble, for scatter."""
    rng = np.random.default_rng(seed)
    bm = bmesh.new()
    bmesh.ops.create_icosphere(bm, subdivisions=2, radius=r)
    cut = rng.normal(size=(7, 3))
    cut /= np.linalg.norm(cut, axis=1, keepdims=True)
    lim = r * rng.uniform(0.55, 0.9, 7)
    for v in bm.verts:
        c = np.array(v.co)
        for n, l in zip(cut, lim):
            c -= n * max(0.0, c.dot(n) - l)
        v.co = (c[0], c[1], c[2] * flat)
    return _from_bm(bm, mat, (0, 0, 0), 0, name, smooth=25)


def shatter(bounds, pieces, seed=0, gap=0.02):
    """Break a rectangle into convex polygons (Voronoi), gap metres apart. Returns lists of (x, y)."""
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    c = rng.uniform((x0, y0), (x1, y1), (pieces, 2))
    out = []
    for i, a in enumerate(c):
        poly = [np.array(q, float) for q in ((x0, y0), (x1, y0), (x1, y1), (x0, y1))]
        for j, b in enumerate(c):
            if i == j or len(poly) < 3:
                continue
            n = (b - a) / np.linalg.norm(b - a)
            lim = n.dot((a + b) / 2) - gap / 2
            new = []
            for p, q in zip(poly, poly[1:] + poly[:1]):
                dp, dq = p.dot(n) - lim, q.dot(n) - lim
                if dp <= 0:
                    new.append(p)
                if dp * dq < 0:
                    new.append(p + (q - p) * dp / (dp - dq))
            poly = new
        if len(poly) >= 3:
            out.append([tuple(q) for q in poly])
    return out


def roughen(poly, amount=0.012, step=0.07, seed=0):
    """Give a polygon's straight edges the chipped line of broken stone. Only ever cuts inwards."""
    rng = np.random.default_rng(seed)
    c = np.mean(poly, axis=0)
    out = []
    for a, b in zip(poly, poly[1:] + poly[:1]):
        a, b = np.array(a), np.array(b)
        n = max(1, int(np.linalg.norm(b - a) / step))
        for k in range(n):
            q = a + (b - a) * (k + (rng.uniform(-0.25, 0.25) if k else 0)) / n
            d = c - q
            out.append(tuple(q + d / (np.linalg.norm(d) + 1e-9) * abs(rng.normal(0, amount))))
    return out


# -- small standard parts ------------------------------------------------------------


def nails(points, mat, r=0.008, z=0.0, seed=0):
    """Nail or bolt heads at (x, y) points on height z, or at (x, y, z)."""
    p = np.asarray(points, float)
    if p.shape[1] == 2:
        p = np.column_stack([p, np.full(len(p), z)])
    return scatter([cylinder(r, r * 0.8, mat, segments=10, bevel=r * 0.3)], p, seed, (0.9, 1.1), name='nails')


def board(length, width, thick, mat, seed=0, at=(0, 0, 0), rot=0, warp=0.004, bevel=0.006, name='board'):
    """One plank along x with worn edges and a slight bend. at is the middle of its base."""
    rng = np.random.default_rng(seed)
    ob = box((length, width, thick), mat, bevel=bevel, name=name)
    bm = bmesh.new()
    bm.from_mesh(ob.data)
    cuts = max(3, int(length / 0.06))
    for i in range(1, cuts):
        bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:],
                               plane_co=(-length / 2 + length * i / cuts, 0, 0), plane_no=(1, 0, 0))
    bm.to_mesh(ob.data)
    bm.free()
    s, arch, twist = int(rng.integers(1e6)), rng.normal(0, warp), rng.normal(0, warp)

    def bend(v):
        side, u = np.sign(v[:, 1]), v[:, 0] / length * 2
        v[:, 1] += side * (fields.noise(v[:, 0], side, 5, 3, s) - 0.75) * warp * 2.5
        v[:, 2] += u ** 2 * arch + v[:, 1] / width * 2 * u * twist
        return v
    return place(deform(ob, bend), at, rot)


def corrugated(size, mat, pitch=0.1, depth=0.018, sag=0.01, seed=0, at=(0, 0, 0), rot=0, name='sheet'):
    """One corrugated sheet with ribs along x. size is (length, width)."""
    w, h = size
    nx, ny = max(3, int(w * 6)) + 1, int(h / pitch * 10) + 1
    x, y = np.meshgrid(np.linspace(-w / 2, w / 2, nx), np.linspace(-h / 2, h / 2, ny))
    z = np.sin(y / pitch * 2 * math.pi) * depth + (fields.noise(x, y, 1.3, 2, seed) - 0.5) * sag * 2
    i = (np.arange(ny - 1)[:, None] * nx + np.arange(nx - 1)).ravel()
    return mesh(np.stack([x, y, z], -1).reshape(-1, 3), np.stack([i, i + 1, i + nx + 1, i + nx], -1), mat, at, rot,
                name, smooth=80)


# -- buildings -------------------------------------------------------------------


def wall(a, b, mat, height=3.0, width=0.45, face=None, plinth=None, broken=0.0, brick=(0.225, 0.105), core=None,
         seed=0, name='wall'):
    """A straight wall from a to b (x, y), as you see it from above: real bricks, a plaster skin, a wider plinth.

    mat     bricks or blocks. Materials vary per piece, so mats.brick() gives every brick its own color
    face    plaster or lime wash skin on both sides, 0.035 thick, or None
    plinth  material of a wider step at the foot, or None
    broken  0..1, how much of the top has fallen
    core    the mortar between the bricks. Defaults to face, then mat
    For openings, build the pieces between them. Returns a list of objects.
    """
    rng = np.random.default_rng(seed)
    a, b = np.array(a, float), np.array(b, float)
    length, mid = float(np.linalg.norm(b - a)), (a + b) / 2
    ang = math.degrees(math.atan2(b[1] - a[1], b[0] - a[0]))
    bl, skin = brick[0], 0.035 if face else 0.0
    inner = width - skin * 2
    rows = max(1, round(inner / brick[1]))
    bd = inner / rows

    def top(u, v):
        """Height of the wall here: whole, or fallen by whole courses."""
        lost = broken * 0.7 * float(fields.smooth(fields.noise(u + seed * 3.1, v, 1.1, 3, seed), 0.7 - broken * 0.4, 0.9 - broken * 0.3))
        return height - round(lost / 0.075) * 0.075

    bricks, lumps = [], []
    for r in range(rows):
        v = -inner / 2 + bd * (r + 0.5)
        for i in range(math.ceil(length / bl) + 1):
            u0, u1 = max(-length / 2, -length / 2 + bl * (i - 0.5 * (r % 2))), min(length / 2, -length / 2 + bl * (i + 1 - 0.5 * (r % 2)))
            if u1 - u0 < 0.05:
                continue
            u, z = (u0 + u1) / 2, top((u0 + u1) / 2, v)
            lumps.append(box((u1 - u0, bd, z - 0.02), core or face or mat, (u, v, 0), bevel=0))
            bricks.append(box((u1 - u0 - 0.016, bd - 0.016, 0.07), mat, (u, v, z - 0.07 + rng.normal(0, 0.003)),
                              (rng.normal(0, 0.5), rng.normal(0, 0.5), rng.normal(0, 0.8)), 0.008, 1))
    parts = [join(bricks, name), join(lumps, name + '_core', smooth=None)]
    if face:
        n = max(2, int(length / 0.1))
        x = np.linspace(-length / 2, length / 2, n + 1)
        for side in (-1, 1):
            zt = np.array([top(q, side * inner / 2) for q in x]) + 0.004 - broken * 0.1 * rng.random(n + 1) ** 2
            y0, y1 = side * inner / 2, side * width / 2
            v = np.concatenate([np.column_stack([x, np.full(n + 1, y), z]) for y, z in
                                ((y0, zt * 0), (y0, zt), (y1, zt - 0.006), (y1, zt * 0))])
            f = np.array([[i + k * (n + 1), i + 1 + k * (n + 1), i + 1 + (k + 1) * (n + 1), i + (k + 1) * (n + 1)]
                          for k in range(3) for i in range(n)])
            parts.append(mesh(v, f if side < 0 else f[:, ::-1], face, name=name + '_face'))
    if plinth:
        parts.append(box((length + 0.06, width + 0.14, 0.3), plinth, bevel=0.03, name=name + '_plinth'))
    return [place(o, mid, ang) for o in parts]


def roof(bounds, mat, kind='corrugated', eave=3.0, rise=0.8, ridge='x', sheet=(2.0, 0.9), missing=0.0, trim=None,
         seed=0, name='roof'):
    """A roof over (x0, y0, x1, y1). Returns a list of objects.

    kind 'corrugated'  two slopes of lapped sheets with a ridge cap. Use mats.corrugated(modelled=True,
                       axis='y'), or axis='x' when ridge is 'y', so rust runs down the slope
    kind 'flat'        a sagging bitumen deck with an upstand of trim round it
    ridge              direction of the ridge line. missing is the share of sheets gone
    """
    rng = np.random.default_rng(seed)
    x0, y0, x1, y1 = bounds
    cx, cy, w, h = (x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0
    trim = trim or mat
    if kind == 'flat':
        deck = grid((w, h), lambda x, y: (fields.noise(x + cx, y + cy, 0.5, 3, seed) - 0.5) * 0.09, mat, 12, (cx, cy, eave))
        t, up = 0.2, 0.3
        rim = [box((w, t, up), trim, (cx, y, eave - 0.05), bevel=0.025) for y in (y0 + t / 2, y1 - t / 2)]
        rim += [box((t, h - 2 * t, up), trim, (x, cy, eave - 0.05), bevel=0.025) for x in (x0 + t / 2, x1 - t / 2)]
        return [deck, join(rim, name + '_rim')]
    if kind != 'corrugated':
        raise ValueError(f'unknown roof kind {kind!r}')
    run, along = (h / 2, w) if ridge == 'x' else (w / 2, h)
    slope, pitch = math.hypot(run, rise), math.degrees(math.atan2(rise, run))
    rows, cols = max(1, math.ceil(slope / (sheet[0] - 0.15))), max(1, round(along / (sheet[1] - 0.08)))
    sl, sw = slope / rows + 0.15, along / cols + 0.08
    parts = []
    for side in (0, 1):
        turn = Matrix.Translation((cx, cy, eave)) @ Matrix.Rotation(math.radians(180 * side + (90 if ridge == 'x' else 0)), 4, 'Z')
        for r in range(rows):
            for c in range(cols):
                if rng.random() < missing:
                    continue
                s = corrugated((sl, sw), mat, seed=int(rng.integers(1e6)))
                d = (r + 0.5) * slope / rows                          # distance down the slope from the ridge
                place(s, (d * run / slope, -along / 2 + (c + 0.5) * along / cols + rng.normal(0, 0.006),
                          rise - d * rise / slope + (rows - r) * 0.012 + (c % 2) * 0.006),
                      (0, pitch + rng.normal(0, 0.25), rng.normal(0, 0.35)))
                bpy.context.view_layer.update()
                s.matrix_world = turn @ s.matrix_world
                parts.append(s)
    x = np.linspace(-along / 2, along / 2, 8)
    cap = loft(np.column_stack([x, x * 0, x * 0]), np.tile([0.05, 0.16], (8, 1)), trim, 14, name=name + '_cap')
    return [join(parts, name, smooth=80), place(cap, (cx, cy, eave + rise + 0.02), 0 if ridge == 'x' else 90)]
