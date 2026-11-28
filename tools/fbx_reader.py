"""Minimal binary-FBX reader for tools/fishing_assets.py (pure Python + numpy, no downloads).

parse(path) -> (version, root_nodes); a node is (name, props, children). Props: scalars, str, or
(typecode, count, raw bytes) for arrays. Helpers below extract what the asset tool needs.
"""
import array
import struct
import zlib

import numpy as np


def parse(path):
    d = open(path, 'rb').read()
    if not d.startswith(b'Kaydara FBX Binary'):
        raise ValueError('%s: not a binary FBX' % path)
    ver = struct.unpack('<I', d[23:27])[0]

    def node(o):
        if ver >= 7500:
            end, npr, pl, nl = struct.unpack('<QQQB', d[o:o + 25]); h = 25
        else:
            end, npr, pl, nl = struct.unpack('<IIIB', d[o:o + 13]); h = 13
        if end == 0:
            return None, o + h
        name = d[o + h:o + h + nl].decode('latin1')
        p = o + h + nl
        props = []
        for _ in range(npr):
            t = chr(d[p]); p += 1
            if t in 'YCFDIL':
                sz = {'Y': 2, 'C': 1, 'F': 4, 'D': 8, 'I': 4, 'L': 8}[t]
                fm = {'Y': '<h', 'C': '<b', 'F': '<f', 'D': '<d', 'I': '<i', 'L': '<q'}[t]
                props.append(struct.unpack(fm, d[p:p + sz])[0]); p += sz
            elif t in 'fdilb':
                n, enc, cl = struct.unpack('<III', d[p:p + 12]); p += 12
                raw = d[p:p + cl]; p += cl
                if enc:
                    raw = zlib.decompress(raw)
                props.append((t, n, raw))
            elif t in 'SR':
                n = struct.unpack('<I', d[p:p + 4])[0]; p += 4
                props.append(d[p:p + n].decode('latin1') if t == 'S' else n); p += n
        kids = []
        while p < end:
            k, p = node(p)
            if k is None:
                break
            kids.append(k)
        return (name, props, kids), end

    root = []
    o = 27
    while o < len(d) - 30:
        n, o = node(o)
        if n is None:
            break
        root.append(n)
    return ver, root


def child(n, name):
    for k in n[2]:
        if k[0] == name:
            return k
    return None


def children(n, name):
    return [k for k in n[2] if k[0] == name]


def arr(prop, dtype):
    return np.frombuffer(prop[2], dtype=dtype)


def walk(nodes):
    for n in nodes:
        yield n
        yield from walk(n[2])


def clean(s):
    return s.split('\x00')[0]


def props70(n):
    """Properties70 of a Model/Material node as {name: value tuple}."""
    out = {}
    p = child(n, 'Properties70')
    if p:
        for k in p[2]:
            if k[0] == 'P' and len(k[1]) >= 5:
                out[k[1][0]] = tuple(k[1][4:])
    return out


def geometries(root):
    """Every Mesh geometry as dict(name, id, verts Nx3, tris Mx3 (fan-triangulated), uv per tri corner, mat per tri)."""
    out = []
    for n in walk(root):
        if n[0] != 'Geometry' or len(n[1]) < 3 or n[1][2] != 'Mesh':
            continue
        v = arr(child(n, 'Vertices')[1][0], '<f8').reshape(-1, 3)
        pv = arr(child(n, 'PolygonVertexIndex')[1][0], '<i4')
        # polygons -> triangle fans; remember polygon index per triangle
        tris, poly_of = [], []
        start, pi = 0, 0
        for i, x in enumerate(pv):
            if x < 0:
                idx = list(pv[start:i + 1]); idx[-1] = ~idx[-1]
                for j in range(1, len(idx) - 1):
                    tris.append((idx[0], idx[j], idx[j + 1])); poly_of.append(pi)
                start = i + 1; pi += 1
        # corner (loop) index for UV lookup: loops are the positions in pv
        loops = []
        start = 0
        for i, x in enumerate(pv):
            if x < 0:
                n_in = i + 1 - start
                for j in range(1, n_in - 1):
                    loops.append((start, start + j, start + j + 1))
                start = i + 1
        uv = None
        uvn = child(n, 'LayerElementUV')
        if uvn:
            uvs = arr(child(uvn, 'UV')[1][0], '<f8').reshape(-1, 2)
            uvi = child(uvn, 'UVIndex')
            uvi = arr(uvi[1][0], '<i4') if uvi else None
            mapping = clean(child(uvn, 'MappingInformationType')[1][0])
            uvc = []
            for tl, tp in zip(loops, poly_of):
                if mapping == 'ByPolygonVertex':
                    c = [uvi[k] if uvi is not None else k for k in tl]
                else:
                    c = [0, 0, 0]
                uvc.append([uvs[k] for k in c])
            uv = np.array(uvc)
        mats = None
        mn = child(n, 'LayerElementMaterial')
        if mn:
            m = arr(child(mn, 'Materials')[1][0], '<i4')
            mapping = clean(child(mn, 'MappingInformationType')[1][0])
            mats = np.array([m[p] if mapping == 'ByPolygon' and len(m) > 1 else m[0] for p in poly_of], int)
        out.append(dict(name=clean(n[1][1]), id=n[1][0], verts=v, tris=np.array(tris, int), uv=uv, mat=mats,
                        loops=np.array(loops, int), polys=len(set(poly_of))))
    return out


def materials(root):
    """{material id: (name, diffuse rgb 0..1)}"""
    out = {}
    for n in walk(root):
        if n[0] == 'Material':
            p = props70(n)
            d = p.get('DiffuseColor') or p.get('Diffuse') or (0.8, 0.8, 0.8)
            out[n[1][0]] = (clean(n[1][1]), tuple(float(x) for x in d[:3]), p)
    return out


def models(root):
    out = []
    for n in walk(root):
        if n[0] == 'Model':
            p = props70(n)
            out.append((clean(n[1][1]), n[1][2], p))
    return out


def global_settings(root):
    for n in root:
        if n[0] == 'GlobalSettings':
            return props70(n)
    return {}


def connections(root):
    """list of (type, child id, parent id)"""
    out = []
    for n in root:
        if n[0] == 'Connections':
            for c in n[2]:
                if c[0] == 'C':
                    out.append((c[1][0], c[1][1], c[1][2]))
    return out
