"""Shader nodes as plain arithmetic, so a material reads like a formula.

    g = Graph(material)
    n = g.noise(g.p, scale=4)          # 0..1 float
    c = g.mix(hexc('#4A4D4E'), hexc('#6E675A'), n)
"""


def srgb_to_linear(c):
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def hexc(h):
    """'#RRGGBB' (sRGB) to a linear (r, g, b) tuple, which is what shader nodes want."""
    h = h.lstrip('#')
    return tuple(srgb_to_linear(int(h[i:i + 2], 16) / 255) for i in (0, 2, 4))


def shade(c, k):
    """Scale a linear color constant."""
    return tuple(min(1.0, v * k) for v in c)


class V:
    """A socket that does arithmetic. Floats and vectors mix the way numpy would."""

    def __init__(self, g, sock, vec):
        self.g, self.sock, self.vec = g, sock, vec

    def _op(self, op, a, b=None):
        return self.g.math(op, a, b)

    def __add__(self, o): return self._op('ADD', self, o)
    def __radd__(self, o): return self._op('ADD', o, self)
    def __sub__(self, o): return self._op('SUBTRACT', self, o)
    def __rsub__(self, o): return self._op('SUBTRACT', o, self)
    def __mul__(self, o): return self._op('MULTIPLY', self, o)
    def __rmul__(self, o): return self._op('MULTIPLY', o, self)
    def __truediv__(self, o): return self._op('DIVIDE', self, o)
    def __rtruediv__(self, o): return self._op('DIVIDE', o, self)
    def __neg__(self): return self * -1.0
    def __pow__(self, o): return self._op('POWER', self, o)
    def abs(self): return self._op('ABSOLUTE', self)
    def frac(self): return self._op('FRACTION' if self.vec else 'FRACT', self)
    def floor(self): return self._op('FLOOR', self)
    def sin(self): return self._op('SINE', self)
    def min(self, o): return self._op('MINIMUM', self, o)
    def max(self, o): return self._op('MAXIMUM', self, o)
    def clamp(self): return self.max(0.0).min(1.0)

    @property
    def x(self): return self.g.split(self)[0]
    @property
    def y(self): return self.g.split(self)[1]
    @property
    def z(self): return self.g.split(self)[2]


def _is_vec(a):
    return a.vec if isinstance(a, V) else isinstance(a, (tuple, list))


class Graph:
    def __init__(self, mat, space='object', seed=0.0):
        self.nt = mat.node_tree
        self.nt.nodes.clear()
        self._cache = {}
        self.world = self.out('ShaderNodeNewGeometry', 'Position')      # never shifted by the seed
        base = self.world if space == 'world' else self.out('ShaderNodeTexCoord', 'Object')
        self.local = base                                                 # nor is this: object or world metres
        # Large irrational offsets so two seeds never show the same patch of noise.
        self.p = base + (seed * 17.13, seed * -9.71, seed * 5.37)

    # -- plumbing -----------------------------------------------------------
    def new(self, kind, **props):
        n = self.nt.nodes.new(kind)
        for k, v in props.items():
            setattr(n, k, v)
        return n

    def link(self, value, sock):
        if isinstance(value, V):
            self.nt.links.new(value.sock, sock)
        elif isinstance(value, (tuple, list)):
            sock.default_value = (*value, 1.0) if sock.type == 'RGBA' and len(value) == 3 else value
        elif sock.type in ('VECTOR', 'RGBA'):
            sock.default_value = (value,) * 3 if sock.type == 'VECTOR' else (value, value, value, 1.0)
        else:
            sock.default_value = value

    def out(self, kind, name, **props):
        """One output of an input-less node, created once per graph."""
        key = (kind, tuple(sorted(props.items())))
        if key not in self._cache:
            self._cache[key] = self.new(kind, **props)
        s = self._cache[key].outputs[name]
        return V(self, s, s.type in ('VECTOR', 'RGBA'))

    def call(self, kind, props, inputs, out):
        n = self.new(kind, **props)
        for k, v in inputs.items():
            self.link(v, n.inputs[k])
        s = n.outputs[out]
        return V(self, s, s.type in ('VECTOR', 'RGBA'))

    def math(self, op, a, b=None):
        vec = _is_vec(a) or _is_vec(b)
        n = self.new('ShaderNodeVectorMath' if vec else 'ShaderNodeMath', operation=op)
        self.link(a, n.inputs[0])
        if b is not None:
            self.link(b, n.inputs[1])
        return V(self, n.outputs[0], vec)

    def split(self, v):
        key = ('split', v.sock.node.name, v.sock.identifier)
        if key not in self._cache:
            n = self.new('ShaderNodeSeparateXYZ')
            self.link(v, n.inputs[0])
            self._cache[key] = [V(self, o, False) for o in n.outputs]
        return self._cache[key]

    def vec(self, x, y, z=0.0):
        return self.call('ShaderNodeCombineXYZ', {}, {'X': x, 'Y': y, 'Z': z}, 'Vector')

    # -- shaping ------------------------------------------------------------
    def mix(self, a, b, f):
        if _is_vec(a) or _is_vec(b):
            n = self.new('ShaderNodeMix', data_type='VECTOR', clamp_factor=True)
            self.link(f, n.inputs[0]); self.link(a, n.inputs[4]); self.link(b, n.inputs[5])
            return V(self, n.outputs[1], True)
        n = self.new('ShaderNodeMix', data_type='FLOAT', clamp_factor=True)
        self.link(f, n.inputs[0]); self.link(a, n.inputs[2]); self.link(b, n.inputs[3])
        return V(self, n.outputs[0], False)

    def step(self, x, lo, hi):
        """Smooth 0..1 ramp from lo to hi. lo may be larger than hi to invert it."""
        flip = isinstance(lo, (int, float)) and isinstance(hi, (int, float)) and lo > hi
        if flip:
            lo, hi = hi, lo
        return self.call('ShaderNodeMapRange', {'interpolation_type': 'SMOOTHSTEP'},
                         {0: x, 1: lo, 2: hi, 3: float(flip), 4: float(not flip)}, 0)

    # -- textures -----------------------------------------------------------
    def noise(self, p, scale, detail=4.0, rough=0.55, distort=0.0):
        """Fractal noise stretched to use the whole 0..1 range (Blender's own sits near 0.5)."""
        v = self.call('ShaderNodeTexNoise', {}, {'Vector': p, 'Scale': scale, 'Detail': detail,
                                                 'Roughness': rough, 'Distortion': distort}, 0)
        return self.call('ShaderNodeMapRange', {}, {0: v, 1: 0.25, 2: 0.75, 3: 0.0, 4: 1.0}, 0)

    def cells(self, p, scale, feature='F1', randomness=1.0):
        """Voronoi distance."""
        return self.call('ShaderNodeTexVoronoi', {'feature': feature},
                         {'Vector': p, 'Scale': scale, 'Randomness': randomness}, 'Distance')

    def cell_id(self, p, scale, randomness=1.0):
        """A random 0..1 value per Voronoi cell."""
        return self.call('ShaderNodeTexVoronoi', {'feature': 'F1'},
                         {'Vector': p, 'Scale': scale, 'Randomness': randomness}, 'Color').x

    def rand(self, v):
        """White noise of a float or vector: a random 0..1 per distinct value."""
        if _is_vec(v):
            return self.call('ShaderNodeTexWhiteNoise', {'noise_dimensions': '3D'}, {'Vector': v}, 'Value')
        return self.call('ShaderNodeTexWhiteNoise', {'noise_dimensions': '1D'}, {'W': v}, 'Value')

    def warp(self, p, scale, amount):
        """Push coordinates around so edges stop being straight."""
        n = self.call('ShaderNodeTexNoise', {}, {'Vector': p, 'Scale': scale, 'Detail': 3.0}, 'Color')
        return p + (n - (0.5, 0.5, 0.5)) * (amount, amount, amount)

    def image(self, img, p):
        """Sample a mask image. p.xy in 0..1. Returns float."""
        return self.call('ShaderNodeTexImage', {'image': img, 'interpolation': 'Linear', 'extension': 'EXTEND'},
                      {'Vector': p}, 'Color').x

    # -- per-part variation ---------------------------------------------------
    @property
    def part(self):
        """Random 0..1 for each loose piece of a mesh (brick, plank, blade)."""
        return self.out('ShaderNodeNewGeometry', 'Random Per Island')

    @property
    def normal(self):
        return self.out('ShaderNodeNewGeometry', 'Normal')

    @property
    def up(self):
        """1 where the surface faces the camera, 0 on vertical sides."""
        return self.normal.z.clamp()

    def attr(self, name):
        return self.out('ShaderNodeAttribute', 'Factor', attribute_name=name)

    def ao(self, distance, inside=False, samples=8, local=False):
        """1 = open, 0 = enclosed. inside=True finds convex edges instead of corners."""
        return self.call('ShaderNodeAmbientOcclusion', {'inside': inside, 'samples': samples, 'only_local': local},
                         {'Distance': distance}, 'AO')
