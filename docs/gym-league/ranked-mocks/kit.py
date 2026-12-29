"""Draws the ranked mocks from The Arena's own art:  python mock.py <snobblemon_regions assets folder>. Pages are 1067x600 units, drawn at twice that. Prints any text that does not fit."""
import os, sys
from PIL import Image, ImageDraw, ImageFont
R = sys.argv[1]; HERE = os.path.dirname(os.path.abspath(__file__)); S = 2; W, H, M = 1067, 600, 24
AR, SG, GY = 'textures/gui/pages/ascensionlib/arena/', 'textures/gui/pages/ascensionlib/sig/', 'textures/battle/gym/card/'
INK, CREAM, SAND, GOLD, WHITE, SOFT, GREEN, RED, SHADE = '#3a2847', '#fff3d8', '#f0d9ac', '#ffc640', '#ffffff', '#7a5b78', '#389e4a', '#c8403d', '#2a1a36'
FONTS = {}
def font(n, s): return FONTS.setdefault((n, s), ImageFont.truetype(f'{R}/font/{n}.ttf', round(s * S)))
def rgb(c): return tuple(int(c[i:i + 2], 16) for i in (1, 3, 5))

class Page:
    def __init__(s, name, back="back"): s.name = name; s.im = Image.open(f"{R}/{AR}{back}.png").convert('RGB').resize((W * S, H * S), 0); s.d = ImageDraw.Draw(s.im)
    def rect(s, x, y, w, h, c): s.d.rectangle([round(x * S), round(y * S), round((x + w) * S) - 1, round((y + h) * S) - 1], fill=c)
    def box(s, x, y, w, h, bg, bw=4, line=INK, drop=0):
        if drop: s.rect(x, y + drop, w, h, SHADE)
        s.rect(x, y, w, h, line); s.rect(x + bw, y + bw, w - 2 * bw, h - 2 * bw, bg)
    def text(s, x, y, t, size, c=INK, f='jersey', a='l', shadow=None, fit=None):          # y is the middle of the line
        ft = font(f, size); w = s.d.textlength(t, font=ft) / S
        if fit and w > fit: print(f'{s.name}: "{t}" is {w:.0f} wide, room {fit}')
        x0 = {'l': x, 'm': x - w / 2, 'r': x - w}[a]
        if shadow: s.d.text((x0 * S, (y + 2) * S), t, font=ft, fill=shadow, anchor='lm')
        s.d.text((x0 * S, y * S), t, font=ft, fill=c, anchor='lm'); return w
    def tx(s, x, y, t, size=15, c=INK, **k): return s.text(x, y, t, size, c, 'nunito_b', **k)
    def pic(s, p, x, y, w, h=None, dim=None):
        m = p if isinstance(p, Image.Image) else Image.open(f'{R}/{p}.png').convert('RGBA'); m = m.resize((round(w * S), round((h or w * m.height / m.width) * S)), 0)
        s.im.paste(m, (round(x * S), round(y * S)), m)
    def sym(s, n, x, y, w): s.pic(SG + n, x, y, w)
    def key(s, x, y, w, h, t, size, bg=GREEN, c=WHITE, icon=None):
        light, foot = ('#8be08c', '#2c8443') if bg == GREEN else (WHITE, SAND)
        s.box(x, y, w, h, bg, drop=4); s.rect(x + 4, y + 4, w - 8, 3, light); s.rect(x + 4, y + h - 8, w - 8, 4, foot)
        tw = s.d.textlength(t, font=font('jersey', size)) / S; full = tw + (icon and size + 8 or 0); x0 = x + (w - full) / 2
        if full > w - 16: print(f'{s.name}: button "{t}" too wide')
        if icon: s.sym(icon, x0, y + h / 2 - size / 2 - 1, size); x0 += size + 8
        s.text(x0, y + h / 2 - 1, t, size, c, shadow='#1d5a30' if bg == GREEN else None)
    def top(s, title, line):
        s.key(M, 16, 48, 48, '', 10, CREAM); s.sym('u_back', M + 8, 24, 32); s.text(88, 34, title, 40, WHITE, shadow=INK); s.tx(88, 63, line, 16, WHITE)
    def chip(s, icon, t, right=W - M):
        w = s.d.textlength(t, font=font('jersey', 24)) / S + 62; s.rect(right - w, 20, w, 44, INK); s.sym(icon, right - w + 10, 26, 32) if icon else None; s.text(right - 12, 42, t, 24, WHITE, a='r')
    def face(s, who, x, y, w):
        hair, skin, eye = LOOK[who]; m = Image.new('RGBA', (8, 8), skin); p = m.putpixel
        for i in range(8):
            for j in range(2): p((i, j), rgb(hair) + (255,))
        for i in (0, 7): p((i, 2), rgb(hair) + (255,))
        for i in (1, 6): p((i, 4), (255, 255, 255, 255))
        for i in (2, 5): p((i, 4), rgb(eye) + (255,))
        for i in (3, 4): p((i, 6), tuple(v * 2 // 3 for v in rgb(skin)) + (255,))
        s.rect(x, y, w, w, INK); s.pic(m, x + 2, y + 2, w - 4)
    def tile(s, t, x, y, w, h, line=INK, bw=3, icon=.6): s.rect(x, y, w, h, line); s.pic(f'{AR}t_{t}', x + bw, y + bw, w - 2 * bw, h - 2 * bw); k = h * icon; s.sym('y_' + t, x + (w - k) / 2, y + (h - k) / 2, k)
    def save(s): s.im.save(f'{HERE}/{s.name}.png', optimize=True)

LOOK = {'You': ('#2f8f6a', '#e8b48a', '#2b6fc0'), 'Mira': ('#8a2f4a', '#f0c49c', '#5a3a8a'), 'Kesto': ('#3a3a46', '#a86f4a', '#2f5f3f'), 'Juno': ('#e0b040', '#f4cda6', '#2f7f8f'), 'Bram': ('#7a4a26', '#d9a074', '#40302a'), 'Tavi': ('#5a7fd0', '#8a5a3c', '#30203a'),
        'Orla': ('#d0603a', '#f6d2b0', '#3a8a4a'), 'Pip': ('#e58ab4', '#e8b48a', '#6a3a8a'), 'Dex': ('#20202a', '#c98a5e', '#8a2f2f'), 'Wren': ('#b9b3c4', '#f0c49c', '#30506a'), 'Hollis': ('#5a3a26', '#b87c54', '#2b6fc0')}
CREST = ['................', '.kkkkkkkkkkkkkk.', '.kLLLLLLLLLLLMk.', '.kLMMMMMMMMMMDk.'] + ['.kLMMMMMMMMMMDk.'] * 5 + ['.kLMMMMMMMMMMDk.', '..kLMMMMMMMMDk..', '...kLMMMMMMDk...', '....kLMMMMDk....', '.....kLMMDk.....', '......kkkk......', '................']
CROWN = ['k......kk......k', 'kk....kGGk....kk', 'kGk..kGGGGk..kGk', 'kGGkkGGWGGGkkGGk', 'kGWGGGGGGGGGGGOk', 'kGGGGGGRRGGGGGOk', 'kGGGGGGRRGGGGGOk', 'kGGGGGGGGGGGGOOk', 'kOOOOOOOOOOOOOOk', 'kkkkkkkkkkkkkkkk']
def art(rows, pal):
    m = Image.new('RGBA', (16, len(rows)))
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch != '.': m.putpixel((x, y), rgb(pal[ch]) + (255,))
    return m
def crest(k, off=False):                                    # one to five bars
    L, Md, D, B = ('#75618a', '#5f4a74', '#4d3a62', '#75618a') if off else (('#f0b98a', '#c9824e', '#935430', '#fff3d8'), ('#ffffff', '#b9c4d4', '#7d8a9e', '#4a5870'), ('#fff0a8', '#ffc640', '#d08a28', '#7a4a10'), ('#9ff3e6', '#36c4b4', '#1f8a86', '#ffffff'), ('#dcb8ff', '#9a5ce0', '#6a38a8', '#ffe07a'))[k]
    m = art(CREST, dict(k=INK if not off else '#443258', L=L, M=Md, D=D))
    for i in range(k + 1):
        y = 8 - k + 2 * i - (k > 3)
        for x in range(5, 11): m.putpixel((x, y), rgb(B) + (255,))
    return m
crown = art(CROWN, dict(k=INK, G='#ffc640', W='#fff6d0', O='#d08a28', R='#e0405a'))
grey_crown = art(CROWN, dict(k='#8a6e58', G='#d9c39a', W='#d9c39a', O='#c9b088', R='#c9b088'))


# ---- ranks, Pokemon, bars and signs
NAMES = ['Bronze', 'Silver', 'Gold', 'Emerald', 'Diamond', 'Master', 'Grandmaster', 'Challenger']
COL = dict(zip(NAMES, ('#d98d55', '#bfcbdb', '#f8c63d', '#4fd684', '#95e0fb', '#bd88f8', '#fa6a5c', '#84d6ff')))
def emb(p, n, cx, cy, w, off=False):                                      # w: 48, 96, 144 or 192 keeps every pixel whole
    m = Image.open(f'{HERE}/emblems/{n.lower()}.png')
    if off: a = m.getchannel('A'); m = Image.blend(m.convert('RGB'), Image.new('RGB', m.size, '#4a3560'), .55).convert('RGBA'); m.putalpha(a)
    p.pic(m, cx - w / 2, cy - w / 2, w)
def mon(p, n, x, y, w, bg=SAND, bw=3, flip=False, line=INK):
    if bg: p.box(x, y, w, w, bg, bw, line)
    m = Image.open(f'{R}/textures/gui/pages/wiki/sp/{n}.png').convert('RGBA')
    if flip: m = m.transpose(0)
    q = w - 2 * bw - 2; m = m.resize((round(q * S), round(q * S)), Image.LANCZOS); p.im.paste(m, (round((x + bw + 1) * S), round((y + bw + 1) * S)), m)
def bar(p, x, y, w, h, part, c=GREEN, lit='#8be08c'): p.box(x, y, w, h, SHADE, 3); k = (w - 6) * part; p.rect(x + 3, y + 3, k, h - 6, c); p.rect(x + 3, y + 3, k, 3, lit)
def sign(p, x, y, icon, t, line, c, ink=WHITE):
    p.box(x, y, 252, 78, c, drop=5); p.sym(icon, x + 16, y + 15, 48); p.text(x + 76, y + 29, t, 30, ink, shadow=None if ink == INK else INK, fit=166); p.tx(x + 76, y + 54, line, 15, ink, fit=170)
TEAM, FOE = ['garchomp', 'scizor', 'milotic', 'raichu', 'snorlax', 'togekiss'], ['volcarona', 'metagross', 'gengar', 'blastoise', 'tyranitar', 'gardevoir']

