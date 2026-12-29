"""The eight rank emblems of The Arena, 96x96, own designs: every part is a height map, lit from the top left and coloured from a short ramp.  python emblems.py -> emblems/*.png, sheet.png"""
import math, os
import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import distance_transform_edt as edt, gaussian_filter as blur, binary_dilation as grow
N, K, R = 96, 5, 1.32; HERE = os.path.dirname(os.path.abspath(__file__)); INK = (38, 24, 50)
hexa = lambda s: [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in s.split()]
RAMP = {k: np.array(hexa(v)) for k, v in dict(
    bronze='3f1d1a 6b3222 934c2c b96b3c d98d55 f0b583 ffe2c0', silver='2d3448 4c5670 707d99 98a6bd bfcbdb e2eaf2 ffffff', gold='4f2410 84430f b86f14 e09a22 f8c63d ffe680 fffbdc',
    steel='1b2136 2c3656 435180 6078ad 86a3d0 b9d2ee f0faff', iron='1a1220 2d2034 47334a 685062 927a86 c0abb0 efe4e2', emerald='04331f 07583a 0c8250 1fae67 4fd684 9af5b0 eaffe8', leaf='0b3324 145239 217a4a 3ba45c 6dcb74 aeea98 ecffd6',
    ice='123a6b 1f62a3 3492d0 5cbdec 95e0fb ccf5ff ffffff', violet='26104f 45208a 6c35c2 9558e6 bd88f8 e0c0ff fff2ff', ruby='43051d 750c2a ab1734 dd3340 fa6a5c ffab94 ffeede', flame='6b1410 a82a12 dd5016 f98524 ffb63c ffdf78 fffbd6',
    sky='0b2c66 1450a4 1f7fdc 41aef8 84d6ff c4f0ff ffffff', plate='241a3a 35274f 4a3869 604b83 7a64a0 9a86bd c4b4dd').items()}
yy, xx = np.mgrid[0:N * K, 0:N * K]; X, Y = (xx + .5) / (N * K) * 2 * R - R, R - (yy + .5) / (N * K) * 2 * R
L = np.array([-.52, .62, .59])
def poly(pts):
    m = Image.new('1', (N * K, N * K)); ImageDraw.Draw(m).polygon([((x + R) / 2 / R * N * K, (R - y) / 2 / R * N * K) for x, y in pts], fill=1); return np.array(m)
def disc(r, x=0, y=0): return (X - x) ** 2 + (Y - y) ** 2 < r * r
def ring(a, b, x=0, y=0): return disc(b, x, y) & ~disc(a, x, y)
def ngon(n, r, turn=0., sy=1.): return [(r * math.sin(turn + i * 2 * math.pi / n), sy * r * math.cos(turn + i * 2 * math.pi / n)) for i in range(n)]
def star(n, r, q, turn=0.): return [((r if i % 2 == 0 else q) * math.sin(turn + i * math.pi / n), (r if i % 2 == 0 else q) * math.cos(turn + i * math.pi / n)) for i in range(2 * n)]
def put(pts, x, y, deg=0., s=1.): c, z = math.cos(math.radians(deg)), math.sin(math.radians(deg)); return [(x + s * (a * c - b * z), y + s * (a * z + b * c)) for a, b in pts]
flip = lambda pts: [(-x, y) for x, y in pts]
def leaf(l, w): return [(w * math.sin(math.pi * t) * (1 - .25 * t), l * t) for t in np.linspace(0, 1, 14)] + [(-w * math.sin(math.pi * t) * (1 - .25 * t), l * t) for t in np.linspace(1, 0, 14)]
def feather(l, w): return [(-w, 0), (-w * .95, l * .62), (-w * .3, l * .92), (w * .75, l), (w, l * .66), (w * .75, 0)]
def blade(l, w): return [(-w * .55, 0), (-w, l * .45), (0, l), (w, l * .45), (w * .55, 0)]
def flame(l, w): return [(-w, 0), (-w * 1.1, l * .25), (-w * .55, l * .5), (-w * .75, l * .74), (w * .1, l), (w * .1, l * .78), (w * .75, l * .55), (w * 1.05, l * .26), (w * .9, 0)]

class Emblem:
    def __init__(s): s.rgb = np.zeros((N, N, 3)); s.on = np.zeros((N, N), bool)
    def add(s, shape, ramp, bev=.07, h=1., kind='round', light=0., gem=False, line=True):
        """bev: how far the edge slopes in; kind round, flat (a straight bevel and a level top) or roof (slopes all the way, so ridges show)"""
        m = shape if isinstance(shape, np.ndarray) else poly(shape); d = edt(np.pad(m, 1))[1:-1, 1:-1] / (N * K) * 2 * R
        t = d / d.max() if kind == 'roof' else np.minimum(1, d / bev); z = (np.sqrt(1 - (1 - t) ** 2) if kind == 'round' else t) * h * (d.max() if kind == 'roof' else bev)
        z = blur(z, 1.2); gy, gx = np.gradient(z, 2 * R / (N * K)); n = np.stack([-gx, gy, np.ones_like(z)], -1); n /= np.linalg.norm(n, axis=-1, keepdims=True)
        v = .30 + .62 * (n @ L) + light + .10 * (Y - X) / 2                               # a little more light at the top left of the whole emblem
        if kind != 'roof': v += .16 * np.exp(-((X * .6 - Y + .18) / .10) ** 2) * (t >= 1)  # a sheen across level metal
        if gem: v = v + .20 * np.clip(-(Y) * 1.4, -.4, .6) * (t >= .999) + .07 * np.sign(np.sin(X * 17 + Y * 9)) * (t >= .999)
        small = lambda a: a.reshape(N, K, N, K).mean((1, 3)); c = small(m.astype(float)); on = c >= .5; val = small(np.where(m, v, 0)) / np.maximum(c, .01)
        if line: s.rgb[grow(on, iterations=1) & ~on & s.on] = INK                         # the line it leaves on what lies below, and its shadow
        sh = np.roll(np.roll(on, 2, 0), 1, 1) & s.on & ~on; s.rgb[sh] = s.rgb[sh] * .62
        s.rgb[on] = RAMP[ramp][np.clip((val * 7).astype(int), 0, 6)][on]; s.on |= on
        if gem:                                                                          # one glint
            q = np.argwhere(on & (val > np.quantile(val[on], .93)));
            if len(q): y, x = q[np.argmin(q.sum(1))]; s.rgb[y:y + 2, x:x + 3] = 255; s.rgb[y:y + 3, x:x + 2] = 255
        return s
    def both(s, pts, *a, **k): return s.add(pts, *a, **k).add(flip(pts), *a, **k)
    def image(s):
        out = np.zeros((N, N, 4), np.uint8); edge = grow(s.on, iterations=2) & ~s.on; out[edge] = INK + (255,); out[s.on, :3] = np.clip(s.rgb[s.on], 0, 255); out[s.on, 3] = 255; return Image.fromarray(out)
def medal(e, metal, r=.66, plate='plate', w=.15): e.add(disc(r - .03), plate, .05, .6, 'flat', -.12); return e.add(ring(r - w, r), metal, w / 2, 1.5)
def wreath(e, ramp, n, r=.80, lo=-150, hi=-28, l=.36, w=.105):
    for i in range(n):
        a = lo + (hi - lo) * i / (n - 1); t = math.radians(a); p = (r * math.sin(t), r * math.cos(t)); e.both(put(leaf(l, w), *p, -a - 62 + 0), ramp, .06, 1.5, 'roof')
def wing(e, ramp, n, l, w, at, a0, a1, short=.62):
    for i in range(n): k = 1 - i / max(1, n - 1) * (1 - short); e.both(put(feather(l * k, w), at[0] - .02 * i, at[1] - .135 * i, a0 + (a1 - a0) * i / max(1, n - 1)), ramp, .05, 1.4)
def crown(e, ramp, y, s=1., stone=None):
    e.add([(x * s, y + b * s) for x, b in [(-.36, 0), (-.46, .36), (-.22, .2), (0, .48), (.22, .2), (.46, .36), (.36, 0)]], ramp, .06, 1.4)
    for x, b in ((-.46, .37), (0, .5), (.46, .37)): e.add(disc(.07 * s, x * s, y + b * s), ramp, .06, 1.4)
    if stone: e.add(put(ngon(4, .1, 0, 1.25), 0, y + .15 * s, 0, s), stone, 1, 1.6, 'roof', .1)

def bronze():
    e = Emblem(); medal(e, 'bronze', .74, 'bronze', .17); e.add(star(4, .50, .20), 'bronze', 1, 1.5, 'roof', .12)
    for i in range(4): a = math.pi / 4 + i * math.pi / 2; e.add(disc(.062, .655 * math.sin(a), .655 * math.cos(a)), 'bronze', .06, 1.6, 'round', .15)
    return e
def silver():
    e = Emblem(); wing(e, 'silver', 2, .62, .115, (-.52, .02), 52, 74, .8); e.add(put(blade(.36, .13), 0, -.62, 180), 'silver', 1, 1.5, 'roof'); medal(e, 'silver', .70, 'steel'); e.add(ngon(6, .37), 'silver', .15, 1.3, 'flat', .02, True); return e
def gold():
    e = Emblem(); wreath(e, 'gold', 6, .76, -166, -36, .42, .12); medal(e, 'gold', .66, 'bronze'); e.add(ngon(8, .40, math.pi / 8), 'flame', .16, 1.3, 'flat', .0, True); e.add(star(5, .23, .10), 'gold', 1, 1.6, 'roof', .15)
    e.add(put(blade(.30, .12), 0, .62), 'gold', 1, 1.5, 'roof'); return e
def emerald():
    e = Emblem(); wreath(e, 'leaf', 5, .70, -160, -62, .52, .15); e.both(put(blade(.62, .13), -.30, .50, 24), 'gold', 1, 1.5, 'roof'); e.add(put(blade(.62, .15), 0, .50), 'gold', 1, 1.5, 'roof')
    e.add(ngon(6, .74, 0, 1.06), 'gold', .08, 1.5); e.add(ngon(6, .55, 0, 1.06), 'emerald', .20, 1.35, 'flat', .0, True); return e
def diamond():
    e = Emblem()
    for a, l, w in ((112, .62, .13), (84, .84, .15), (57, .80, .15), (30, .86, .15)): e.both(put(blade(l, w), -.34 * math.sin(math.radians(a)), .34 * math.cos(math.radians(a)), a), 'ice', 1, 1.6, 'roof', -.10)
    e.add(put(blade(.92, .17), 0, .26), 'ice', 1, 1.6, 'roof', -.05); e.add(put(blade(.62, .15), 0, -.52, 180), 'ice', 1, 1.6, 'roof', -.1)
    e.add(ngon(4, .84, 0, 1.0), 'steel', .08, 1.5); e.add(ngon(4, .63, 0, 1.0), 'ice', .19, 1.35, 'flat', .04, True); return e
def master():
    e = Emblem(); wing(e, 'violet', 4, .84, .125, (-.40, .22), 40, 104, .62); e.add(put(blade(.50, .16), 0, -.60, 180), 'gold', 1, 1.5, 'roof'); medal(e, 'gold', .66, 'plate'); e.add(star(6, .47, .30), 'violet', .20, 1.4, 'flat', .02, True); crown(e, 'gold', .56, .80); return e
def grandmaster():
    e = Emblem()
    for x, y, a, l, w in ((-.50, -.30, 96, .56, .17), (-.52, -.05, 66, .74, .18), (-.42, .20, 38, .88, .19), (-.20, .40, 14, .84, .18)): e.both(put(flame(l, w), x, y, a), 'flame', .12, 1.4, 'round', -.06); e.both(put(flame(l * .6, w * .5), x, y, a), 'ruby', .08, 1.2, 'round', -.04, line=False)
    e.add(put(blade(.54, .19), 0, -.58, 180), 'iron', 1, 1.5, 'roof'); e.add(ngon(8, .75, math.pi / 8), 'iron', .08, 1.5); e.add(ngon(8, .60, math.pi / 8), 'gold', .05, 1.5); e.add(ngon(8, .49, math.pi / 8), 'ruby', .19, 1.35, 'flat', .0, True); crown(e, 'gold', .56, .86, 'ruby'); return e
def challenger():
    e = Emblem(); wing(e, 'sky', 5, .98, .115, (-.36, .32), 34, 112, .56); wing(e, 'gold', 4, .56, .10, (-.44, .16), 44, 108, .62)
    e.both(put(blade(.46, .12), -.20, -.58, 158), 'sky', 1, 1.5, 'roof'); e.add(put(blade(.62, .17), 0, -.60, 180), 'gold', 1, 1.5, 'roof'); medal(e, 'gold', .68, 'sky'); e.add(star(8, .54, .34), 'gold', .06, 1.4); e.add(ngon(8, .33, 0), 'sky', .13, 1.35, 'flat', .06, True); crown(e, 'gold', .58, 1.0, 'sky'); return e
RANKS = [bronze, silver, gold, emerald, diamond, master, grandmaster, challenger]
if __name__ == '__main__':
    os.makedirs(HERE + '/emblems', exist_ok=True); sheet = Image.new('RGB', (4 * 400, 2 * 400), (92, 58, 112)); small = Image.new('RGB', (8 * 100, 100), (255, 243, 216))
    for i, f in enumerate(RANKS): m = f().image(); m.save(f'{HERE}/emblems/{f.__name__}.png'); b = m.resize((384, 384), 0); sheet.paste(b, (i % 4 * 400 + 8, i // 4 * 400 + 8), b); small.paste(m, (i * 100, 2), m)
    out = Image.new('RGB', (1600, 900)); out.paste(sheet, (0, 0)); out.paste(small, (0, 800)); out.save(HERE + '/emblems/sheet.png')
