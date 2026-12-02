#!/usr/bin/env python3
"""Re-lays the piers of piers.json perpendicular to the local shore, rooted on land and reaching into the water.

The pier boxes of the source data do not line up with the shore field of the game (several float in the lake, some run along the
shore, one is inland), so each pier keeps only its approximate place: from the middle of the old polyline the point of the shore
(shore field = 0) is found, the shore normal is taken from a smoothed gradient of the shore field, and the deck runs from 2 m on
land to a tip in water at least 1.5 m deep (14 to 26 m long). The two PIER spots of spots_candidates.json move to the new tips.
Usage: tools/fix_piers.py app/src/main/assets/fishing/world
"""
import array, json, math, struct, sys

d = sys.argv[1]


def grid(name):
    b = open(d + '/' + name, 'rb').read()
    w, h = struct.unpack('<HH', b[4:8])
    cell, ox, oz = struct.unpack('<fff', b[8:20])
    return b, w, h, cell, ox, oz


b, w, h, cell, ox, oz = grid('shore.bin')
sq = array.array('h'); sq.frombytes(b[20:20 + w * h * 2])
bd, dw, dh, dcell, dox, doz = grid('depth.bin')
dq = bd[20:]


def bil(get, W, H, c, X, Z, x, z):
    u = (x - X) / c - 0.5; v = (z - Z) / c - 0.5
    i0 = int(math.floor(u)); j0 = int(math.floor(v)); fu = u - i0; fv = v - j0
    cl = lambda i, m: max(0, min(m, i))
    i1 = cl(i0 + 1, W - 1); j1 = cl(j0 + 1, H - 1); i0 = cl(i0, W - 1); j0 = cl(j0, H - 1)
    a, bb, cc, dd = get(j0 * W + i0), get(j0 * W + i1), get(j1 * W + i0), get(j1 * W + i1)
    return (a + (bb - a) * fu) * (1 - fv) + (cc + (dd - cc) * fu) * fv


sd = lambda x, z: bil(lambda k: sq[k], w, h, cell, ox, oz, x, z) * 0.1
depth = lambda x, z: bil(lambda k: dq[k], dw, dh, dcell, dox, doz, x, z) * 0.5


def grad(x, z, e):
    gx = sd(x + e, z) - sd(x - e, z); gz = sd(x, z + e) - sd(x, z - e)
    l = math.hypot(gx, gz) or 1.0
    return gx / l, gz / l


piers = json.load(open(d + '/piers.json'))
out, taken, old_end = [], [], {}
for p in piers:
    (ax, az), (bx, bz) = p['polyline']
    mx, mz = (ax + bx) / 2, (az + bz) / 2
    if sd(ax, az) > 3 and sd(bx, bz) > 3:
        continue                                   # an inland box, not a pier
    sx, sz = mx, mz
    for _ in range(12):                            # walk to the shoreline
        g = grad(sx, sz, 2.0)
        s = sd(sx, sz)
        sx -= g[0] * s; sz -= g[1] * s
    gx, gz = grad(sx, sz, 10.0)
    nx, nz = -gx, -gz                              # towards the water
    if any(math.hypot(sx - tx, sz - tz) < 10 for tx, tz in taken):
        continue
    taken.append((sx, sz))
    rx, rz = sx - nx * 2.0, sz - nz * 2.0
    L = 14.0
    for t in range(14, 27):
        if depth(sx + nx * t, sz + nz * t) >= 1.5:
            L = float(t); break
    else:
        L = 22.0
    tx, tz = sx + nx * L, sz + nz * L
    out.append({'deckY': p['deckY'], 'end': [round(tx, 1), round(tz, 1)], 'endShore': round(sd(tx, tz), 1), 'id': len(out),
                'length': round(L + 2.0, 1), 'polyline': [[round(rx, 1), round(rz, 1)], [round(tx, 1), round(tz, 1)]], 'width': p['width']})
    old_end[p['id']] = len(out) - 1
    print('pier %d -> %d root shore %.1f tip shore %.1f depth %.1f len %.0f' % (p['id'], len(out) - 1, sd(rx, rz), sd(tx, tz), depth(tx, tz), L + 2))
json.dump(out, open(d + '/piers.json', 'w'), indent=1, sort_keys=True)
sp = json.load(open(d + '/spots_candidates.json'))
for s in sp['spots']:
    if s.get('type') != 'PIER':
        continue
    best = min(out, key=lambda q: math.hypot(q['end'][0] - s['x'], q['end'][1] - s['z']))
    s['x'], s['z'] = best['end']
    s['depth'] = round(depth(*best['end']), 1)
    print('spot', s['id'], '->', best['id'])
json.dump(sp, open(d + '/spots_candidates.json', 'w'), indent=1, sort_keys=True)
