"""The other modes of The Arena:  python modes.py <snobblemon_regions assets folder>  (after emblems.py)"""
import os, sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *
def tick(p, x, y, on, w=34): p.box(x, y, w, w, GREEN if on else WHITE, 3); on and p.sym('u_check', x + 3, y + 3, w - 6)
def pokemon(p, n, x, y, w, flip=False, dim=1.):
    m = Image.open(f'{R}/textures/gui/pages/wiki/sp/{n}.png').convert('RGBA').resize((round(w * S),) * 2, Image.LANCZOS); m = m.transpose(0) if flip else m
    if dim < 1: m = Image.merge('RGBA', (*m.convert('L').convert('RGB').split(), m.getchannel('A').point(lambda v: int(v * dim))))
    p.im.paste(m, (round(x * S), round(y * S)), m)
def field(p, t, x, y, w, h): p.pic(f'{AR}t_{t}', x, y, w, h)

# ---------------------------------------------------------------- 6 the modes
p = Page('6-modes'); p.top('Play', 'Tick every mode you like. The first fight found starts.'); p.chip('u_who', '4 players looking')
def panel(x, t, ty, line1, line2, mons, rows):
    w = 354; p.box(x, 88, w, 388, CREAM, drop=5); field(p, ty, x + 4, 92, w - 8, 150); p.rect(x + 4, 242, w - 8, 4, INK)
    for n, a, b, q in mons: pokemon(p, n, x + a, b, q)
    p.text(x + 20, 270, t, 38); p.tx(x + 20, 297, line1, 15, fit=w - 36); p.tx(x + 20, 316, line2, 15, fit=w - 36)
    for i, (on, a, b, e) in enumerate(rows):
        y = 334 + i * 68; p.box(x + 16, y, w - 32, 62, '#ffe08a' if on else WHITE, 3); tick(p, x + 28, y + 14, on); p.text(x + 76, y + 20, a, 25); p.tx(x + 76, y + 43, b, 15, SOFT if not on else INK, fit=196)
        if e: emb(p, e, x + w - 48, y + 31, 48)
panel(M, 'Standard', 'electric', 'Bring six of your own Pokémon.', 'Copies at level 50 do the fighting.', [('scizor', 14, 124, 112), ('raichu', 224, 128, 108), ('garchomp', 98, 96, 146)], [(True, 'Normal', 'No TP won or lost', None), (True, 'Ranked', 'Gold I, 82 TP', 'Gold')])
panel(M + 370, 'Draft', 'ghost', 'Ban and pick from the same 20 cards.', 'All lent, so any player can join.', [('metagross', 8, 132, 116), ('volcarona', 222, 120, 116), ('gengar', 104, 98, 142)], [(False, 'Normal', 'No TP won or lost', None), (True, 'Ranked', 'Silver II, 47 TP', 'Silver')])
x = M + 740; w = W - M - x
for i, (ic, t, a, c, ink) in enumerate([('x_kind_physical', 'Campaign', 'Beat 48 bots in 8 leagues', GOLD, INK), ('u_share', 'Custom lobby', 'Your friends, your rules', '#2f7f42', WHITE), ('x_accuracy', 'Practice', 'Any bot, any team', '#4a63c0', WHITE)]):
    y = 88 + i * 131; p.box(x, y, w, 120, c, drop=5); p.sym(ic, x + 18, y + 34, 52); p.text(x + 84, y + 46, t, 30, ink, shadow=None if ink == INK else INK, fit=w - 96); p.tx(x + 84, y + 74, a, 15, ink, fit=w - 90)
p.box(M, 494, W - 2 * M, 82, CREAM, drop=5); p.text(M + 24, 522, '3 modes ticked', 30); p.tx(M + 24, 550, 'Ranked fights allow 1 legendary for each team.', 16); p.key(M + 654, 504, W - 2 * M - 654 - 14, 58, 'Find a fight', 38); p.save()

# ---------------------------------------------------------------- 7 the draft
p = Page('7-draft'); p.text(M, 34, 'Your turn: pick 2', 40, WHITE, shadow=INK); p.tx(M, 63, 'Draft Ranked. What you take, Mira cannot have.', 16, WHITE); p.chip('x_time', '14 seconds')
cards = [('charizard', 'fire'), ('garchomp', 'dragon'), ('snorlax', 'normal'), ('zapdos', 'electric'), ('lucario', 'fighting'), ('dragapult', 'ghost'), ('scizor', 'steel'), ('gengar', 'ghost'), ('togekiss', 'fairy'), ('volcarona', 'bug'),
         ('tyranitar', 'rock'), ('blastoise', 'water'), ('metagross', 'steel'), ('gardevoir', 'psychic'), ('arcanine', 'fire'), ('excadrill', 'ground'), ('ferrothorn', 'grass'), ('gyarados', 'water'), ('mamoswine', 'ice'), ('mimikyu', 'fairy')]
ban = {'dragapult', 'volcarona', 'mimikyu', 'snorlax'}; me = ['zapdos', 'scizor']; foe = ['garchomp', 'gengar', 'gyarados']; now = ['lucario']
def team(x, name, who, tm, n, c, act):
    p.box(x, 88, 142, 394, CREAM, 4, INK, 5); p.rect(x + 4, 92, 134, 42, c); p.face(who, x + 10, 97, 32); p.text(x + 50, 112, name, 25, WHITE, shadow=INK)
    for i in range(6):
        bx, by = x + 11 + i % 2 * 63, 146 + i // 2 * 110; b = tm[i] if i < len(tm) else None; go = act and len(tm) <= i < len(tm) + 2
        p.box(bx, by, 58, 100, SAND if b else ('#c9efb8' if go else '#e9d5b0'), 3, INK if b or go else '#a58a72')
        if b: pokemon(p, b, bx + 3, by + 22, 52, who == 'Mira')
        else: p.text(bx + 29, by + 50, '?', 34, '#2c8443' if go else '#8a6e58', a='m')
team(M, 'You', 'You', me, 0, '#a83a44', True); team(W - M - 142, 'Mira', 'Mira', foe, 0, '#3f56b0', False)
for i, (n, ty) in enumerate(cards):
    x, y = 182 + i % 5 * 142, 88 + i // 5 * 100; gone = n in ban or n in me or n in foe; pick = n in now
    if pick: p.rect(x - 5, y - 5, 145, 101, GOLD)
    p.box(x, y, 135, 91, INK, 3); field(p, ty, x + 3, y + 3, 129, 62); pokemon(p, n, x + 34, y + 1, 66, False, .45 if gone else 1.); p.rect(x + 3, y + 65, 129, 23, '#8d7f9c' if gone else CREAM)
    nm = n.capitalize(); p.text(x + 67, y + 76, nm, 20, WHITE if gone else INK, a='m')
    if n in ban: p.rect(x + 3, y + 3, 56, 21, RED); p.text(x + 31, y + 13, 'Banned', 17, WHITE, a='m')
    if n in me or n in foe: p.rect(x + 3, y + 3, 46, 21, '#a83a44' if n in me else '#3f56b0'); p.text(x + 26, y + 13, 'Yours' if n in me else 'Mira', 17, WHITE, a='m')
    if pick: p.sym('u_check', x + 102, y + 4, 28)
p.box(M, 502, W - 2 * M, 74, CREAM, drop=5); p.tx(M + 20, 522, 'Picks in turn', 14, SOFT); xx = M + 20
for i, (who, k) in enumerate([('Mira', 1), ('You', 2), ('Mira', 2), ('You', 2), ('Mira', 2), ('You', 2), ('Mira', 1)]):
    w = 24 * k + 6; c = '#a83a44' if who == 'You' else '#3f56b0'
    if i == 3: p.rect(xx - 4, 532, w + 8, 34, GOLD)
    p.box(xx, 536, w, 26, c, 3); p.text(xx + w / 2, 548, str(k), 20, WHITE, a='m'); xx += w + 10
p.tx(456, 526, 'Zapdos is your 1 legendary.', 16); p.tx(456, 550, 'Pick 1 more card.', 16); p.key(774, 511, W - M - 774 - 12, 52, 'Lock in', 34, '#b9a88c'); p.save()

# ---------------------------------------------------------------- 8 the campaign
p = Page('8-campaign'); p.top('Campaign', '8 leagues of bots, 6 fights each. Lose and try again as often as you like.'); p.chip('u_teach', '67 of 144 stars')
p.box(M, 88, 230, 488, CREAM, drop=5)
for i, n in enumerate(NAMES):
    y = 92 + i * 60; on = i == 4; p.rect(M + 4, y, 222, 60, GOLD if on else CREAM if i % 2 else '#f8e8c6'); emb(p, n, M + 38, y + 30, 48, i > 4); p.text(M + 72, y + 21, n, 25, INK if i <= 4 else SOFT, fit=140)
    p.tx(M + 72, y + 43, ('6 of 6 won', '6 of 6 won', '6 of 6 won', '6 of 6 won', '3 of 6 won')[i] if i < 5 else 'After ' + NAMES[i - 1], 14, INK if on else SOFT, fit=150)
x = 270; w = 420; p.box(x, 88, w, 488, CREAM, drop=5); p.text(x + 20, 116, 'Diamond League', 32); p.tx(x + w - 18, 117, '6 of 18 stars', 15, SOFT, a='r')
gone_star = Image.open(f'{R}/{SG}u_teach.png').convert('RGBA'); gone_star = Image.merge('RGBA', (*Image.new('RGB', gone_star.size, '#a58a72').split(), gone_star.getchannel('A').point(lambda v: v * 6 // 10)))
bots = [('Tavi', 'Nell', 3), ('Orla', 'Sorrel', 2), ('Dex', 'Quill', 1), ('Juno', 'Birch', 0), ('Wren', 'Vesper', 0), ('Otto', 'Otto', 0)]
for i, (f, n, st) in enumerate(bots):
    y = 142 + i * 71; cur, lock = i == 3, i > 3; lead = i == 5
    p.box(x + 14, y, w - 28, 64, GOLD if cur else '#e4d3b6' if lock else WHITE, 3)
    if i < 5: p.face(f, x + 26, y + 11, 42)
    else: p.rect(x + 26, y + 11, 42, 42, INK); p.pic(AR + 'f_otto', x + 28, y + 13, 38)
    p.text(x + 82, y + 22, n, 27); p.tx(x + 82, y + 45, 'League leader' if lead else ('Next fight' if cur else 'Swaps and plans ahead'), 15, SOFT if not cur else INK)
    if lead: p.pic(AR + 'n_frost', x + w - 74, y + 10, 44)
    elif lock: p.sym('u_lock', x + w - 68, y + 13, 38)
    else:
        for j in range(3): p.sym('u_teach', x + w - 128 + j * 34, y + 16, 32) if j < st else p.pic(gone_star, x + w - 128 + j * 34, y + 16, 32)
x = 706; w = W - M - x; p.box(x, 88, w, 488, CREAM, drop=5); p.pic(GY + 'style_glacier', x + 4, 92, w - 8, 158); p.rect(x + 4, 250, w - 8, 4, INK); p.rect(x + 4, 214, 150, 36, INK); p.text(x + 18, 232, 'Birch', 28, WHITE)
p.tx(x + 18, 274, "Birch's team, level 50", 15, SOFT)
for i, n in enumerate(['mamoswine', 'arcanine', 'ferrothorn', 'togekiss', 'excadrill', 'dragapult']): mon(p, n, x + 16 + i * 51, 288, 47, SAND, 2)
for i, t in enumerate(('Win the fight', 'Lose 3 Pokémon or fewer', 'Lose 1 Pokémon or none')): p.sym('u_teach', x + 16, 350 + i * 36, 30); p.tx(x + 56, 366 + i * 36, t, 16)
p.rect(x + 16, 462, w - 32, 3, SAND); p.pic(GY + 'ice', x + 18, 470, 36); p.tx(x + 64, 487, 'All 18 stars: Ice for My Gym', 15, fit=w - 74); p.key(x + 14, 508, w - 28, 54, 'Fight Birch', 34); p.save()

# ---------------------------------------------------------------- 9 the lobby
p = Page('9-lobby'); p.top('Custom lobby', 'Your rules. No TP won or lost.'); p.chip('u_find', '2 watching')
p.box(M, 88, 400, 488, CREAM, drop=5); p.rect(M + 4, 92, 392, 118, '#a83a44'); p.face('You', M + 24, 118, 64); p.text(M + 106, 138, 'You', 38, WHITE, shadow=INK); p.tx(M + 106, 168, 'Your lobby', 16, WHITE); p.tx(M + 362, 180, 'Ready', 16, WHITE, a='m'); p.sym('u_check', M + 344, 128, 36)
p.rect(M + 4, 210, 392, 4, INK); p.rect(M + 4, 214, 392, 110, '#3f56b0'); p.box(M + 24, 238, 64, 64, '#5b71c8', 3); p.text(M + 56, 269, '?', 42, WHITE, a='m'); p.text(M + 106, 258, 'Empty seat', 34, WHITE, shadow=INK); p.tx(M + 106, 288, 'Invite a player or add a bot', 16, WHITE, fit=286)
p.rect(M + 4, 324, 392, 4, INK); p.key(M + 20, 342, 360, 52, 'Invite a player', 30, CREAM, INK, 'u_share'); p.text(M + 22, 424, 'Practice with a bot', 26)
for i, (t, l) in enumerate((('Easy', 'Never swaps'), ('Medium', 'Plans ahead'), ('Hard', 'Knows your team'))): p.key(M + 20 + i * 122, 442, 116, 44, t, 26, CREAM, INK); p.tx(M + 78 + i * 122, 504, l, 14, SOFT, a='m', fit=120)
tick(p, M + 20, 526, True, 32); p.tx(M + 64, 542, 'Anyone may watch', 16)
x = 440; w = W - M - x; p.box(x, 88, w, 488, CREAM, drop=5); p.text(x + 22, 118, 'Rules', 32)
opts = [('Teams', ('Own team', 'Draft'), 0), ('Level', ('50', '100', 'As they are'), 0), ('Pokémon each', ('1', '3', '6'), 1), ('Legendaries', ('None', '1 each', 'Any'), 2), ('Turn time', ('45 seconds', '90 seconds', 'No limit'), 1)]
for i, (t, o, on) in enumerate(opts):
    y = 144 + i * 52; p.text(x + 22, y + 20, t, 24, fit=150); bw = 405 / len(o)
    for j, l in enumerate(o): p.box(x + 176 + j * bw, y, bw - 6, 42, GOLD if j == on else WHITE, 3); p.text(x + 176 + j * bw + (bw - 6) / 2, y + 20, l, 22, a='m', fit=bw - 14)
p.text(x + 22, 428, 'Gym', 24)
for i, (g, t) in enumerate((('blossom', 'Blossom'), ('glacier', 'Glacier'), ('volcano', 'Volcano'), ('classic', 'Classic'))):
    gx = x + 176 + i * 101
    if i == 2: p.rect(gx - 4, 402, 103, 90, GOLD)
    p.rect(gx, 406, 95, 82, INK); p.pic(f'{GY}style_{g}', gx + 3, 409, 89, 54); p.rect(gx + 3, 463, 89, 22, CREAM); p.text(gx + 47, 473, t, 18, a='m')
p.box(x + 176, 508, 399, 54, '#c9bba0', drop=4); p.text(x + 375, 534, 'Waiting for a second player', 27, INK, a='m'); p.save()
