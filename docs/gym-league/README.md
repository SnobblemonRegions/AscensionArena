# Gym League and The Arena

Status: a small version can be played (three gyms, three hearts), closed to players until the owner opens it. Nobody has tried it in the real game client yet.

## Decided (owner, 2026-12-26)
- A separate world for The Arena, with its own hub.
- A drafted team of five lent Pokemon plus one Ace of the player's own.
- The hub menu is the stadium island (`pictures/1-look-A-stadium-island.png`).

- The small version comes first, with three kinds of leader and three hearts, so the owner can judge the leaders before the rest is built.

## Fights between players (owner, 2026-12-28; drawn by the scripts in `ranked-mocks/`)
The Arena is a game mode where players go to fight each other. Built so far: **Standard** and **Draft**, each normal and ranked, **custom lobbies**, **practice** and the **campaign**. Watch says "Opens later" on the pages.

**For players.** `/arena`, then **Play**: tick the modes you like, and press **Find a fight**. The search goes on while you walk around The Arena, and stops when you leave it. Both players see both teams, pick who goes first and have 20 seconds to get ready.
- **Standard:** six Pokemon of your own; level 50 copies fight, with full health and without Ascension modifiers. Nothing happens to your own. No bag items. Ranked allows one legendary for each team, and mythical Pokemon count as legendary.
- 45 seconds for each turn, with a warning at 20 and 10. Then a move is picked for you; the third time in a row you lose. If both run out together, nobody wins. A fight that takes an hour is a draw.
- Leaving in any way is a loss, from the moment the fight is found. The server stopping is nobody's loss.
- The fight is held in the gym one of the two built (My Gym), or in the stadium.

**Trainer Points (TP).** `arena/Ladder` holds every number, without Minecraft, and `LadderTest` checks them.

| | |
|---|---|
| Ranks | Bronze, Silver, Gold, Emerald, Diamond with steps IV to I of 100 TP each; Master, Grandmaster and Challenger without steps |
| Win, loss | 15 to 35 and 10 to 30 TP; 22 and 19 between equals. More for beating a stronger player |
| Pull | Up to 8 TP more or less, inside those ranges, when somebody plays above or below their rank |
| Placement | The first 5 ranked fights decide the first rank, Gold I at most |
| Shield | The first 3 losses in a new rank cannot drop you out of it |
| Every night | Grandmaster: 200 TP past Diamond I and in the top 10. Challenger: 500 TP and in the top 3. Diamond and up lose 25 TP a day after 7 days without a ranked fight |
| Same opponent | Only the first 3 fights a day between the same two bring TP |
| New season | Everybody one rank lower, with a new record. Only by `/arena season next confirm` (permission level 3); how long a season lasts is not decided |

**Finding a fight.** Closest rank first, wider every 15 seconds, anybody after 2 minutes (`arena/Matchmaker`). When nobody else is looking, the others get a chat line with **[Join]**, at most every 3 minutes, without the name.

**Draft.** Both choose their teams from the same 20 lent Pokemon (`LentPokemon`: 2 legendary, 3 epic, 5 rare, 5 uncommon, 5 common), so nobody needs a party. `arena/Draft` holds the rules without Minecraft, and `DraftTest` checks them.
- Each player bans 2 cards, then they pick 1, 2, 2, 2, 2, 2, 1. Whoever bans second picks first; who that is, is chance. What one takes, the other cannot have.
- 30 seconds for each turn. When they are up, the rest is picked by chance (never a legendary) and nobody loses for it. Leaving does count as a loss.
- Ranked allows one legendary for each team. Banning one is always allowed.
- Then both see the teams and choose who goes first, as in Standard.
- Draft has its own rank and leaderboard: the store keeps them as ladder `draft` next to `standard`, under the same rules, nights and seasons. The menu shows the ladder the player has come further on.
- When two players could meet in Standard and in Draft, ranked comes before normal, then the ladder where they are closer, then chance.

**Custom lobbies and practice.** Play, then **Custom lobby** or **Practice**: the same page (drawn after `ranked-mocks`), with an empty seat or with a bot in it. No Trainer Points.
- The host picks the teams (own or Draft; with 1 or 3 Pokemon each there are fewer picks), the level (50, 100 or as they are), 1, 3 or 6 Pokemon each, legendaries (none, 1 each, any), the time for a turn (45 or 90 seconds, or no limit) and one of four stadiums. `arena/Rules` holds the choices, and `RulesTest` checks them; the playlists use fixed ones.
- **Invite a player** lists who is online, without staff who made themselves invisible. The invited get a chat line with **[Join]** (`/arena join <host>`), which brings them to The Arena. It is good for 5 minutes and one time; the same player can be asked again after 30 seconds.
- The guest agrees with **I'm ready**. Any changed rule takes that back. The host can give the seat away.
- With 1 or 3 Pokemon each, both players see the whole parties and have 40 seconds to pick who goes and in what order. Whoever picks too few gets the first ones of the party.
- The lobby stays open after a fight, until the host closes it or leaves The Arena.
- The bots are the three gym leaders (`LeaderMind`: easy, medium, hard) with random lent Pokemon. When every Pokemon keeps its level, theirs have the average of the player's party.
- A fight without a time limit still ends in a draw after an hour.

**Campaign.** Eight leagues of six bots, named after the ranks, one after the other (drawn after `ranked-mocks/8-campaign.png`). The sixth of each leads the league.
- The player brings their own six Pokemon, copied at level 50, any legendaries, with no time limit. The bots have fixed teams of lent Pokemon, shown before the fight, rarer in every league.
- Bronze and Silver play like the easy gym leader, Gold to Diamond like the medium one, Master and up like the hard one. The leaders of Silver and Diamond are one step better than their league.
- Up to 3 stars a fight: win, lose 3 Pokemon or fewer, lose 1 or none. The best try counts, a loss costs nothing, and a won fight can be played again.
- All 18 stars of a league open a decoration for My Gym: Mushroom, Balloons, Treasure, Totem, Crystal, Sword, Rocket, Trophy. Until then it has a lock in the editor; a gym that has it already keeps it. The pieces a style brings by itself are never locked.
- `arena/Campaign` holds the rules, `ascensionlib/arena/campaign.json` the bots, `CampaignTest` checks both. The stars are kept in the same text as the Gym League's run (`arena_players.run`, field `campaign`). The fight is a `Duel`.
- The Gym League with its Ace Moves is behind a button on the campaign's page.

**Where things are.** `Duels` (queue and pages), `Lobby` (one lobby, invitations), `Duel` (one fight), `Ranks` (standings, the night, seasons), `Pitches` (shared with the gym fights). Tables `arena_standings`, `arena_duels`, `arena_seasons` in AscensionLib's store. The page is `ascensionlib_duel` in SnobbleGUIOverhaul (`tools/gen_ui_duel.py`); the menu is on `ascensionlib_arena`.

**Decided, not built:** watching fights, decorations for My Gym that come with a new rank. No money or items as rewards.

## The small version
**For players.** `/arena` (or the gate on the island) opens the menu. Pick one Pokemon of your own as your Ace, give it a move of its own if you like, then keep 2, 2 and 1 lent Pokemon from three packs of five cards. Beat the three
gyms in any order. A lost fight costs a heart, and so does leaving in the middle of one. No hearts left ends the run. `/arena leave` or "Back to survival" puts you back exactly where you were.

| Gym | Leader | How they play |
|---|---|---|
| Blossom, 1 star | Clover, grass | Cobblemon's own computer at skill 5. Never swaps out by choice |
| Glacier, 2 stars | Otto, ice | Our gym brain: works out who wins the race and swaps out of bad match-ups |
| Volcano, 3 stars | Hild, fire | The same brain, and it knows the challenger's whole team |

**Ace Moves** (owner, 2026-12-26). Before the first cards, a player can build a signature move for their Ace, whatever its level, in the same builder and with the same 100 points as outside.
- It only works in The Arena: it is put on the copy that fights, and the Pokemon itself learns nothing. It is free, is not one of the player's signature moves, and cannot be on a TM or in the library.
- When that Pokemon reaches level 100, `/ascend signature` opens with the Ace Move filled in, and one press on **Teach!** makes it the real one, by the usual rules (first one free, then a Master Disc).
- An Ace that knows a signature move already brings that one.
- It is settled once the cards are out, and so is a signature move of the Ace outside: its power and effects cannot change until the run ends. A TM can still give the Ace another move in the middle of a run.
- A player keeps six, each for another Pokemon. A seventh asks before the oldest goes. Names are unique together with all signature moves. `/ascend signature off <name>` takes an Ace Move down too.

**The leaders' own moves** are on their Aces and keep the same 100 points. The gym screen shows them before the fight. They are in `gyms.json`, and `ascensionlib/arena/<gym>.lua` is how they look.

| Leader | Move | What it does |
|---|---|---|
| Clover | Jungle Encore | 75 power, heals by half the damage |
| Otto | Whiteout Stampede | 110 power, 10% freeze, but it lowers Mamoswine's own defenses and Speed |
| Hild | Caldera Comet | 100 power, critical more often, 10% burn, recoil |

**Safe by design.** Only copies fight, all at level 50, so no health, item or experience of an own Pokemon changes. Lent Pokemon cannot be kept, touched or caught. No bag items, no modifiers or uniques. The Ace
keeps its own moves. There are no rewards: badges only count within a run. Another mod that pays for won battles could still pay for these; check that before opening.

**For staff.** Closed to players at first; operators can always enter. Open it with `"arena": {"open": true, "hearts": 3}` in `config/ascensionlib.json` (hearts 1 to 5, for new runs), then reload.

## My Gym
Players build a gym of their own on The Arena's page, under **My Gym**: a style (Classic, Blossom, Glacier, Volcano), one of six layouts, colors for floor, boxes, edge and seats, a badge, and one of 31 decorations on every spot (eight of them are won in the campaign).
**Save** keeps it; the name is kept at once. **Try it** shows it full size, with its owner and a crowd. When two players fight in The Arena, they fight in the gym of the one who was challenged; if that player has none,
in the challenger's; if neither has one, in the classic stadium. It changes nothing in a fight, and only players with Snobblemon Client 2.28 or newer see it.

- `arena/OwnGym` is the gym and what is allowed in it, `arena/GymEditor` one player's open editor. The gyms are in the store, table `arena_gyms`.
- `/arena unname <player>` (permission level 2) gives a gym its usual name back. Names are up to 18 letters, digits, spaces and `' ! . -`; there is no list of bad words.
- The pictures and the page are the Snobblemon Server's. A new decoration is drawn there (`tools/battle_stage/decor.py`, then `gym_art.py` as its first lines say) and named here in `OwnGym.CATALOGUE` and `GymEditor.TITLES`.
  A page holds nine cards, with the empty one.

`/arena rebuild` mends the island. The world is `ascensionlib:arena`; the island builds itself in about two seconds the first time somebody enters.

**Where things are.** `arena/` in the mod: `ArenaRun` (the rules), `ArenaFight`, `ArenaWorld`, `ArenaHub` and `ArenaPitch` (the buildings), `LeaderMind` and `BattleMath` (the brain, a port of `test-rig/Planner.java`
and `Calc.java` that gave the same answer in all 144 choices compared), `ArenaWeb` (the page). `signature/AceMoves` is where The Arena meets the signature moves; Ace Moves are in the table `arena_moves`. Data: `ascensionlib/arena/gyms.json` and `lent.json` (CobbleTowers' 136 rental sets). The page is `ascensionlib_arena` in
SnobbleGUIOverhaul (`tools/gen_ui_arena.py`, art `tools/gen_arena_art.py`).

**Not in it yet:** the badge maker, Hall of Fame, Watch, the weekly reset, house rules.

**Tested on a real server** with stand-in players: three fights at once, a full run, leaving mid-fight, a restart, own Pokemon unchanged, nothing left behind. Found on the way: Minecraft never finishes stopping while
new ground is half made, so The Arena finishes its own first (`ArenaWorld.finishGround`).

## Proposed, not decided
- A gym is set up once a week and its owner must beat it before it opens.
- A run is eight player gyms, easiest first. Badges and fame only: no money, no items.
- Badges are built from ready-made shapes, and their names from two word lists.
- The hub is a world on the same server, not a second server, so nothing has to be copied between servers.

## Computer test (2026-12-26)
Question: can the computer play a gym well enough? 2,142 real Cobblemon 1.8.2 fights on a test server, six against six at level 50, with the 136 rental sets of CobbleTowers.
Every pair of teams was played twice with the teams swapped. "±" is the 95% range. One fight got stuck and is not counted.

| Gym played by | against | gym wins | fights |
|---|---|---|---|
| Cobblemon's computer (skill 5) | random buttons | 83% ± 5 | 204 |
| Cobblemon's computer | casual player | 57% ± 6 | 204 |
| Cobblemon's computer | player who has scouted the gym | 28% ± 6 | 204 |
| new gym brain | casual player | 62% ± 6 | 204 |
| new gym brain | player who has scouted the gym | 38% ± 6 | 204 |
| new gym brain that knows the challenger's team | casual player | 75% ± 8 | 102 |

The rest of the fights compared versions: an earlier gym brain, and Cobblemon's computer with its switching mended.
New gym brain against Cobblemon's computer: 53% ± 7, no clear difference.

What the opponents are: programs, not people. *Casual* picks the strongest-looking move and never switches by choice. *Scouted* knows the gym's team exactly, counts who wins the race and switches out of bad match-ups.

Findings:
- **Cobblemon's computer never switches by choice** (5 times in 17,886 choices). `StrongBattleAI.shouldSwitchOut` refuses on a Pokemon's first turn, and that flag is almost never cleared. Mending only that did not help: 56% ± 6 against the casual player.
- **Knowing the other team matters most.** Gym teams stay the same all week, so scouting will spread.
- **Eight gyms with two losses is harsh.** From these win rates, a scouting player finishes about 1 run in 4 against Cobblemon's computer, and a casual player fewer than 1 in 100.
- A choice took less than a thousandth of a second.
- Computer against computer needs both sides marked as choosing first (`Seat` in `Bench.java`), or Cobblemon drops the second side's turn.

Not tested: real players, house rules, Aces with custom moves, many fights at once on the live server.

## Test rig
`test-rig/` holds the code. It needs a Fabric 1.21.1 project with Cobblemon 1.8.2 and the rental sets in `../../sets` from the run folder. Start it with
`GYM="out.csv;seed;pairs;at once;game-casual,s4-c4"` and `runGametest`, then `python3 report.py out.csv`.
Names: `game` Cobblemon's, `fixed` with switching mended, `casual`, `c4` the new gym brain, `s4` the scouting player.

## Ace Moves in the computer test (2026-12-26)

2,520 fights: 42 drafted teams against each gym, each with a casual and a strong computer player, and each in ten versions: nobody has an own move, only the leader has, and the leader has while the Ace has one of eight different designs. The teams are the same in every version.

| Player | Nobody has own moves | Only the leader | Both, eight designs |
|---|---|---|---|
| Casual | 44% | 42% | 34% to 42% |
| Strong | 70% | 65% | 58% to 66% |

- **No design makes the gyms easier.** Against "only the leader" each came out 1 to 6 points lower, with a margin of 6 to 7 points, so most of these differences are chance. The computer player also uses an own move less cleverly than a person would, so a good player may gain more than this shows.
- The leaders' own moves cost the player about 3 points (margin 6), so chance as well.
- Clover used their move in 50% of the fights, Hild in 41%, Otto in 16%: Otto's Ace often falls or wins before it gets to it.
