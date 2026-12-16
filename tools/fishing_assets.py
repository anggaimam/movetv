#!/usr/bin/env python3
"""F-00a: converts the supplied fishing FBX/OBJ models into Wiggle Play .mesh files (game axes, metres, palette ramps, baked AO).

Usage:
  python3 tools/fishing_assets.py <ship|rod|lures|fish|all> --src <folder with boat/ rod/ lures/ fish/>
         [--out app/src/main/assets/fishing/meshes] [--sheets docs] [--config tools/fishing_assets.json]

Needs: numpy, scipy, trimesh, fast-simplification (pip), matplotlib; embreex is optional (faster ray casting, same result).
Never touches the network. Deterministic: running twice gives byte-identical files (fixed seeds, sorted iteration).

Pipeline per asset: read (FBX transform applied) -> orient/scale/centre to game axes (+Y up, forward +Z, metres) ->
weld -> decimate (fast-simplification, Hausdorff error measured) -> label every triangle with a palette ramp (material or rule) ->
bake per-vertex AO (64 rays) or fish countershade into the ramp position t -> crease-split normals (35 degrees) ->
write MTVM v1 (see tools/glb_to_mesh.py) with uv = PaletteSwatches ramp uv.
Outputs: <name>.mesh, index.json (ramps to register with PaletteSwatches.setRamp, tris, sizes, emissive/shiny parts),
markers.json, contact sheets, LICENSES/fishing-assets.txt.
"""
import argparse
import json
import math
import os
import struct
import sys

import numpy as np
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
from scipy.spatial import cKDTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import fbx_reader as FBX  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
BLOCK, SIZE, PER_ROW = 16, 512, 32


class StopAndReport(Exception):
    """An input breaks an assumption of ticket F-00a; the builder reports instead of guessing."""


# ---------------------------------------------------------------- small helpers

def hex2rgb(h):
    h = h.lstrip('#')
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float) / 255.0


def rgb2hex(c):
    c = np.clip(np.round(np.asarray(c) * 255), 0, 255).astype(int)
    return '#%02X%02X%02X' % tuple(c)


def auto_ramp(rgb):
    """Dark/light ends for a base colour (the base sits at t about 0.6)."""
    rgb = np.clip(np.asarray(rgb, float), 0, 1)
    return rgb2hex(rgb * 0.55), rgb2hex(np.minimum(1.0, rgb * 1.08 + 0.06))


def rot_xyz(e):
    a, b, c = np.radians(e)
    rx = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    ry = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    rz = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return rz @ ry @ rx


def rot_axis(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == 'x':
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == 'y':
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


class Mesh:
    """Welded triangle mesh in metres. fmat = material name per face."""

    def __init__(self, V, Fc, fmat):
        self.V = np.asarray(V, float)
        self.F = np.asarray(Fc, int)
        self.fmat = np.asarray(fmat, object)

    def weld(self, dec=5):
        u, inv = np.unique(np.round(self.V, dec), axis=0, return_inverse=True)
        f = inv.reshape(-1)[self.F]
        keep = (f[:, 0] != f[:, 1]) & (f[:, 1] != f[:, 2]) & (f[:, 0] != f[:, 2])
        return Mesh(u, f[keep], self.fmat[keep])

    def face_normals(self):
        a, b, c = (self.V[self.F[:, i]] for i in range(3))
        n = np.cross(b - a, c - a)
        ln = np.linalg.norm(n, axis=1)
        return n / np.maximum(ln, 1e-12)[:, None], ln * 0.5

    def vertex_normals(self):
        fn, area = self.face_normals()
        vn = np.zeros_like(self.V)
        for i in range(3):
            np.add.at(vn, self.F[:, i], fn * area[:, None])
        return vn / np.maximum(np.linalg.norm(vn, axis=1), 1e-12)[:, None]

    def bounds(self):
        return self.V.min(0), self.V.max(0)

    def tri_count(self):
        return len(self.F)

    def transformed(self, M=None, scale=1.0, offset=None):
        V = self.V.copy()
        if M is not None:
            V = V @ M.T
        V = V * scale
        if offset is not None:
            V = V + offset
        return Mesh(V, self.F, self.fmat)

    def components(self):
        n = len(self.V)
        r = np.r_[self.F[:, 0], self.F[:, 1], self.F[:, 2]]
        c = np.r_[self.F[:, 1], self.F[:, 2], self.F[:, 0]]
        k, lab = connected_components(coo_matrix((np.ones(len(r)), (r, c)), shape=(n, n)), directed=False)
        return k, lab


def subset(m, mask):
    f = m.F[mask]
    used = np.unique(f)
    remap = -np.ones(len(m.V), int)
    remap[used] = np.arange(len(used))
    return Mesh(m.V[used], remap[f], m.fmat[mask])


# ---------------------------------------------------------------- readers

def load_fbx(path):
    ver, root = FBX.parse(path)
    geos = FBX.geometries(root)
    if len(geos) != 1:
        raise StopAndReport('%s: %d mesh geometries (expected 1)' % (path, len(geos)))
    g = geos[0]
    models = [n for n in FBX.walk(root) if n[0] == 'Model']
    if len(models) != 1:
        raise StopAndReport('%s: %d models (expected 1)' % (path, len(models)))
    mdl = models[0]
    p = FBX.props70(mdl)
    rot = p.get('Lcl Rotation', (0, 0, 0))
    scl = p.get('Lcl Scaling', (1, 1, 1))
    for bad in ('PreRotation', 'PostRotation', 'GeometricRotation', 'GeometricScaling'):
        if bad in p and any(abs(x) > 1e-6 for x in p[bad][:3]) and bad != 'GeometricScaling':
            raise StopAndReport('%s: unsupported transform property %s' % (path, bad))
    M = rot_xyz(rot[:3])
    V = (g['verts'] * np.array(scl[:3], float)) @ M.T * 0.01   # FBX unit is cm (UnitScaleFactor 1): cm -> m
    mats = FBX.materials(root)
    cons = FBX.connections(root)
    slots = [c[1] for c in cons if c[2] == mdl[1][0] and c[1] in mats]
    names = [mats[s][0] for s in slots]
    cols = {mats[s][0]: mats[s][1] for s in slots}
    if g['mat'] is None or not names:
        fm = np.array(['default'] * len(g['tris']), object)
    else:
        fm = np.array([names[min(i, len(names) - 1)] for i in g['mat']], object)
    info = dict(unitScale=FBX.global_settings(root).get('UnitScaleFactor'), lclRotation=list(rot[:3]),
                lclScaling=[float(x) for x in scl[:3]], materials=cols, sourceTris=len(g['tris']), sourceVerts=len(g['verts']))
    return Mesh(V, g['tris'], fm), info


def load_obj(path):
    """-> {object name: Mesh} (faces fan-triangulated; materials by usemtl)."""
    V, objs, cur, mat = [], {}, None, 'default'
    for line in open(path, errors='replace'):
        t = line.split()
        if not t:
            continue
        if t[0] == 'v':
            V.append([float(t[1]), float(t[2]), float(t[3])])
        elif t[0] == 'o':
            cur = t[1]
            objs.setdefault(cur, ([], []))
        elif t[0] == 'usemtl':
            mat = t[1]
        elif t[0] == 'f':
            if cur is None:
                cur = 'obj'
                objs.setdefault(cur, ([], []))
            idx = [int(x.split('/')[0]) for x in t[1:]]
            idx = [i - 1 if i > 0 else len(V) + i for i in idx]
            for j in range(1, len(idx) - 1):
                objs[cur][0].append((idx[0], idx[j], idx[j + 1]))
                objs[cur][1].append(mat)
    V = np.array(V, float)
    out = {}
    for name, (fs, ms) in objs.items():
        f = np.array(fs, int)
        used = np.unique(f)
        remap = -np.ones(len(V), int)
        remap[used] = np.arange(len(used))
        out[name] = Mesh(V[used], remap[f], np.array(ms, object))
    return out


# ---------------------------------------------------------------- orientation

def pca_axes(V):
    c = V - V.mean(0)
    w, vec = np.linalg.eigh(c.T @ c)
    order = np.argsort(w)[::-1]
    return vec[:, order]          # columns: longest, middle, shortest


def spread(V, axis_vals, lo, hi, axes_other):
    """Mean distance from the axis of the vertices whose coordinate is in [lo, hi]."""
    sel = (axis_vals >= lo) & (axis_vals <= hi)
    if sel.sum() < 3:
        return 0.0
    P = V[sel][:, axes_other]
    return float(np.linalg.norm(P - P.mean(0), axis=1).mean())


def orient(m, cfg, notes):
    """Rotates the mesh so the length runs along Z (head toward +Z), Y is up, then scales to lengthM."""
    V = m.V
    mode = cfg.get('align', 'none')
    M = np.eye(3)
    if mode == 'pca':
        ax = pca_axes(V)
        # longest -> Z, middle -> X, shortest -> Y (right-handed: X = Y x Z)
        z = ax[:, 0]
        y = ax[:, 2]
        x = np.cross(y, z)
        M = np.array([x, y, z])
        if cfg.get('upFlip'):
            M = np.diag([-1, 1, -1]) @ M if False else rot_axis('z', 180) @ M
        m = m.transformed(M)
    for r in cfg.get('rotate', []):
        m = m.transformed(rot_axis(r[0], r[1]))
    V = m.V
    z = V[:, 2]
    lo, hi = z.min(), z.max()
    L = hi - lo
    head = cfg.get('head', '+')
    s_lo = spread(V, z, lo, lo + 0.2 * L, [0, 1])
    s_hi = spread(V, z, hi - 0.2 * L, hi, [0, 1])
    if head in ('wide', 'thin', 'bow'):
        want_hi = (s_hi > s_lo) if head == 'wide' else (s_hi < s_lo)
        ratio = max(s_hi, s_lo) / max(min(s_hi, s_lo), 1e-9)
        notes.append('head rule %s: end spreads %.3f (-Z) / %.3f (+Z), ratio %.2f' % (head, s_lo, s_hi, ratio))
        if head == 'bow' and ratio < cfg.get('minRatio', 1.15):
            raise StopAndReport('bow cannot be identified: end spreads %.3f vs %.3f (ratio %.2f)' % (s_lo, s_hi, ratio))
        if not want_hi:
            m = m.transformed(rot_axis('y', 180))
    elif head.startswith('mat:'):
        sel = np.array([str(x) == head[4:] for x in m.fmat])
        if not sel.any():
            raise StopAndReport('head material %s not found' % head[4:])
        c = m.V[m.F[sel]].reshape(-1, 3).mean(0)
        if c[2] < 0.5 * (lo + hi):
            m = m.transformed(rot_axis('y', 180))
    elif head == '-':
        m = m.transformed(rot_axis('y', 180))
    V = m.V
    L = V[:, 2].max() - V[:, 2].min()
    natural = L
    scale = cfg['lengthM'] / L
    m = m.transformed(None, scale)
    return m, natural, scale


def centre(m, cfg, notes):
    """Moves the origin per the config rule. Returns the mesh and the offset applied (for markers)."""
    V = m.V
    lo, hi = V.min(0), V.max(0)
    o = cfg.get('origin', 'bbox')
    if o == 'bbox':
        off = (lo + hi) / 2
    elif o == 'hull':   # ship: middle of the hull in x/z, keel at keelY
        off = np.array([(lo[0] + hi[0]) / 2, lo[1] - cfg['keelY'], (lo[2] + hi[2]) / 2])
    elif o == 'butt':   # rod: along the length at a fraction from the butt end, x/y at the axis
        zc = lo[2] + cfg['gripFrac'] * (hi[2] - lo[2])
        sel = np.argsort(np.abs(V[:, 2] - zc))[:24]       # the vertices nearest that station along the rod
        off = np.array([V[sel, 0].mean(), V[sel, 1].mean(), zc])
    elif o == 'head':   # lures: the head tip along +Z (or the eyes' centroid)
        if cfg.get('eyeMat'):
            sel = np.array([str(x) == cfg['eyeMat'] for x in m.fmat])
            off = m.V[m.F[sel]].reshape(-1, 3).mean(0)
            off[2] = hi[2] - cfg.get('eyeBack', 0.0)
        else:
            tip = V[V[:, 2] > hi[2] - 0.02 * (hi[2] - lo[2])]
            off = np.array([tip[:, 0].mean(), tip[:, 1].mean(), hi[2]])
    else:
        raise StopAndReport('unknown origin rule ' + o)
    return m.transformed(None, 1.0, -off), off


# ---------------------------------------------------------------- decimation

def sample_surface(m, n, rng):
    fn, area = m.face_normals()
    p = area / area.sum()
    fi = rng.choice(len(m.F), size=n, p=p)
    r1, r2 = rng.random(n), rng.random(n)
    s = np.sqrt(r1)
    a, b, c = (m.V[m.F[fi, i]] for i in range(3))
    return (1 - s)[:, None] * a + (s * (1 - r2))[:, None] * b + (s * r2)[:, None] * c


def hausdorff_pct(a, b, ref_len, seed=7):
    """Symmetric Hausdorff distance between two surfaces (closest point on the triangles) as % of ref_len."""
    import trimesh
    rng = np.random.default_rng(seed)
    ta = trimesh.Trimesh(a.V, a.F, process=False)
    tb = trimesh.Trimesh(b.V, b.F, process=False)
    worst, allp = 0.0, []
    for src, dst_t, n in ((a, tb, 12000), (b, ta, 12000)):
        pts = sample_surface(src, n, rng)
        _, d, _ = dst_t.nearest.on_surface(pts)
        worst = max(worst, float(d.max()))
        allp.append(d)
    hausdorff_pct.p995 = 100.0 * float(np.percentile(np.concatenate(allp), 99.5)) / ref_len
    return 100.0 * worst / ref_len


def _simplify_to(big, budget, agg, sc=1.0):
    """fast-simplification collapses by absolute error thresholds, so tiny models (a 2 cm sinker) stall: work at scale sc."""
    import fast_simplification as fs
    if len(big.F) <= budget:
        return big.V, big.F
    best = None
    for a in (agg, 7.0, 10.0):
        target = budget
        for _ in range(14):
            V, Fc = fs.simplify(big.V * sc, big.F.astype(np.int32), target_count=int(target), agg=a, preserve_border=False)
            V = V / sc
            if len(Fc) <= budget:
                return V, Fc
            if best is None or len(Fc) < len(best[1]):
                best = (V, Fc)
            target = int(target * 0.97)
    if best is not None and len(best[1]) <= budget * 1.15 + 4:
        return best
    return cluster_to(big.V, big.F, budget)


def cluster_to(V, Fc, budget):
    """Fallback when the quadric simplifier stalls (e.g. a torus-shaped sinker): vertex clustering on a grid, the cell size
    found by bisection so the result has at most `budget` triangles (as many as fit)."""
    V = np.asarray(V, float)
    Fc = np.asarray(Fc, int)
    lo = V.min(0)
    ext = float(np.ptp(V, axis=0).max())

    def run(cell):
        key = np.floor((V - lo) / cell).astype(np.int64)
        _, inv = np.unique(key, axis=0, return_inverse=True)
        inv = inv.reshape(-1)
        n = inv.max() + 1
        cnt = np.bincount(inv, minlength=n).astype(float)
        nv = np.stack([np.bincount(inv, V[:, a], minlength=n) / cnt for a in range(3)], 1)
        f = inv[Fc]
        ok = (f[:, 0] != f[:, 1]) & (f[:, 1] != f[:, 2]) & (f[:, 0] != f[:, 2])
        f = f[ok]
        srt = np.sort(f, axis=1)
        _, first = np.unique(srt, axis=0, return_index=True)
        return nv, f[np.sort(first)]

    a, b = ext / 400.0, ext / 1.5
    best = run(b)
    for _ in range(30):
        mid = math.sqrt(a * b)
        r = run(mid)
        if len(r[1]) <= budget:
            best = r
            b = mid
        else:
            a = mid
    return best


def _allocate(w, floor, cap, limit):
    """Water-filling: triangles per piece proportional to w, within [floor, cap], summing to at most limit."""
    n = len(w)
    b = np.minimum(floor, cap).astype(float)
    free = np.ones(n, bool)
    left = limit - b.sum()
    for _ in range(20):
        if left <= 0.5 or not free.any():
            break
        share = left * w * free / max((w * free).sum(), 1e-12)
        nb = np.minimum(b + share, cap)
        used = nb.sum() - b.sum()
        b = nb
        left -= used
        free = b < cap - 1e-9
    return np.floor(b).astype(int)


def decimate(m, limit, notes, agg=5.0, tol_pct=0.7, floor_tris=6):
    """Reduces to at most `limit` triangles piece by piece (connected components); materials follow the nearest source triangle.

    Small pieces (rails, poles, hooks, eyes) vanish first under a global quadric pass and cause the large Hausdorff errors.
    Instead every piece gets its own triangle budget: proportional to its importance (bounding diagonal) at first, then
    re-balanced for a few rounds toward the pieces that are farthest from their source (error-driven).
    """
    import trimesh
    m = m.weld()
    if len(m.F) <= limit:
        return m, m
    src = m
    k, lab = src.components()
    fcomp = lab[src.F[:, 0]]
    pieces = [subset(src, fcomp == i) for i in range(k)]
    sizes = np.array([len(p.F) for p in pieces])
    ref = float((src.V.max(0) - src.V.min(0)).max())
    w = np.array([max(float(np.linalg.norm(np.ptp(p.V, axis=0))), 1e-4) for p in pieces])
    floor = np.minimum(sizes, floor_tris)
    best = None
    for it in range(16):
        b = _allocate(w, floor, sizes, limit)
        outs, errs = [], np.zeros(k)
        for i, p in enumerate(pieces):
            if sizes[i] <= b[i]:
                outs.append((p.V, p.F))
                continue
            V, Fc = _simplify_to(p, int(b[i]), agg, 10.0 / ref)
            if len(Fc) < 1:                  # collapsed to nothing: keep the piece as it is
                V, Fc = p.V, p.F
            if len(Fc) > b[i]:
                floor[i] = len(Fc)            # the simplifier cannot go lower for this piece: reserve what it needs
            outs.append((V, Fc))
            if len(Fc) < len(p.F):
                tb = trimesh.Trimesh(V, Fc, process=False)
                _, d, _ = tb.nearest.on_surface(p.V[p.F].mean(1))
                errs[i] = d.max() / ref * 100.0
        total = sum(len(o[1]) for o in outs)
        if total <= limit and (best is None or errs.max() < best[0]):
            best = (errs.max(), outs, errs.copy())
        if errs.max() <= tol_pct * 0.5 and total <= limit:
            break
        grow = np.clip(errs / max(tol_pct * 0.5, 1e-6), 0.6, 3.0)
        w = w * np.where(errs > 0, grow ** 1.0, 0.92)
    if best is None:
        # no round fitted (some pieces refuse to simplify below their budget): shave the biggest pieces until it fits
        outs = [list(o) for o in outs]
        for _ in range(200):
            total = sum(len(o[1]) for o in outs)
            if total <= limit:
                break
            i = int(np.argmax([len(o[1]) for o in outs]))
            tgt = max(floor_tris, len(outs[i][1]) - max(2, total - limit))
            pi = Mesh(outs[i][0], outs[i][1], np.array(['x'] * len(outs[i][1]), object))
            V, Fc = _simplify_to(pi, int(tgt), 10.0, 10.0 / ref)
            if len(Fc) >= len(outs[i][1]):
                break
            outs[i] = [V, Fc]
        if sum(len(o[1]) for o in outs) > limit:
            raise StopAndReport('could not reach %d triangles' % limit)
        best = (errs.max(), outs, errs)
    _, outs, errs = best
    Vs, Fs, off = [], [], 0
    for V, Fc in outs:
        Vs.append(V)
        Fs.append(np.asarray(Fc) + off)
        off += len(V)
    o = Mesh(np.vstack(Vs), np.vstack(Fs), np.array(['default'] * sum(len(f) for f in Fs), object))
    # materials: nearest source triangle (before welding, so faces and labels stay aligned)
    _, nn = cKDTree(src.V[src.F].mean(1)).query(o.V[o.F].mean(1))
    o.fmat = src.fmat[nn]
    o = o.weld()
    notes.append('decimated %d -> %d triangles in %d pieces (worst piece error %.2f%%)' % (len(src.F), len(o.F), k, errs.max()))
    return o, src


# ---------------------------------------------------------------- AO and shading

def hemisphere_dirs(n=64):
    i = np.arange(n) + 0.5
    phi = i * math.pi * (3 - math.sqrt(5))
    cos_t = np.sqrt(1 - i / n)       # cosine-weighted
    sin_t = np.sqrt(1 - cos_t ** 2)
    return np.stack([np.cos(phi) * sin_t, np.sin(phi) * sin_t, cos_t], 1)


def bake_ao(m, rays=64, seed=1234):
    """Per-vertex openness 0..1 (1 = open sky) by hemisphere ray casting against the mesh itself."""
    import trimesh
    tm = trimesh.Trimesh(m.V, m.F, process=False)
    try:
        from trimesh.ray.ray_pyembree import RayMeshIntersector
        isect = RayMeshIntersector(tm)
    except Exception:
        from trimesh.ray.ray_triangle import RayMeshIntersector
        isect = RayMeshIntersector(tm)
    vn = m.vertex_normals()
    ext = float(np.linalg.norm(m.V.max(0) - m.V.min(0)))
    rng = np.random.default_rng(seed)
    base = hemisphere_dirs(rays)
    n = len(m.V)
    # local frame per vertex
    helper = np.where(np.abs(vn[:, [1]]) < 0.9, np.array([[0.0, 1.0, 0.0]]), np.array([[1.0, 0.0, 0.0]]))
    t1 = np.cross(helper, vn)
    t1 /= np.maximum(np.linalg.norm(t1, axis=1), 1e-12)[:, None]
    t2 = np.cross(vn, t1)
    ang = rng.random(n) * 2 * math.pi
    ca, sa = np.cos(ang)[:, None], np.sin(ang)[:, None]
    t1r, t2r = t1 * ca + t2 * sa, -t1 * sa + t2 * ca
    d = (base[None, :, 0, None] * t1r[:, None, :] + base[None, :, 1, None] * t2r[:, None, :]
         + base[None, :, 2, None] * vn[:, None, :])
    o = (m.V + vn * ext * 1e-3)[:, None, :].repeat(rays, 1)
    hit = np.zeros(n * rays, bool)
    CH = 60000
    o2, d2 = o.reshape(-1, 3), d.reshape(-1, 3)
    for s in range(0, len(o2), CH):
        hit[s:s + CH] = isect.intersects_any(o2[s:s + CH], d2[s:s + CH])
    return 1.0 - hit.reshape(n, rays).mean(1)


def crease_vertices(m, face_sw, face_part, vt, parts):
    """Builds output parts: dict part -> (pos, nrm, sw, t, idx). Normals split at 35 degrees, vertices per swatch."""
    fn, area = m.face_normals()
    cos_c = math.cos(math.radians(35))
    inc = [[] for _ in range(len(m.V))]
    for fi, f in enumerate(m.F):
        for c in range(3):
            inc[f[c]].append(fi)
    out = {p: dict(pos=[], nrm=[], sw=[], t=[], idx=[], key={}) for p in parts}
    for fi, f in enumerate(m.F):
        P = out[face_part[fi]]
        tri = []
        for c in range(3):
            v = f[c]
            acc = np.zeros(3)
            for fj in inc[v]:
                if fn[fj] @ fn[fi] > cos_c:
                    acc += fn[fj] * area[fj]
            nl = np.linalg.norm(acc)
            nrm = acc / nl if nl > 1e-12 else fn[fi]
            key = (v, int(face_sw[fi]), tuple(np.round(nrm, 2)))
            j = P['key'].get(key)
            if j is None:
                j = len(P['pos'])
                P['key'][key] = j
                P['pos'].append(m.V[v])
                P['nrm'].append(nrm)
                P['sw'].append(int(face_sw[fi]))
                P['t'].append(float(vt[v]))
            tri.append(j)
        P['idx'].append(tri)
    res = {}
    for p, P in out.items():
        res[p] = dict(pos=np.array(P['pos'], float).reshape(-1, 3), nrm=np.array(P['nrm'], float).reshape(-1, 3),
                      sw=np.array(P['sw'], int), t=np.array(P['t'], float), idx=np.array(P['idx'], int).reshape(-1, 3))
    return res


# ---------------------------------------------------------------- ramps registry

class Ramps:
    """Named ramps -> swatch indices (sorted by name, so every sub-command agrees)."""

    def __init__(self, cfg, src):
        self.table = {}
        for k, v in cfg['ramps'].items():
            self.table[k] = (v[0], v[1])
        self.auto = {}
        for name, lc in cfg['lures'].items():
            path = os.path.join(src, lc['file'])
            if not os.path.exists(path):
                continue
            _, info = load_fbx(path)
            for mat, col in info['materials'].items():
                ov = lc.get('override', {}).get(mat)
                col = hex2rgb(ov) if ov else np.array(col)
                dark, light = auto_ramp(col)
                rn = 'c_' + dark[1:] + light[1:]
                self.table[rn] = (dark, light)
                self.auto[(name, mat)] = rn
        self.names = sorted(self.table)
        base = cfg.get('rampBase', 0)
        self.swatch = {n: base + i for i, n in enumerate(self.names)}
        if len(self.names) > 128:
            raise StopAndReport('more than 128 ramps')

    def of_material(self, asset, mat, cfgmap):
        if mat in cfgmap:
            return cfgmap[mat]
        return self.auto[(asset, mat)]

    def colour(self, name, t):
        d, l = hex2rgb(self.table[name][0]), hex2rgb(self.table[name][1])
        return d + (l - d) * t


def uv_of(sw, t):
    u = (BLOCK * (sw % PER_ROW) + 0.5 + min(1.0, max(0.0, t)) * (BLOCK - 1)) / SIZE
    v = (BLOCK * (1 + sw // PER_ROW) + BLOCK / 2.0) / SIZE
    return u, v


# ---------------------------------------------------------------- writing

def write_mesh(path, parts):
    """parts: [(name, dict(pos,nrm,sw,t,idx))] -> MTVM v1 (tools/glb_to_mesh.py layout)."""
    out = bytearray()
    out += b'MTVM' + struct.pack('<HHB', 1, len(parts), 0)
    for name, P in parts:
        if len(P['pos']) > 65535:
            raise StopAndReport('%s: part %s has %d vertices (>65535)' % (path, name, len(P['pos'])))
        nb = name.encode()
        out += struct.pack('<H', len(nb)) + nb + struct.pack('<h', -1)
        out += struct.pack('<3f', 0, 0, 0) + struct.pack('<4f', 0, 0, 0, 1) + struct.pack('<3f', 1, 1, 1)
        out += struct.pack('<II', len(P['pos']), len(P['idx']) * 3)
        for p, n, sw, t in zip(P['pos'], P['nrm'], P['sw'], P['t']):
            u, v = uv_of(int(sw), float(t))
            out += struct.pack('<8f', p[0], p[1], p[2], n[0], n[1], n[2], u, v)
        out += struct.pack('<%dH' % (len(P['idx']) * 3), *P['idx'].reshape(-1))
    with open(path, 'wb') as f:
        f.write(out)


def mesh_bounds(parts):
    P = np.concatenate([p['pos'] for _, p in parts])
    return P.min(0), P.max(0)


# ---------------------------------------------------------------- contact sheet

def contact_sheet(path, title, parts, ramps, markers, info_lines, zoom=None):
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    from matplotlib.collections import PolyCollection
    ncol = 4 if zoom else 3
    fig, axs = plt.subplots(1, ncol, figsize=(5 * ncol, 5.6))
    allp = np.concatenate([p['pos'] for _, p in parts])
    lo, hi = allp.min(0), allp.max(0)
    ctr, ext = (lo + hi) / 2, max(hi - lo) * 0.62
    views = [('side (Z right, Y up)', 2, 1, 0, 1), ('top (X right, Z up)', 0, 2, 1, 1), ('front (X right, Y up)', 0, 1, 2, -1)]
    if zoom:
        views.append(('zoom: ' + zoom[0] + ' (side)', 2, 1, 0, 1))
    light = np.array([0.35, 0.8, 0.5])
    light /= np.linalg.norm(light)
    for ax, (name, ax_h, ax_v, ax_d, dsign) in zip(axs, views):
        polys, cols, depth = [], [], []
        for _, P in parts:
            tri = P['idx']
            pos, nrm = P['pos'], P['nrm']
            for k, f in enumerate(tri):
                pts = pos[f]
                fnrm = nrm[f].mean(0)
                shade = 0.6 + 0.4 * max(0.0, float(fnrm @ light))
                col = np.mean([ramps.colour(ramps.names[int(P['sw'][i]) - 0 - ramps_base(ramps)], P['t'][i]) for i in f], 0)
                polys.append(pts[:, [ax_h, ax_v]])
                cols.append(np.clip(col * shade, 0, 1))
                depth.append(dsign * pts[:, ax_d].mean())
        order = np.argsort(depth)
        pc = PolyCollection([polys[i] for i in order], facecolors=[cols[i] for i in order], edgecolors='none')
        ax.add_collection(pc)
        for mk, pt in sorted(markers.items()):
            ax.plot(pt[ax_h], pt[ax_v], 'o', ms=5, mfc='#ff2d55', mec='white', mew=0.8)
            ax.annotate(mk, (pt[ax_h], pt[ax_v]), fontsize=6, xytext=(3, 3), textcoords='offset points')
        if zoom and name.startswith('zoom'):
            ax.set_xlim(zoom[1][ax_h] - zoom[2], zoom[1][ax_h] + zoom[2])
            ax.set_ylim(zoom[1][ax_v] - zoom[2], zoom[1][ax_v] + zoom[2])
        else:
            ax.set_xlim(ctr[ax_h] - ext, ctr[ax_h] + ext)
            ax.set_ylim(ctr[ax_v] - ext, ctr[ax_v] + ext)
        ax.set_aspect('equal')
        ax.set_title(name, fontsize=9)
        ax.grid(alpha=0.25)
    fig.suptitle(title + '   ' + '   '.join(info_lines), fontsize=9)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    fig.savefig(path, dpi=80, bbox_inches='tight')
    plt.close(fig)


_BASE = [0]
ITEMS = []     # (name, parts, entry) of everything built in this run, for the combined sheet


def combined_sheet(path, ramps):
    """One overview PNG: a side view (Z right, Y up) of every mesh built in this run, with name and triangle count."""
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    from matplotlib.collections import PolyCollection
    items = [it for it in ITEMS if not it[0].endswith(('_mid', '_far', '_lod1'))]
    cols = 6
    rows = (len(items) + cols - 1) // cols
    fig, axs = plt.subplots(rows, cols, figsize=(3.1 * cols, 2.5 * rows))
    axs = np.atleast_2d(axs)
    light = np.array([0.35, 0.8, 0.5])
    light /= np.linalg.norm(light)
    for ax in axs.ravel():
        ax.axis('off')
    for ax, (name, parts, ent) in zip(axs.ravel(), items):
        polys, colr, depth = [], [], []
        for _, P in parts:
            for f in P['idx']:
                pts = P['pos'][f]
                shade = 0.6 + 0.4 * max(0.0, float(P['nrm'][f].mean(0) @ light))
                c = np.mean([ramps.colour(ramps.names[int(P['sw'][i]) - ramps_base(ramps)], P['t'][i]) for i in f], 0)
                polys.append(pts[:, [2, 1]])
                colr.append(np.clip(c * shade, 0, 1))
                depth.append(pts[:, 0].mean())
        order = np.argsort(depth)
        ax.add_collection(PolyCollection([polys[i] for i in order], facecolors=[colr[i] for i in order], edgecolors='none'))
        allp = np.concatenate([p['pos'] for _, p in parts])
        lo, hi = allp.min(0), allp.max(0)
        c, e = (lo + hi) / 2, max(hi - lo) * 0.6
        ax.set_xlim(c[2] - e, c[2] + e)
        ax.set_ylim(c[1] - e, c[1] + e)
        ax.set_aspect('equal')
        ax.set_title('%s  %d tris  %.2f m' % (name, ent['tris'], ent['sizeM'][2]), fontsize=7)
        ax.axis('on')
        ax.set_xticks([])
        ax.set_yticks([])
    os.makedirs(os.path.dirname(path), exist_ok=True)
    fig.savefig(path, dpi=70, bbox_inches='tight')
    plt.close(fig)


def ramps_base(_):
    return _BASE[0]


# ---------------------------------------------------------------- asset builders

def finalize(name, m, face_ramp, face_part, parts, ramps, vt, out_dir, markers, extra=None):
    """Bakes everything into out parts and writes <name>.mesh. Returns the index entry and the part dict."""
    sw = np.array([ramps.swatch[r] for r in face_ramp], int)
    res = crease_vertices(m, sw, face_part, vt, parts)
    plist = [(p, res[p]) for p in parts if len(res[p]['idx'])]
    write_mesh(os.path.join(out_dir, name + '.mesh'), plist)
    lo, hi = mesh_bounds(plist)
    ent = dict(file=name + '.mesh', tris=int(sum(len(p['idx']) for _, p in plist)), verts=int(sum(len(p['pos']) for _, p in plist)),
               sizeM=[round(float(x), 3) for x in (hi - lo)], boundsMin=[round(float(x), 3) for x in lo],
               boundsMax=[round(float(x), 3) for x in hi], parts=[p for p, _ in plist])
    if extra:
        ent.update(extra)
    ITEMS.append((name, plist, ent))
    return ent, plist


def ao_to_t(open_, lo=0.25):
    return lo + (1.0 - lo) * np.clip(open_, 0, 1)


def build_ship(cfg, ramps, src, out_dir, sheet_dir, report):
    sc = cfg['ship']
    m, info = load_fbx(os.path.join(src, sc['file']))
    notes = ['FBX: unit %s, Lcl rotation %s, Lcl scaling %s, %d tris' % (info['unitScale'], info['lclRotation'],
                                                                        info['lclScaling'], info['sourceTris'])]
    notes.append('diffuse colours in the FBX: ' + ', '.join('%s=%s' % (k, rgb2hex(v)) for k, v in info['materials'].items()))
    m = m.weld()
    # units check: the model must come out about lengthM long without any extra scaling
    L0 = m.V[:, 2].max() - m.V[:, 2].min()
    if abs(L0 - sc['lengthM']) > 0.3:
        raise StopAndReport('ship length %.2f m after the FBX transform, expected %.1f +/-0.3 (units not metres?)' % (L0, sc['lengthM']))
    m, nat, scale = orient(m, sc, notes)
    m, off = centre(m, sc, notes)
    ref = m.V.max(0) - m.V.min(0)
    refL = float(ref.max())
    entries, markers_all = {}, {}
    for lod, limit in (('ship', sc['tris']), ('ship_lod1', sc['lod1'])):
        d, srcm = decimate(m, limit, notes)
        err = hausdorff_pct(d, srcm, refL)
        p995 = hausdorff_pct.p995
        lim = 1.5
        exceeds = err > lim
        if lod == 'ship' and exceeds:
            raise StopAndReport('%s decimation error %.2f%% (99.5th percentile %.2f%%) > 1.5%% at %d triangles' % (lod, err, p995, limit))
        fr = [ramps.of_material('ship', str(x), sc['materials']) for x in d.fmat]
        cy = d.V[d.F].mean(1)[:, 1]
        for i, mat in enumerate(d.fmat):
            band = sc.get('bands', {}).get(str(mat))
            if band:
                fr[i] = band['above'] if cy[i] > band['splitY'] else band['below']
        fpart = ['light' if str(x) in sc['emissive'] else 'hull' for x in d.fmat]
        t = ao_to_t(bake_ao(d))
        ent, plist = finalize(lod, d, fr, fpart, ['hull', 'light'], ramps, t, out_dir, {},
                              dict(sourceTris=info['sourceTris'], errorPct=round(err, 3), errorP995Pct=round(p995, 3),
                                   exceedsErrorLimit=bool(exceeds), emissiveParts=['light']))
        entries[lod] = ent
        if exceeds:
            notes.append('REPORT: %s Hausdorff error %.2f%% (99.5th percentile %.2f%%) exceeds the 1.5%% limit at %d triangles' % (
                lod, err, p995, limit))
        report.append((lod, info['sourceTris'], ent['tris'], err, ent['sizeM']))
        if lod == 'ship':
            mk = ship_markers(d, sc)
            dist = check_markers(d, mk, {'pov'}, 0.3)
            notes.append('ship marker distances to the mesh (m): ' + ', '.join('%s %.2f' % kv for kv in sorted(dist.items())))
            far = {k: v for k, v in dist.items() if v > 0.3}
            if far:
                notes.append('REPORT: ship markers farther than 0.3 m from the geometry: %s' % far)
            markers_all['ship'] = mk
            contact_sheet(os.path.join(sheet_dir, 'fishing_contact_ship.png'), 'ship  %d tris  %.2f x %.2f x %.2f m' % (
                ent['tris'], *ent['sizeM'][::-1][::-1]), plist, ramps, mk, notes[-1:])
    return entries, markers_all, notes


def plane_cut(m, axis, value):
    """Points where the mesh edges cross the plane coord[axis] = value."""
    pts = []
    for i, j in ((0, 1), (1, 2), (2, 0)):
        a, b = m.V[m.F[:, i]], m.V[m.F[:, j]]
        da, db = a[:, axis] - value, b[:, axis] - value
        sel = da * db < 0
        t = (da[sel] / (da[sel] - db[sel]))[:, None]
        pts.append(a[sel] + (b[sel] - a[sel]) * t)
    return np.concatenate(pts)


def ship_markers(m, sc):
    """Markers by geometry rules (game axes: bow +Z, waterline y = 0)."""
    V = m.V
    lo, hi = V.min(0), V.max(0)
    bowz, sternz = hi[2], lo[2]
    fn, _ = m.face_normals()
    cen = m.V[m.F].mean(1)

    def deck_y(x, z, r=0.8):
        sel = (np.abs(cen[:, 0] - x) < r) & (np.abs(cen[:, 2] - z) < r) & (fn[:, 1] > 0.6) & (cen[:, 1] > 0.3)
        return float(np.median(cen[sel, 1])) if sel.any() else float(lo[1])

    wl = plane_cut(m, 1, 0.0)                              # the waterline: the mesh cut by the plane y = 0
    xmid = float((lo[0] + hi[0]) / 2)
    pov_z = bowz - sc.get('povBack', 1.0)
    pov = [round(xmid, 3), round(deck_y(xmid, pov_z) + 1.6, 3), round(pov_z, 3)]
    stem = V[V[:, 2] > bowz - 0.06]
    anchor = [round(float(stem[:, 0].mean()), 3), round(float(stem[:, 1].max()), 3), round(float(stem[:, 2].max()), 3)]
    lamp_sel = np.array([str(x) == 'Light' for x in m.fmat])
    lampv = m.V[m.F[lamp_sel]].reshape(-1, 3).mean(0) if lamp_sel.any() else np.array([0, hi[1], 0])
    # nearest real vertex to the light centre so the marker lies on the geometry
    lampv = V[np.argmin(np.linalg.norm(V - lampv, axis=1))]
    zb = float(wl[:, 2].max()) - 0.35 * float(wl[:, 2].max() - wl[:, 2].min())
    bandb = wl[np.argsort(np.abs(wl[:, 2] - zb))[:12]]
    zs = float(wl[:, 2].min())
    bands = wl[np.argsort(wl[:, 2])[:6]]
    return {
        'pov': pov, 'anchorPoint': anchor, 'lamp': [round(float(x), 3) for x in lampv],
        'wakeLeft': [round(float(bandb[:, 0].min()), 3), 0.0, round(zb, 3)],
        'wakeRight': [round(float(bandb[:, 0].max()), 3), 0.0, round(zb, 3)],
        'sternChurn': [round(float(bands[:, 0].mean()), 3), 0.0, round(zs, 3)],
        'bowSpray': [round(float(wl[wl[:, 2] > wl[:, 2].max() - 0.1][:, 0].mean()), 3), 0.0, round(float(wl[:, 2].max()), 3)],
    }


def check_markers(m, mk, exempt, tol):
    """Distance of every marker to the mesh surface (closest point). Returns {name: metres}."""
    import trimesh
    tm = trimesh.Trimesh(m.V, m.F, process=False)
    names = [k for k in sorted(mk)]
    _, d, _ = tm.nearest.on_surface(np.array([mk[k] for k in names], float))
    return {k: round(float(x), 3) for k, x in zip(names, d) if k not in exempt}


def clean_rod(m, rc, notes):
    """The FBX rod also carries a fishing line and some tackle hanging from the tip: drop them, find the crank.

    Rules (all geometry, metres after the FBX transform): the blank is the component with the longest bounding diagonal;
    pieces farther than `offAxis` from its axis (hanging tackle), and the one thin piece that runs along most of it
    (the line), are dropped; pieces sticking out sideways (|x| > handleX, x being the thin axis) are the crank.
    """
    k, lab = m.components()
    fc = lab[m.F[:, 0]]
    diag = np.array([np.linalg.norm(np.ptp(m.V[lab == i], axis=0)) for i in range(k)])
    blank = int(np.argmax(diag))
    bv = m.V[lab == blank]
    ax = pca_axes(bv)[:, 0]
    c0 = bv.mean(0)
    t = (bv - c0) @ ax
    p0, p1 = c0 + ax * t.min(), c0 + ax * t.max()
    L = float(t.max() - t.min())

    def dist_to_axis(P):
        q = (P - c0) @ ax
        return np.linalg.norm(P - (c0 + np.outer(q, ax)), axis=1), q

    drop, crank = [], []
    for i in range(k):
        if i == blank:
            continue
        P = m.V[lab == i]
        d, q = dist_to_axis(P)
        span = float(np.ptp(q))
        if float(d.max()) > rc['offAxis']:
            drop.append(i)                       # hanging tackle
        elif span > 0.6 * L:
            drop.append(i)                       # the fishing line along the blank
        elif float(np.abs(P[:, 0]).max()) > rc['handleX']:
            crank.append(i)
    notes.append('rod: %d components, blank %d (%.2f m), dropped %s (line and tackle), crank %s' % (k, blank, L, drop, crank))
    keep = ~np.isin(fc, drop)
    mm = subset(m, keep)
    # re-find the crank in the reduced mesh by position (component ids change): faces whose |x| exceeds handleX... use centroid
    k2, lab2 = mm.components()
    fc2 = lab2[mm.F[:, 0]]
    crank2 = [i for i in range(k2) if float(np.abs(mm.V[lab2 == i, 0]).max()) > rc['handleX'] and i != int(lab2[np.argmax(np.linalg.norm(mm.V - c0, axis=1)) * 0])]
    crank_mask = np.isin(fc2, crank2)
    # reel centroid (all non-blank pieces within the reel zone near the butt end) decides which side is "down"
    return mm, crank_mask, (c0, ax, L)


def build_rod(cfg, ramps, src, out_dir, sheet_dir, report):
    rc = cfg['rod']
    m, info = load_fbx(os.path.join(src, rc['file']))
    notes = ['FBX: Lcl rotation %s, Lcl scaling %s, %d tris' % (info['lclRotation'], info['lclScaling'], info['sourceTris'])]
    m = m.weld()
    m, crank_mask, (c0, ax, L) = clean_rod(m, rc, notes)
    # align: rod axis -> Z, the thin (crank) axis -> X, up -> Y with the reel hanging below the blank
    zdir = ax if ax[2] > 0 else -ax
    xdir = np.array([1.0, 0.0, 0.0])
    ydir = np.cross(zdir, xdir)
    M = np.array([xdir, ydir, zdir])
    mm = m.transformed(M)
    cen = mm.V.mean(0)
    # reel: faces near the axis centre with the largest cross-section offsets; use the centroid of the non-blank pieces
    k, lab = mm.components()
    sizes = np.array([np.ptp(mm.V[lab == i], axis=0).max() for i in range(k)])
    blank_i = int(np.argmax(sizes))
    others = mm.V[lab != blank_i]
    blank_mid = mm.V[lab == blank_i].mean(0)
    reel_pts = others[np.abs(others[:, 2] - blank_mid[2]) < 0.35 * L] if len(others) else others
    # the reel is near the butt end: take the pieces whose z is in the lower third of the rod
    zlo, zhi = mm.V[:, 2].min(), mm.V[:, 2].max()
    low = others[others[:, 2] < zlo + 0.3 * (zhi - zlo)]
    if len(low) and low[:, 1].mean() > blank_mid[1] + 0.0:
        M = rot_axis('z', 180) @ M
        notes.append('rod: flipped so the reel hangs below the blank')
    mm = m.transformed(M)
    cm_mask = crank_mask
    crank_dir_x = float(np.sign(np.mean(mm.V[mm.F[cm_mask]].reshape(-1, 3)[:, 0]))) if cm_mask.any() else 1.0
    mm = Mesh(mm.V, mm.F, mm.fmat)
    mm, nat, scale = orient(mm, dict(rc, align='none', rotate=[]), notes)
    mm, off = centre(mm, rc, notes)
    sep = bool(crank_mask.any())
    entries, markers = {}, {}
    body = subset(mm, ~crank_mask) if sep else mm
    cz = body.V[body.F].mean(1)[:, 2]
    zmin = body.V[:, 2].min()
    fm = np.array(['grip' if z < zmin + rc['gripLen'] else 'blank' for z in cz], object)
    body.fmat = fm
    kb, labb = body.components()
    fcb = labb[body.F[:, 0]]
    for i in range(kb):
        sel = labb == i
        c = body.V[sel].mean(0)
        sz = np.ptp(body.V[sel], axis=0)
        if abs(c[2]) < rc.get('reelZone', 0.3) and sz.max() < 0.2 and sz.max() > 0.03:
            body.fmat[fcb == i] = 'reel'
    d, srcm = decimate(body, rc['tris'], notes)
    refL = float((d.V.max(0) - d.V.min(0)).max())
    err = hausdorff_pct(d, srcm, refL)
    if err > 1.5:
        raise StopAndReport('rod decimation error %.2f%% > 1.5%% at %d triangles' % (err, rc['tris']))
    fr = [rc['materials'].get(str(x), rc['materials']['blank']) for x in d.fmat]
    t = ao_to_t(bake_ao(d))
    ent, plist = finalize('rod', d, fr, ['rod'] * len(d.F), ['rod'], ramps, t, out_dir, {},
                          dict(sourceTris=info['sourceTris'], errorPct=round(err, 3), crankSeparable=sep))
    entries['rod'] = ent
    plist_all = list(plist)
    mk = {}
    lo, hi = d.V.min(0), d.V.max(0)
    tipv = d.V[d.V[:, 2] > hi[2] - 0.01]
    mk['grip'] = [0.0, 0.0, 0.0]
    mk['tip'] = [round(float(tipv[:, 0].mean()), 3), round(float(tipv[:, 1].mean()), 3), round(float(hi[2]), 3)]
    if sep:
        cm = subset(mm, crank_mask)
        ax_x = np.abs(cm.V[:, 0])
        inner = cm.V[ax_x < ax_x.min() + 0.25 * (ax_x.max() - ax_x.min())]
        piv = inner.mean(0)
        far = cm.V[np.argmax(np.linalg.norm(cm.V[:, 1:] - piv[1:], axis=1))]
        mk['reelPivot'] = [round(float(x), 3) for x in piv]
        mk['crankArmEnd'] = [round(float(x), 3) for x in far]
        cm2 = cm.transformed(None, 1.0, -piv)
        cm2.fmat = np.array(['crank'] * len(cm2.F), object)
        cd, csrc = decimate(cm2, rc['crankTris'], notes)
        cerr = hausdorff_pct(cd, csrc, refL)
        cfr = [rc['materials']['crank']] * len(cd.F)
        ct = ao_to_t(bake_ao(cd))
        cent, cplist = finalize('rod_crank', cd, cfr, ['crank'] * len(cd.F), ['crank'], ramps, ct, out_dir, {},
                                dict(sourceTris=len(cm.F), errorPct=round(cerr, 3), originIs='reelPivot'))
        entries['rod_crank'] = cent
        report.append(('rod_crank', len(cm.F), cent['tris'], cerr, cent['sizeM']))
        for _, P in cplist:
            P['pos'] = P['pos'] + piv
        plist_all += cplist
    else:
        mk['reelPivot'] = [0.03, -0.09, -0.04]
        mk['crankArmEnd'] = [0.05, -0.09, -0.04]
    report.append(('rod', info['sourceTris'], ent['tris'], err, ent['sizeM']))
    contact_sheet(os.path.join(sheet_dir, 'fishing_contact_rod.png'), 'rod+reel  %d tris  crank %s' % (
        ent['tris'], 'separate part' if sep else 'procedural'), plist_all, ramps, mk, notes[-1:],
        zoom=('reel', mk['reelPivot'], 0.12))
    return entries, {'rod': mk}, notes


def build_lures(cfg, ramps, src, out_dir, sheet_dir, report):
    entries, markers_all, notes_all = {}, {}, []
    sheets = []
    for name in sorted(cfg['lures']):
        lc = cfg['lures'][name]
        m, info = load_fbx(os.path.join(src, lc['file']))
        notes = ['%s: FBX Lcl rotation %s, Lcl scaling %s, %d tris' % (name, info['lclRotation'], info['lclScaling'], info['sourceTris'])]
        m = m.weld()
        m, nat, scale = orient(m, lc, notes)
        m, off = centre(m, lc, notes)
        d, srcm = decimate(m, lc['tris'], notes)
        refL = float((d.V.max(0) - d.V.min(0)).max())
        err = hausdorff_pct(d, srcm, refL)
        if err > 1.5:
            notes.append('REPORT: %s Hausdorff error %.2f%% (99.5th percentile %.2f%%) exceeds the 1.5%% limit at %d triangles' % (
                name, err, hausdorff_pct.p995, lc['tris']))
        fr = [ramps.of_material(name, str(x), {}) for x in d.fmat]
        shiny = set(lc.get('shinyMaterials', []))
        fpart = ['shiny' if str(x) in shiny else 'main' for x in d.fmat]
        t = ao_to_t(bake_ao(d))
        ent, plist = finalize('lure_' + name, d, fr, fpart, ['main', 'shiny'], ramps, t, out_dir, {},
                              dict(sourceTris=info['sourceTris'], errorPct=round(err, 3), exceedsErrorLimit=bool(err > 1.5),
                                   shinyParts=['shiny'] if shiny else []))
        entries['lure_' + name] = ent
        lo, hi = d.V.min(0), d.V.max(0)
        mk = {'eyeletA': [0.0, 0.0, round(float(hi[2]), 3)], 'hookPoint': [0.0, round(float(lo[1]), 3), round(float(lo[2]), 3)]}
        # hook point: the lowest vertex among the rear half
        rear = d.V[d.V[:, 2] < 0.5 * (lo[2] + hi[2])]
        mk['hookPoint'] = [round(float(x), 3) for x in rear[np.argmin(rear[:, 1])]]
        markers_all['lure_' + name] = mk
        report.append(('lure_' + name, info['sourceTris'], ent['tris'], err, ent['sizeM']))
        notes_all += notes
        sheets.append((name, plist, mk, ent))
    for name, plist, mk, ent in sheets:
        contact_sheet(os.path.join(sheet_dir, 'fishing_contact_lure_%s.png' % name), 'lure %s  %d tris  length %.0f mm' % (
            name, ent['tris'], ent['sizeM'][2] * 1000), plist, ramps, mk, [])
    # procedural lures
    for pname, fn in (('spoon', proc_spoon), ('popper', proc_popper), ('bobber', proc_bobber), ('worm', proc_worm)):
        pc = cfg['procedural'][pname]
        mm, fr, fpart, vt, mk = fn(pc)
        ent, plist = finalize('lure_' + pname, mm, fr, fpart, ['main', 'shiny'], ramps, vt, out_dir, {},
                              dict(procedural=True, shinyParts=['shiny'] if pname == 'spoon' else []))
        entries['lure_' + pname] = ent
        markers_all['lure_' + pname] = mk
        report.append(('lure_' + pname, 0, ent['tris'], 0.0, ent['sizeM']))
        contact_sheet(os.path.join(sheet_dir, 'fishing_contact_lure_%s.png' % pname), 'lure %s  %d tris (procedural)' % (
            pname, ent['tris']), plist, ramps, mk, [])
    return entries, markers_all, notes_all


# procedural meshes ---------------------------------------------------------------

def _grid(rings, sides, fn):
    """Closed tube grid: fn(i, j) -> xyz; returns V, F (counter-clockwise outward when rings run +Z)."""
    V = np.array([fn(i, j) for i in range(rings) for j in range(sides)], float)
    Fc = []
    for i in range(rings - 1):
        for j in range(sides):
            a, b = i * sides + j, i * sides + (j + 1) % sides
            c, d = (i + 1) * sides + j, (i + 1) * sides + (j + 1) % sides
            Fc += [(a, c, b), (b, c, d)]
    return V, Fc


def _cap(V, Fc, ring_start, sides, centre, flip):
    ci = len(V)
    V = np.vstack([V, centre])
    for j in range(sides):
        a, b = ring_start + j, ring_start + (j + 1) % sides
        Fc.append((ci, b, a) if flip else (ci, a, b))
    return V, Fc


def _join(parts):
    Vs, Fs, ms, off = [], [], [], 0
    for V, Fc, mat in parts:
        Vs.append(V)
        Fs += [(a + off, b + off, c + off) for a, b, c in Fc]
        ms += [mat] * len(Fc)
        off += len(V)
    return Mesh(np.vstack(Vs), np.array(Fs, int), np.array(ms, object))


def proc_finish(parts, ramp_of, shiny=(), openness=None):
    m = _join(parts)
    fr = [ramp_of[x] for x in m.fmat]
    fpart = ['shiny' if x in shiny else 'main' for x in m.fmat]
    vn = m.vertex_normals()
    vt = 0.35 + 0.65 * np.clip(0.5 + 0.5 * vn[:, 1], 0, 1)
    return m, fr, fpart, vt


def proc_spoon(pc):
    L, W = pc['lengthM'], pc['lengthM'] * 0.38
    rings, sides = 9, 12
    # curved oval blade: a bent ellipse sheet with thickness 2 mm (two skins), eye at +Z
    def blade(side):
        def fn(i, j):
            u = i / (rings - 1)
            a = 2 * math.pi * j / sides
            r = math.sin(math.pi * u) ** 0.7
            z = (0.5 - u) * L
            x = 0.5 * W * r * math.cos(a)
            y = 0.5 * W * r * math.sin(a) * 0.12 + 0.05 * W * (math.sin(math.pi * u) ** 1.0) * side * 0 + 0.18 * W * math.sin(a) * 0
            y = y - 0.12 * W * math.sin(math.pi * u) * 0 + 0.0
            return (x, y - 0.14 * W * (u - 0.5) ** 2, z)
        return fn
    V, Fc = _grid(rings, sides, blade(1))
    V, Fc = _cap(V, Fc, 0, sides, V[:sides].mean(0), True)
    V, Fc = _cap(V, Fc, (rings - 1) * sides, sides, V[(rings - 1) * sides:(rings - 1) * sides + sides].mean(0), False)
    parts = [(V, Fc, 'blade')]
    # treble-less single hook: small tube curve at the rear
    hv, hf = _grid(5, 6, lambda i, j: (0.0015 * math.cos(2 * math.pi * j / 6),
                                       -0.008 - 0.012 * (i / 4) ** 1.5 + 0.0015 * math.sin(2 * math.pi * j / 6),
                                       -0.5 * L - 0.004 * i))
    parts.append((hv, hf, 'hook'))
    ev, ef = _grid(2, 6, lambda i, j: (0.003 * math.cos(2 * math.pi * j / 6), 0.003 * math.sin(2 * math.pi * j / 6) + 0.0, 0.5 * L + 0.002 * i))
    parts.append((ev, ef, 'hook'))
    m, fr, fpart, vt = proc_finish(parts, pc['ramps'], shiny=('blade',))
    # shift so the origin is the eye (+Z end)
    m = m.transformed(None, 1.0, np.array([0, 0, -0.5 * L]))
    mk = {'eyeletA': [0.0, 0.0, 0.0], 'hookPoint': [0.0, -0.02, -L - 0.004]}
    return m, fr, fpart, vt, mk


def proc_popper(pc):
    L = pc['lengthM']
    rings, sides = 8, 10
    def fn(i, j):
        u = i / (rings - 1)
        a = 2 * math.pi * j / sides
        r = 0.011 * (0.35 + 0.65 * math.sin(math.pi * min(1, u * 1.1 + 0.05)) ** 0.8) if u > 0.02 else 0.011 * 0.0
        r = 0.012 * (1 - (2 * u - 1) ** 4) ** 0.5 if 0 < u < 1 else 0.001
        r = max(r, 0.0015)
        z = -u * L
        return (r * math.cos(a), r * math.sin(a) * 0.9, z)
    V, Fc = _grid(rings, sides, fn)
    V, Fc = _cap(V, Fc, 0, sides, V[:sides].mean(0) + np.array([0, 0, 0.0015]), True)
    V, Fc = _cap(V, Fc, (rings - 1) * sides, sides, V[(rings - 1) * sides:(rings - 1) * sides + sides].mean(0), False)
    # cup face: a flat dish ring slightly forward
    parts = [(V, Fc, 'body')]
    hv, hf = _grid(4, 6, lambda i, j: (0.0012 * math.cos(2 * math.pi * j / 6), -0.011 - 0.01 * (i / 3) ** 1.5 + 0.0012 * math.sin(2 * math.pi * j / 6), -0.6 * L))
    parts.append((hv, hf, 'hook'))
    m, fr, fpart, vt = proc_finish(parts, pc['ramps'])
    mk = {'eyeletA': [0.0, 0.0, 0.0], 'hookPoint': [0.0, -0.021, -0.6 * L]}
    return m, fr, fpart, vt, mk


def proc_bobber(pc):
    R = pc['radiusM']
    rings, sides = 8, 12
    def fn(i, j):
        phi = math.pi * i / (rings - 1)
        a = 2 * math.pi * j / sides
        return (R * math.sin(phi) * math.cos(a), R * math.cos(phi), R * math.sin(phi) * math.sin(a))
    V, Fc = _grid(rings, sides, fn)
    # poles are rings of radius 0: fine (degenerate triangles dropped by weld)
    Vt = V
    # colour: upper half red, lower half white (per-face by centroid y)
    ms = []
    for q in range(0, len(Fc), 2):                      # two triangles per quad: colour the quad as one (clean boundary)
        quad = {v for tri in Fc[q:q + 2] for v in tri}
        ms += ['red' if np.mean([Vt[v, 1] for v in quad]) > 0.02 * R else 'white'] * len(Fc[q:q + 2])
    m = Mesh(Vt, np.array(Fc, int), np.array(ms, object)).weld()
    fr = [pc['ramps'][x] for x in m.fmat]
    vn = m.vertex_normals()
    vt = 0.35 + 0.65 * np.clip(0.5 + 0.5 * vn[:, 1], 0, 1)
    mk = {'eyeletA': [0.0, round(R, 3), 0.0], 'hookPoint': [0.0, round(-R, 3), 0.0]}
    return m, fr, ['main'] * len(m.F), vt, mk


def proc_worm(pc):
    L = pc['lengthM']
    rings, sides = 10, 6
    def fn(i, j):
        u = i / (rings - 1)
        a = 2 * math.pi * j / sides
        r = 0.0035 * (1 - 0.5 * u)
        cx = 0.012 * math.sin(2.5 * math.pi * u)
        cy = 0.006 * math.sin(3.5 * math.pi * u)
        return (cx + r * math.cos(a), cy + r * math.sin(a), -u * L)
    V, Fc = _grid(rings, sides, fn)
    V, Fc = _cap(V, Fc, 0, sides, V[:sides].mean(0), True)
    V, Fc = _cap(V, Fc, (rings - 1) * sides, sides, V[(rings - 1) * sides:(rings - 1) * sides + sides].mean(0), False)
    m, fr, fpart, vt = proc_finish([(V, Fc, 'worm')], pc['ramps'])
    mk = {'eyeletA': [0.0, 0.0, 0.0], 'hookPoint': [0.0, 0.0, -L]}
    return m, fr, fpart, vt, mk


# ---------------------------------------------------------------- fish

def eye_disc(centre, radius, sign, sides=8):
    """Small double-faced disc on a flank (sign +1 = +X side)."""
    V = [centre + np.array([0, 0, 0.0])]
    for j in range(sides):
        a = 2 * math.pi * j / sides
        V.append(centre + np.array([sign * 0.0015, radius * math.sin(a), radius * math.cos(a)]))
    V = np.array(V)
    Fc = []
    for j in range(sides):
        a, b = 1 + j, 1 + (j + 1) % sides
        Fc += [(0, a, b), (0, b, a)] if sign > 0 else [(0, b, a), (0, a, b)]
    return V, Fc


def build_fish(cfg, ramps, src, out_dir, sheet_dir, report):
    fc = cfg['fish']
    objs_t = load_obj(os.path.join(src, fc['bases']['tailor']['file']))
    carp_obj = load_obj(os.path.join(src, fc['bases']['carp']['file']))
    carp = list(carp_obj.values())[0]
    lods = {}
    for key, nm in fc['bases']['tailor']['objects'].items():
        match = [k for k in objs_t if k.startswith(nm)]
        if len(match) != 1:
            raise StopAndReport('tailor object %s not found (%s)' % (nm, list(objs_t)))
        lods[key] = objs_t[match[0]]
    entries, markers_all, notes = {}, {}, []
    sheet_parts = []
    for vname in sorted(fc['variants']):
        v = fc['variants'][vname]
        base_levels = {'near': carp} if v['base'] == 'carp' else {k: lods[k] for k in ('near', 'mid', 'far')}
        for level, bm in base_levels.items():
            m = bm.weld()
            # nose to +Z: longest axis -> Z, up -> Y
            m = fish_orient(m, fc['bases'][v['base']])
            lo, hi = m.V.min(0), m.V.max(0)
            L0 = hi[2] - lo[2]
            sx = v['lengthM'] / L0
            m = m.transformed(None, 1.0)
            V = m.V.copy()
            c = (lo + hi) / 2
            V = (V - c) * sx
            V[:, 1] *= v.get('heightMul', 1.0)
            V[:, 0] *= v.get('widthMul', 1.0)
            if v.get('forkTail'):
                V = fork_tail(V, v['forkTail'])
            m = Mesh(V, m.F, m.fmat)
            m = fish_extras(m, v, ramps)
            tag = vname if len(base_levels) == 1 else '%s_%s' % (vname, level)
            mm, frs, fpart, vt = fish_shade(m, v, ramps)
            ent, plist = finalize('fish_' + tag, mm, frs, fpart, ['body'], ramps, vt, out_dir, {},
                                  dict(species=vname, level=level, sourceTris=len(bm.F), errorPct=0.0))
            entries['fish_' + tag] = ent
            report.append(('fish_' + tag, len(bm.F), ent['tris'], 0.0, ent['sizeM']))
            if level in ('near',):
                sheet_parts.append((vname, plist, ent))
            markers_all['fish_' + tag] = {'nose': [0.0, 0.0, round(float(mm.V[:, 2].max()), 3)]}
    # sheets: one per species (near level)
    for vname, plist, ent in sheet_parts:
        contact_sheet(os.path.join(sheet_dir, 'fishing_contact_fish_%s.png' % vname), 'fish %s near  %d tris  %.2f m' % (
            vname, ent['tris'], ent['sizeM'][2]), plist, ramps, {'nose': markers_all['fish_' + (vname if ent['level'] == 'near' and vname in ('carp', 'perch', 'smallmouth') else vname + '_near')]['nose']}, [])
    return entries, markers_all, notes


def fish_orient(m, bc):
    """Longest bounding axis -> Z (nose +Z: the head is the end with the larger cross-section), y up from the base config."""
    ext = m.V.max(0) - m.V.min(0)
    ax = int(np.argmax(ext))
    perm = [i for i in range(3) if i != ax]
    # thinnest axis -> X (width), the other -> Y
    th = int(np.argmin(ext[perm]))
    xi, yi = perm[th], perm[1 - th]
    M = np.zeros((3, 3))
    M[0, xi] = 1
    M[1, yi] = 1
    M[2, ax] = 1
    if np.linalg.det(M) < 0:
        M[0] *= -1
    m = m.transformed(M)
    for r in bc.get('rotate', []):
        m = m.transformed(rot_axis(r[0], r[1]))
    z = m.V[:, 2]
    lo, hi = z.min(), z.max()
    L = hi - lo
    if bc.get('head', 'wide') == 'thick':       # fish: the head end is thicker (X) than the tail end (the tail fin is wide in Y only)
        s_lo = spread(m.V, z, lo, lo + 0.3 * L, [0])
        s_hi = spread(m.V, z, hi - 0.3 * L, hi, [0])
        want_hi = s_hi > s_lo
    else:
        s_lo = spread(m.V, z, lo, lo + 0.25 * L, [0, 1])
        s_hi = spread(m.V, z, hi - 0.25 * L, hi, [0, 1])
        want_hi = (s_hi > s_lo) if bc.get('head', 'wide') == 'wide' else (s_hi < s_lo)
    if not want_hi:
        m = m.transformed(rot_axis('y', 180))
    # up: the dorsal side has the higher fin/hump -> bigger y extent above the centre line
    y = m.V[:, 1]
    if (y.max() - np.median(y)) < (np.median(y) - y.min()):
        m = m.transformed(rot_axis('z', 180))
        m = m.transformed(rot_axis('y', 180)) if False else m
    return m


def fork_tail(V, fk):
    V = V.copy()
    zlo, zhi = V[:, 2].min(), V[:, 2].max()
    L = zhi - zlo
    ymid = (V[:, 1].max() + V[:, 1].min()) / 2
    tail = V[:, 2] < zlo + fk['zone'] * L
    w = 1.0 - (V[tail, 2] - zlo) / (fk['zone'] * L)           # 1 at the tip
    dy = 1.0 - np.minimum(1.0, np.abs(V[tail, 1] - ymid) / (fk['halfHeight'] * (V[:, 1].max() - V[:, 1].min())))
    V[tail, 2] += fk['depth'] * L * np.clip(w, 0, 1) * np.clip(dy, 0, 1)
    return V


def fish_extras(m, v, ramps):
    """Procedural additions (dorsal spines, pike snout, eye discs) as extra faces with material names."""
    parts = [(m.V, [tuple(f) for f in m.F], None)]
    V0 = m.V
    lo, hi = V0.min(0), V0.max(0)
    L = hi[2] - lo[2]
    extra_v, extra_f, extra_m = [], [], []

    def add(V, Fc, mat):
        base = sum(len(x) for x in extra_v) + len(V0)
        extra_v.append(V)
        extra_f.extend((a + base, b + base, c + base) for a, b, c in Fc)
        extra_m.extend([mat] * len(Fc))

    if v.get('spinyDorsal'):
        top = hi[1]
        z0, z1 = lo[2] + 0.38 * L, lo[2] + 0.66 * L
        n = 7
        Vs, Fc = [], []
        for i in range(n):
            z = z0 + (z1 - z0) * i / (n - 1)
            h = 0.11 * L * (1.0 - 0.35 * abs(i - 2) / 4.0)
            base_y = top - 0.02 * L
            k = len(Vs)
            Vs += [np.array([0, base_y, z - 0.012 * L]), np.array([0, base_y, z + 0.012 * L]), np.array([0, base_y + h, z - 0.008 * L])]
            Fc += [(k, k + 1, k + 2), (k, k + 2, k + 1)]
        add(np.array(Vs), Fc[:24], 'fin')
    if v.get('snout'):
        sn = v['snout']
        zn = hi[2]
        w, h, ln = sn['width'] * L, sn['height'] * L, sn['length'] * L
        V = np.array([[-w, -h * 0.5, zn - 0.04 * L], [w, -h * 0.5, zn - 0.04 * L], [w, h * 0.5, zn - 0.04 * L], [-w, h * 0.5, zn - 0.04 * L],
                      [-w * 0.5, -h * 0.3, zn + ln], [w * 0.5, -h * 0.3, zn + ln], [w * 0.5, h * 0.2, zn + ln], [-w * 0.5, h * 0.2, zn + ln]])
        V[:, 1] += (lo[1] + hi[1]) / 2 - 0.1 * (hi[1] - lo[1])
        quads = [(0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7), (4, 5, 6, 7)]
        Fc = []
        for a, b, c, d in quads:
            Fc += [(a, b, c), (a, c, d)]
        add(V, Fc[:20], 'snout')
    eye = v.get('eye')
    if eye:
        zc = lo[2] + eye['zFrac'] * L
        yc = lo[1] + eye['yFrac'] * (hi[1] - lo[1])
        sel = (np.abs(V0[:, 2] - zc) < 0.06 * L)
        xw = float(np.abs(V0[sel, 0]).max()) if sel.any() else 0.02
        for s in (-1, 1):
            Vd, Fd = eye_disc(np.array([s * (xw + 0.001), yc, zc]), eye['radiusM'], s)
            add(Vd, Fd, 'eye')
    if not extra_v:
        return m
    V = np.vstack([V0] + extra_v)
    Fa = np.vstack([m.F, np.array(extra_f, int)])
    fm = np.concatenate([m.fmat, np.array(extra_m, object)])
    return Mesh(V, Fa, fm)   # not welded again on purpose: extras keep their own vertices


def fish_shade(m, v, ramps):
    """Ramp per face (species rules) and countershade t by normal.y (dark back, light belly)."""
    fn, _ = m.face_normals()
    cen = m.V[m.F].mean(1)
    lo, hi = m.V.min(0), m.V.max(0)
    yfrac = (cen[:, 1] - lo[1]) / max(hi[1] - lo[1], 1e-9)
    fr = []
    rng = np.random.default_rng(v.get('seed', 5))
    spot_u = rng.random(len(m.F))
    for i in range(len(m.F)):
        mat = str(m.fmat[i])
        if mat in ('fin', 'snout', 'eye'):
            fr.append(v['ramps'].get(mat, v['ramps']['body']))
            continue
        r = v['ramps']['body']
        st = v.get('stripe')
        if st and st['lo'] <= yfrac[i] <= st['hi'] and abs(fn[i, 1]) < 0.75:
            r = v['ramps'][st['ramp']]
        bel = v.get('belly')
        if bel and yfrac[i] < bel['below'] and fn[i, 1] < 0.1:
            r = v['ramps'][bel['ramp']]
        sp = v.get('spots')
        if sp and fn[i, 1] > sp['minNy'] and spot_u[i] < sp['fraction']:
            r = v['ramps'][sp['ramp']]
        fr.append(r)
    mm = m
    vn = mm.vertex_normals()
    vt = np.clip(0.5 - 0.55 * vn[:, 1], 0.0, 1.0)
    return mm, fr, ['body'] * len(mm.F), vt


# ---------------------------------------------------------------- commands

def licences(cfg, path):
    lines = ['# Gone Fishing source assets: one line per file. Licence confirmation is pending.',
             '# Format: file | author or source URL | licence | processed use',
             '# The sources live in the private repository wiggleplay-assets and are NOT in this repository; only converted',
             '# .mesh files are. The owner fills in the licence column before any public release.']
    for f in cfg['sources']:
        lines.append('%s | %s | TO BE FILLED BY ANGGA | %s' % (f['file'], f.get('author', 'unknown'), f['use']))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, 'w').write('\n'.join(lines) + '\n')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('command', choices=['ship', 'rod', 'lures', 'fish', 'all'])
    ap.add_argument('--src', required=True)
    ap.add_argument('--out', default=os.path.join(ROOT, 'app/src/main/assets/fishing/meshes'))
    ap.add_argument('--sheets', default=os.path.join(ROOT, 'docs/fishing_contact'))
    ap.add_argument('--config', default=os.path.join(HERE, 'fishing_assets.json'))
    a = ap.parse_args()
    cfg = json.load(open(a.config))
    os.makedirs(a.out, exist_ok=True)
    ramps = Ramps(cfg, a.src)
    _BASE[0] = cfg.get('rampBase', 0)
    report, entries, markers, notes = [], {}, {}, []
    todo = ['ship', 'rod', 'lures', 'fish'] if a.command == 'all' else [a.command]
    prev_idx = os.path.join(a.out, 'index.json')
    prev_mk = os.path.join(a.out, 'markers.json')
    if os.path.exists(prev_idx):
        entries = json.load(open(prev_idx)).get('meshes', {})
    if os.path.exists(prev_mk):
        markers = json.load(open(prev_mk))
    try:
        for step in todo:
            fn = {'ship': build_ship, 'rod': build_rod, 'lures': build_lures, 'fish': build_fish}[step]
            e, mk, n = fn(cfg, ramps, a.src, a.out, a.sheets, report)
            entries.update(e)
            markers.update(mk)
            notes += n
    except StopAndReport as ex:
        print('STOP AND REPORT: %s' % ex)
        sys.exit(2)
    index = dict(version=1, note='Register every ramp with PaletteSwatches.setRamp(swatch, dark, light) before drawing; uv is baked.',
                 rampBase=cfg.get('rampBase', 0),
                 ramps=[dict(name=n, swatch=ramps.swatch[n], dark=ramps.table[n][0], light=ramps.table[n][1]) for n in ramps.names],
                 meshes={k: entries[k] for k in sorted(entries)})
    idx_text = json.dumps(index, indent=1)
    mk_text = json.dumps({k: markers[k] for k in sorted(markers)}, indent=1)
    with open(os.path.join(a.out, 'index.json'), 'w') as f:
        f.write(idx_text + '\n')
    with open(os.path.join(a.out, 'markers.json'), 'w') as f:
        f.write(mk_text + '\n')
    licences(cfg, os.path.join(ROOT, 'LICENSES/fishing-assets.txt'))
    combined_sheet(os.path.join(a.sheets, 'fishing_contact_all.png'), ramps)
    total = sum(os.path.getsize(os.path.join(a.out, f)) for f in os.listdir(a.out) if f.endswith('.mesh'))
    print('%-22s %10s %10s %8s  size m (x y z)' % ('name', 'src tris', 'out tris', 'err %'))
    for r in report:
        print('%-22s %10d %10d %8.3f  %s' % (r[0], r[1], r[2], r[3], ' x '.join('%.3f' % x for x in r[4])))
    for n in notes:
        print('note:', n)
    print('total .mesh bytes: %d (%.2f MB), ramps used: %d' % (total, total / 1e6, len(ramps.names)))


if __name__ == '__main__':
    main()
