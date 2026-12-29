"""The ranked PvP mocks:  python pvp.py <snobblemon_regions assets folder>  (after emblems.py)"""
import os, sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *
# ---------------------------------------------------------------- 1 the arena
p = Page('1-arena', 'hub'); p.text(W / 2, 40, 'The Arena', 52, WHITE, a='m', shadow=INK); p.tx(W / 2, 76, 'Season 1 ends in 41 days', 17, WHITE, a='m', shadow=INK)
p.key(M, 20, 204, 48, 'Back to survival', 22, CREAM, INK, 'u_back')
sign(p, M, 100, 'w_rank', 'Leaderboard', "You're number 17", RED); sign(p, W - M - 252, 100, 'u_find', 'Watch', '3 fights on now', '#2f7f42')
sign(p, M, 336, 'x_kind_physical', 'Campaign', 'Diamond, 3 of 6 won', GOLD, INK); sign(p, W - M - 252, 336, 'u_name', 'My Gym', 'Where they fight you', '#4a63c0')
y = 446; p.box(M, y, W - 2 * M, 130, CREAM, drop=5); emb(p, 'Gold', M + 74, y + 65, 96)
x = 160; p.text(x, y + 34, 'Gold I', 40); bar(p, x, y + 58, 186, 24, .82); p.tx(x, y + 102, '82 TP, 18 more to Emerald', 15, fit=196)
x = 376; p.tx(x, y + 24, 'Your team, all level 50', 15, SOFT)
for i, n in enumerate(TEAM): mon(p, n, x + i * 62, y + 42, 58)
p.tx(x, y + 114, 'Only copies fight. Yours stay safe.', 14, SOFT)
p.key(770, y + 16, W - M - 770 - 16, 72, 'Play', 44); p.tx((770 + W - M - 16) / 2, y + 112, '4 players looking now', 15, a='m'); p.save()

# ---------------------------------------------------------------- 2 the ranks
p = Page('2-ranks'); p.top('Ranks', 'Standard and Draft each have a rank of their own. 100 TP takes you up one step.'); p.chip('x_time', '41 days left')
st = 126; x0 = 92
for i, n in enumerate(NAMES):
    cx = x0 + i * st; me = n == 'Gold'; cy = 172
    if me: p.box(cx - 60, 104, 120, 176, '#6a4d86', 3, GOLD)
    emb(p, n, cx, cy, 96, i > 2); p.text(cx, 236, n, 24, WHITE, a='m', shadow=INK, fit=124); p.tx(cx, 260, ('4 steps', 'No steps', 'Top 10', 'Top 3')[max(0, i - 4)], 15, WHITE, a='m')
p.box(M, 300, W - 2 * M, 276, CREAM, drop=5); p.rect(M + 4, 304, 306, 268, GOLD); p.rect(M + 310, 304, 4, 268, INK)
c = M + 157; p.tx(c, 328, 'You are here', 16, a='m'); p.text(c, 360, 'Gold I', 46, a='m')
for i, t in enumerate(('IV', 'III', 'II', 'I')):
    x = M + 28 + i * 66; p.box(x, 392, 58, 44, CREAM if i < 3 else GREEN, 3); p.text(x + 29, 413, t, 28, INK if i < 3 else WHITE, a='m', shadow=None if i < 3 else '#1d5a30')
bar(p, M + 28, 456, 256, 28, .82); p.text(c, 512, '82 of 100 TP', 30, a='m'); p.tx(c, 542, '18 more and you are Emerald IV', 15, a='m', fit=290)
x = M + 336
for i, (ic, a, b) in enumerate([('x_raise_atk', 'Win: 15 to 35 TP', 'More when you beat a stronger player.'), ('x_drop_atk', 'Lose: 10 to 30 TP', 'Less when a stronger player beats you.'), ('x_raise_def', 'Shield after a new rank', 'Your first 3 losses there cannot drop you out of it.')]):
    y = 324 + i * 84; p.sym(ic, x, y, 48); p.text(x + 60, y + 13, a, 25, fit=272); q = b.split()
    line, out = '', []
    for wd in q:
        if p.d.textlength(line + ' ' + wd, font=font('nunito_b', 15)) / S > 262: out.append(line); line = wd
        else: line = (line + ' ' + wd).strip()
    for j, l in enumerate(out + [line]): p.tx(x + 60, y + 36 + j * 18, l, 15, SOFT)
x = 706; p.rect(x - 12, 304, 4, 268, INK); p.rect(x - 8, 304, W - M - 4 - x + 8, 268, SAND)
for i, (n, a, b) in enumerate([('Master', 'After Diamond I', 'TP keeps counting past 100.'), ('Grandmaster', '200 TP and in the top 10', 'Checked every night.'), ('Challenger', '500 TP and in the top 3', 'Checked every night.')]):
    y = 344 + i * 66; emb(p, n, x + 28, y, 48); p.text(x + 66, y - 9, a, 23, fit=262); p.tx(x + 66, y + 13, b, 15, SOFT)
p.rect(x + 6, 514, 304, 3, INK); p.tx(x + 6, 533, 'Diamond and up: 7 days without a ranked', 15, fit=310); p.tx(x + 6, 553, 'fight, then 25 TP less each day.', 15); p.save()

# ---------------------------------------------------------------- 3 the match
p = Page('3-fight-found'); p.text(W / 2, 40, 'Fight found!', 48, WHITE, a='m', shadow=INK); p.tx(W / 2, 74, "Standard Ranked at Mira's gym. All Pokémon are level 50.", 17, WHITE, a='m')
def side(x, w, who, name, rk, step, tp, team, c, right):
    p.box(x, 100, w, 344, CREAM, drop=5); p.rect(x + 4, 104, w - 8, 136, c); p.rect(x + 4, 240, w - 8, 4, INK)
    ex, tx0, a = (x + w - 76, x + w - 142, 'r') if right else (x + 76, x + 142, 'l'); emb(p, rk, ex, 172, 96)
    p.text(tx0, 146, name, 42, WHITE, a=a, shadow=INK); p.text(tx0, 180, f'{rk} {step}', 28, WHITE, a=a, shadow=INK); p.tx(tx0, 208, tp, 16, WHITE, a=a); fx = x + 22 if right else x + w - 72; p.face(who, fx, 122, 50)
    for i, n in enumerate(team): bx, by = x + 20 + i % 3 * 140, 254 + i // 3 * 91; p.box(bx, by, 132, 84, GOLD if not right and i == 0 else SAND, 3); mon(p, n, bx + 25, by + 1, 82, None, 0, right)
side(M, 452, 'You', 'You', 'Gold', 'I', '82 TP, 21 won, 15 lost', TEAM, '#a83a44', False); side(W - M - 452, 452, 'Mira', 'Mira', 'Emerald', 'IV', '14 TP, 34 won, 25 lost', FOE, '#3f56b0', True)
p.box(W / 2 - 42, 214, 84, 70, INK, 4, GOLD); p.text(W / 2, 247, 'VS', 48, GOLD, a='m')
p.box(M + 20, 254, 40, 24, WHITE, 3); p.text(M + 40, 265, '1st', 17, a='m')
p.box(M, 468, W - 2 * M, 108, CREAM, drop=5)
p.sym('x_raise_atk', 44, 486, 40); p.text(94, 506, 'Win', 26); p.text(160, 505, '+24 TP', 32, '#23713a'); p.sym('x_drop_atk', 44, 530, 40); p.text(94, 550, 'Lose', 26); p.text(160, 549, '-17 TP', 32, '#a82b2b')
p.tx(286, 494, 'Press a Pokémon to send it out first.', 16); p.tx(286, 520, 'You have 45 seconds for each turn.', 16); p.tx(286, 546, 'Leaving counts as a loss.', 16)
p.tx(664, 508, 'Starts in', 16, SOFT, a='m'); p.text(664, 538, '17', 46, a='m'); p.key(736, 488, 290, 66, "I'm ready", 38); p.save()

# ---------------------------------------------------------------- 4 the result
p = Page('4-promoted'); rays = Image.open(f'{R}/{AR}rays_won.png').convert('RGBA'); p.pic(rays, W / 2 - 330, 188 - 330, 660)
p.text(W / 2, 44, 'You are Emerald!', 56, WHITE, a='m', shadow=INK); emb(p, 'Emerald', W / 2, 184, 192); emb(p, 'Gold', 262, 200, 96, True); p.sym('u_next', 334, 176, 48)
p.tx(262, 262, 'Gold I', 16, WHITE, a='m'); p.text(W / 2, 306, 'Emerald IV', 40, WHITE, a='m', shadow=INK)
x, w = 164, 739; p.box(x, 336, w, 148, CREAM, drop=5); p.text(x + 28, 370, '+24 TP', 44, '#23713a'); p.tx(x + 176, 360, '22 for the win', 16); p.tx(x + 176, 382, '2 more because Mira ranks higher', 16)
p.text(x + w - 28, 370, '6 of 100 TP', 32, a='r'); bar(p, x + 28, 402, w - 56, 26, .06); p.sym('x_raise_def', x + 28, 438, 34); p.tx(x + 72, 456, 'Your next 3 losses cannot drop you back to Gold.', 16)
p.pic(GY + 'flag.moss', x + w - 188, 432, 40); p.tx(x + w - 143, 456, 'New for My Gym', 15)
p.key(x, 508, 236, 60, 'Back', 32, CREAM, INK); p.key(x + 252, 508, w - 252, 60, 'Find another fight', 36); p.save()

# ---------------------------------------------------------------- 5 the board
p = Page('5-leaderboard'); p.top('Leaderboard', 'Standard Ranked, season 1. The top ranks are given out every night.'); p.chip('x_time', '41 days left')
bw = 712; p.box(M, 88, bw, 488, CREAM, drop=5)
for t, x in (('Player', 86), ('TP', 372), ('Won', 436), ('Lost', 492), ('Uses most', 556)): p.tx(x, 107, t, 14, SOFT)
rows = [('Challenger', None), ('Juno', 742, 96, 41, ('togekiss', 'metagross', 'garchomp')), ('Kesto', 655, 88, 43, ('lucario', 'dragapult', 'milotic')), ('Hollis', 548, 71, 34, ('snorlax', 'gengar', 'scizor')),
        ('Grandmaster', None), ('Bram', 431, 80, 52, ('volcarona', 'tyranitar', 'raichu')), ('Tavi', 318, 59, 37, ('ampharos', 'blastoise', 'gardevoir')), ('Orla', 226, 47, 29, ('gardevoir', 'scizor', 'milotic')),
        ('Master', None), ('Pip', 140, 52, 38, ('gengar', 'raichu', 'dragapult')), ('Wren', 61, 40, 31, ('blastoise', 'charizard', 'lucario'))]
y, k = 120, 0
for r_ in rows:
    if r_[1] is None:
        p.rect(M + 4, y, bw - 8, 32, INK); pass
        m = Image.open(f'{HERE}/emblems/{r_[0].lower()}.png'); p.pic(m, M + 14, y - 8, 48); p.text(M + 72, y + 15, r_[0], 25, COL[r_[0]]); p.tx(M + bw - 20, y + 16, {'Challenger': 'Top 3, from 500 TP', 'Grandmaster': 'Places 4 to 10, from 200 TP', 'Master': 'Everyone else past Diamond I'}[r_[0]], 15, WHITE, a='r'); y += 32; continue
    k += 1; n, tp, wn, ls, use = r_; p.rect(M + 4, y, bw - 8, 44, CREAM if k % 2 else '#f8e8c6')
    if k == 1: p.pic(crown, 38, y + 11, 32)
    else: p.text(54, y + 21, str(k), 28, a='m')
    p.face(n, 86, y + 5, 34); p.text(134, y + 21, n, 27); p.text(372, y + 21, str(tp), 28); p.tx(436, y + 22, str(wn), 17); p.tx(492, y + 22, str(ls), 17)
    for j, q in enumerate(use): mon(p, q, 556 + j * 46, y + 2, 40, SAND, 2)
    y += 44
p.rect(M + 4, y, bw - 8, 572 - y, INK)
x = 752; w = W - M - x; p.box(x, 88, w, 488, GOLD, drop=5); p.tx(x + w / 2, 114, 'You are number', 17, a='m'); p.text(x + w / 2, 154, '14', 68, a='m'); emb(p, 'Emerald', x + w / 2, 246, 144)
p.text(x + w / 2, 334, 'Emerald IV', 34, a='m'); p.tx(x + w / 2, 360, '6 TP, 22 won, 15 lost', 16, a='m'); p.rect(x + 4, 380, w - 8, 4, INK); p.rect(x + 4, 384, w - 8, 188, CREAM)
p.tx(x + 20, 404, 'Just above you', 15, SOFT)
for i, (n, rk, t) in enumerate((('Dex', 'Emerald', 'Emerald IV, 31 TP'), ('Mira', 'Emerald', 'Emerald IV, 38 TP'))): pass
p.face('Dex', x + 20, 418, 40); p.text(x + 72, 428, 'Dex', 25); p.tx(x + 72, 448, 'Emerald IV, 31 TP', 15); p.tx(x + 20, 482, '26 TP more puts you ahead.', 15, fit=w - 36)
p.key(x + 16, 504, w - 32, 54, 'Find a fight', 32); p.save()
