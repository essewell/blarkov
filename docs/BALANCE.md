# Balance

How fair the game is, measured by playing it. The numbers come from `BalanceReport`, a JVM program in the test source set. It plays seeded raids with `Autopilot`, a believable average player: it searches boxes, reacts late, misses, takes cover sometimes, heals, picks an exit and leaves when the bag is full, the ammunition is low or it is hurt.

## Run it

```
bash tools/heavy.sh gradle ./gradlew testDebugUnitTest -Pblarkov.balance=true --console=plain
```

Options: `-Pblarkov.balance.raids=300` (per kit, default 300), `-Pblarkov.balance.threads=3`, `-Pblarkov.balance.seed=1000`. Without `-Pblarkov.balance` the report is skipped, so the normal test run stays fast. It prints to the console and writes `app/build/balance/report.txt`. About 4 minutes for 300 raids per kit on 3 threads. With 300 raids the noise is about 3 points of survival; use 300 or more before trusting a change.

To replay one raid of the report (a stuck one, say) and see where the player is every 3 seconds: `-Pblarkov.repro=<seed>` (the kit is `seed / 100000`: 0 starter, 1 middle, 2 best). It runs `StuckRepro` only.

## Kits

| Kit | Gear | Worth |
|---|---|---|
| starter | what a new player gets | 59k mk |
| middle | Boar, carrier vest (class 4), combat helmet | 125k mk |
| best | Kestrel and top armor | 277k mk |

## Before and after

300 raids per kit (the "before" is the code as the first cut-off run left it).

| | before | after | target |
|---|---|---|---|
| starter survival | 39% | 47% | 40-55% |
| middle survival | 38% | 52% | 50-65% |
| best survival | 68% | 66% | 60-75% |
| middle raid length, survived (mean) | not recorded | 7.4 min | 7-14 min |
| deaths without a bark in the 2 s before | 1% (run 4) | 1% | under 5% |
| stuck raids | 0 | 0 | 0 |
| starter loot out, survived raid, mean | 124k mk | 96k mk (86k without the Lockkeeper's Tide book) | 40-90k mk |
| starter loot out, survived raid, median | 91k mk (run 4) | 70k mk | |
| first raid (starter kit, Low Tide) survival | 70% | 83% (100 raids each, so about +-5) | forgiving |
| level 3 builds (600k mk), starter | 27 raids (run 4) | 25 raids | |
| every build (900k mk), starter | 40 raids (run 4) | 38 raids | 25-35 for the last levels |

What changed, in one line each:

- `Actor.Part` head weight 7 to 6; `Tuning.BLOCKED_DAMAGE` is now a named constant (0.22 to 0.3: armor that stops a round still hurts).
- `Tuning.BOSS_PEN_BONUS` 25 (kept); Lockkeeper aim error settled 3.2 to 2.5 tiles at range.
- `BrainProfile` Wader and Runner: slower to react and sloppier at the start of a fight (see `Brain.kt`).
- `Spawner`: bots' carried items use the same tables as boxes (before, Runners carried Recorders and Cards); Runner vests and helmets are mostly light; Runner extras come from jackets, desks, loose and duffle; Runner medkit 50%; Runner money 1-4k; fewer, plainer boxes (`LOOT_BOX_SHARE` 0.5, `LOOT_MONEY_SCALE` 0.15); Ledger and Barometer weights down.
- `Spawner.spawnRunners`: Runners start at least `Tuning.RUNNER_SPAWN_MIN_TILES` (55) from the player. `Forecast.roll`: with the Lockkeeper out the player lands at least `Tuning.KEEPER_SPAWN_MIN_TILES` (45) from the Pump House. Together these moved deaths from the first two minutes into the middle of the raid.

- `Brain`: bots no longer push at wall corners beside their cover, go back behind it after leaning out (before, they sat down where they stood, in the open), and come round something that stops their bullets. That made them much deadlier (starter survival 51% to 36%), so their aim is wider: Wader 19/8 to 28/11.5 degrees (first sight / settled), Runner 16/4.5 to 20/5.6. After it, 400 raids per kit: survival 50 / 57 / 75%, no stuck raid. First raid 70% of 133 (76% with the old bots in the same run).

## What the report says (300 raids per kit, before the change to cover above)

| | starter | middle | best |
|---|---|---|---|
| survival | 47% | 52% | 66% |
| raid length, mean (survived raids) | 4.6 (6.4) min | 5.6 (7.4) min | 6.4 (7.6) min |
| a survived raid sells for | 51k mk | 81k mk | 92k mk |
| every raid brings (survived or not) | 24k mk | 42k mk | 60k mk |
| kills per raid | 2.4 | 3.0 | 3.2 |
| killed by | Runner 69%, Wader 24%, Keeper 7% | Runner 58%, Wader 32%, Keeper 9% | Runner 57%, Wader 28%, Keeper 14% |
| median distance of the shot that killed | 5.8 tiles | 6.5 tiles | 6.2 tiles |
| first bark to first hit, median | 29 s | 26 s | 27 s |
| hits with no bark in the 2 s before | 1% | 1% | 0% |
| Lockkeeper: out / player killed / he is killed | 86 / 11 / 5 | 88 / 12 / 7 | 91 / 13 / 11 |

The first bark arrives well before the first hit: the player is always told. The few hits without a bark are a fight that began as a bark more than 4 seconds ago was lost track of.

## Decisions and caveats

- **Raid length.** The target "middle 7-14 min" is read as the raids the player gets out of (the ones that run their course): mean 7.4, median 7.7 min. Counting lost raids too, the mean is 5.6 min, because a lost raid ends where he dies.
- **Loot out, starter.** Mean 96k mk is over the band's top, 86k without the Lockkeeper's Tide book (a quest item worth 15k that only the boss carries). The median is 70k mk. I stopped trimming because more cuts would empty the boxes before the hideout tasks could be reached (see below).
- **Economy.** A survived starter raid sells for 51k mk, which is 3.4 level 1 stations (15k each), not one. A level 1 station per survived raid would mean selling at about 15k, and then the last levels (900k mk in all) would take over 100 raids. The two targets cannot both hold with the station costs in `Economy.kt`, so I held the pace target (all builds in 38 raids for the starter kit, 21 for the middle, 15 for the best) and left the station costs alone. Gross numbers: losing the kit on a death makes the net per raid about -8k (starter), -18k (middle) and -35k (best) if the kit is rebought at resale value, so the better kits are not an income in themselves; they buy survival. This is a game design decision for the coordinator.
- **Tasks.** `task supply` in the report counts what lies in a raid (boxes and bots), not what the autopilot picks up: it only takes what is worth the room. At that supply: Ledgers for "Double entry" in 3-4 raids, a Barometer in 9-12 raids, Bandages and Medkits in under 1, Eel skins in 1, 6 Waders in 3 raids, 3 Runners in 4-5, 6 boxes in the Chandlery in 6, 35 kg out in 0-16% of raids (needs the big bag, as designed).
- **First raid.** Survival 83% in 100 raids, mean length 6.6 min, mean loot 70k mk. It reads high against a 100-raid sample; the first raid stays forgiving on purpose (4 Waders, no Runners for 6 minutes), and the gear comes back once after dying in it.
- **Station materials (25 December).** Fuel, batteries, chains, relay boards, code cards and chart recorders were priced as dear things and all but never turned up (fuel in none of 150 raids), so the third levels could not be built. They now have their own weights (`Tuning.LOOT_STATION_WEIGHT`): fuel, battery, chain and board lie in at least one raid in four, cards and recorder in at least one in twelve. Same 300 seeds before and after: starter loot out mean 107k to 124k and median 76k to 89k mk, a survived raid sells for 56k to 63k; middle 170k to 184k, best 175k to 199k. Survival moved within the noise (52/58/75% to 48/60/75%). The starter mean was over its band before this and is further over it now.
- **Stuck raids.** The harness calls a raid stuck when the player has barely moved for 80 seconds and is doing nothing (not fighting, not at a box or body, no loot taken). A player working a small room used to trip it; looting now counts as work. No stuck raids in any of the last runs (several thousand raids).
- **Noise.** The autopilot is random; 150 raids is +-4 points of survival. Do not tune on fewer than 300.

## After the review fixes

Rerun after the bot fixes (bots leave combat when they lose the player, noises reach bots, flankers go by what they last saw), 300 raids per kit: starter 47%, middle 61%, best 71%, first raid 73% (100 raids). All kits are inside their targets. The first raid is 10 points lower than before (83%): bots now re-react when the player returns after a long gap, so a first raid is somewhat less forgiving.

## Loot value after the station materials (25 December)

Making fuel, batteries, chains, boards, cards and recorders turn up (see "Station materials" above) put the starter kit's loot out at 124k mk, over the 40-90k band. This takes some of it back. 400 raids per kit, seeds from 1000, same machine, before = `dc7d10b9`:

| | before | after | target |
|---|---|---|---|
| starter survival (got out) | 50% (46%) | 46% (43%) | 40-55% |
| middle survival | 61% | 59% | 50-65% |
| best survival | 75% | 76% | 60-75% |
| starter loot out, survived raid, mean | 120.8k mk (108.0k without the Tide book) | 107.2k mk (96.9k without) | 40-90k |
| starter loot out, median | 87.7k mk | 76.0k mk | |
| middle / best loot out, mean | 180.0k / 197.0k mk | 162.8k / 179.8k mk | |
| level 3 builds (600k mk), starter / middle / best | 19.7 / 10.2 / 7.5 raids | 24.0 / 11.6 / 8.1 raids | |
| every build (900k mk), starter / middle / best | 29.5 / 15.3 / 11.2 raids | 35.9 / 17.4 / 12.2 raids | 25-35 for the last levels |
| first raid survival (133 raids), loot mean | 69%, 78.1k mk | 65%, 78.7k mk | forgiving |
| stuck raids | 0 | 0 | 0 |

What changed:

- **Why wires and eel skins did not help.** Cutting a cheap item from a table only hands its share to the dearer ones: wires out of the crates and PCs made boards, a 34k mk item, ten per cent of the loot. A first try that thinned wires, eel skins, lamps and ledgers moved the mean from 120.8k to 121.7k. Only the wires in crates and duffles, eel skins, lamps, the ledger and lamp extras stayed thinner (they were far over what a hideout or a task needs); wires in toolboxes and PCs are back where they were.
- `Tuning.LOOT_DEAR_WEIGHT` 0.03 to 0.02: the dear things that no station or task needs (watch, intel, sextant, bell, guns and the Barometer from ordinary boxes) are a third rarer. The Barometer in the Cold Store (the task) is untouched: one lies in 10-12 raids of the starter and middle kits.
- `Tuning.LOOT_STATION_WEIGHT` chain 0.6 to 0.3: a chain was in one raid in two; one is all a strongbox needs. Fuel, batteries, boards and cards stay at the weights that keep the guard test (`ReviewFixesTest.everyStationMaterialTurnsUpInAReasonableNumberOfRaids`) passing, which is the floor: at those rates station materials alone are about 35-40k mk of every survived raid, so the band can only be reached from the rest.
- Runners (`Spawner.spawnPmc`): combat helmet and carrier vest 30% less common, heavy vest, heavy helmet and raid pack half as common. Bodies were 70k of the 106k picked up in a starter raid, and the heavy pieces are 85-140k mk each. The Runners are a little softer to shoot, not measurably: survival moved 4 points down for the starter kit, which is the noise of 400 raids, not a change.
- Task supply, starter kit, raids per hand-in: Ledger x2 5.4 (was 3.7), Eel skins x2 1.6 (1.1), Barometer 12.5 (13.3), 6 Waders 3.2 (3.3), 3 Runners 5.7 (5.4), 6 boxes in the Chandlery 6.4 (6.8).

Left over the band: the starter mean is 97k without the Tide book, 107k with it, the median 76k is inside. The three things that keep the mean up are the chart recorder, the relay board and the Barometer, which the guard test and the task need. I stopped here rather than thin the boxes further, because every cut from now on empties the places where the hideout materials lie. The hideout pace went from 29.5 to 35.9 raids for every build, back near the 38 the doc held before the materials were made common. Do not tune on less than 400 raids: the starter mean moves by 7k between runs of the same code.

## After the people fixes (25 December)

Changes that touch the numbers: bots shoot a player only when he is on his screen (8.5 by 15 tiles) and close in otherwise; the first raid starts on the road south of the Chandlery with one Runner at most, rich Chandlery boxes and one more Wader walking toward the start; friend-in-line margin grows with weapon spread; the player slides along door and wall corners.

300 raids per kit, seeds from 1000 (`-Pblarkov.balance.raids=300`), after the loot values:

| | now | target |
|---|---|---|
| starter survival (got out) | 47% (44%) | 40-55% |
| middle survival (got out) | 50% (48%) | 50-65% |
| best survival (got out) | 75% (73%) | 60-75% |
| first raid survival (100 raids), loot mean | 86%, 91k mk | forgiving |
| starter loot out, survived: mean / median | 107k / 84k mk | median band held, mean above it as before |
| starter raids for the three level 3 builds / every build | 23 / 34 | |

Deaths by Runner 68% in the starter and middle kits. The middle kit sits on the lower edge of its band and the best kit on the upper edge, both within the 3 points of noise, so nothing was tuned. First raid by autopilot (`FirstMinutesTest`, 50 seeds): median 7 s to the first open box, median 58 s to the first hostile man on screen.

## After the view-rule fixes (25 December, second pass)

Changes that touch the numbers: nobody fires at the player from where he cannot see him. "Seen" is the camera's real rectangle at rest and when aiming (`core/ViewBox.kt`, margin 1.5 tiles) minus the exit strip. A bot that is off the picture closes in or goes round (after 2.5 s out of the picture he also leaves cover); a pinned player who is hidden is not suppressed. The first raid has four Waders at the start and a fifth walking the Chandlery forecourt from 25 s.

300 raids per kit, seeds from 1000, 3 threads (`-Pblarkov.balance=true -Pblarkov.balance.raids=300`):

| | now | target |
|---|---|---|
| starter survival (got out) | 42% (39%) | 40-55% |
| middle survival (got out) | 58% (56%) | 50-65% |
| best survival (got out) | 72% (70%) | 60-75% |
| first raid survival (100 raids), loot mean | 91%, 98k mk | forgiving |
| starter loot out, survived: mean / median | 104k / 78k mk | median band held, mean above it as before |
| starter raids for the three level 3 builds / every build | 26.9 / 40.3 | 25-35 for the last levels |
| middle / best raids for every build | 16.6 / 11.9 | |
| stuck raids | 0 | 0 |

Deaths by Runner 75% (starter), 75% (middle), 60% (best); median death range 4.4-4.6 tiles. Every survival figure is inside its band, so nothing was tuned. The starter is on the low edge of its band (it was 47%, the noise of 300 raids is about 3 points, the rule costs the Runners some ambushes from outside the picture). The starter hideout pace (40 raids for every build) is above 25-35 because of that and of the lost kits; the middle and best kits are inside. Left alone: the number follows the survival rate, and the survival rate is in its band.

First raid by `FirstManOnScreenTest` (30 seeds, a man on the screen by 90 s): standing still median 31 s, none missing; looting the Chandlery median 32 s, none missing. Walking straight to the Toll Arch: raids end at about 34 s and nobody sees a man (not asserted).

## After the first fight fixes (26 December)

Changes that touch the numbers: a Wader without a round left gives up (before, he stood silent for the rest of the raid); a man who only had a glimpse of his target walks on instead of waiting at the corner again and again; a hurt man who has not been hit for 10 s stops hiding; nobody opens fire through a corner only he can see round.

300 raids per kit as above, and 900 per kit (`-Pblarkov.balance.raids=900`), because 300 cannot tell these builds apart. "Before" is 3cb29ca8 with the same tools.

| | 300 raids, before | 300 raids, now | 900 raids, before | 900 raids, now | target |
|---|---|---|---|---|---|
| starter survival (got out) | 54% | 53% (48%) | 49% (45%) | 52% (48%) | 40-55% |
| middle survival (got out) | 58% | 54% (50%) | 56% (54%) | 57% (54%) | 50-65% |
| best survival (got out) | 72% | 76% (74%) | 73% (70%) | 75% (73%) | 60-75% |
| first raid survival (a third as many raids) | 88% | 86% | 85% | 82% | forgiving |
| starter loot out, survived: mean / median | | 131k / 95k mk | 120k / 83k mk | 116k / 84k mk | |
| starter raids for every build | 26.2 | 25.1 | 29.4 | 28.7 | 25-35 |
| middle / best raids for every build | 15.6 / 11.4 | 19.1 / 11.5 | 16.9 / 11.7 | 16.9 / 11.4 | |
| stuck raids | 0 | 0 | 0 | 0 | 0 |

Nothing was tuned: every figure of the 900 is inside its band, and later raids moved by 1 to 3 points, within the noise. The 76% of the best kit over 300 raids is noise too (75% over 900). The starter's 42% and 40 raids of the section above were measured before the changes of 25 December's last round.

**A beginner's first 110 seconds** (200 first raids, seeds 1 to 200, the phone's picture; "silent" and "hidden" are the raids in which the man he met did not fire for over 30 s in all, in open view or behind something inside the picture):

| Player | died | silent | hidden | met nobody |
|---|---|---|---|---|
| stands still: d0fc9afb / 3cb29ca8 / now | 67 / 26 / 20 | 29 / 48 / 0 | 108 / 101 / 0 | 0 / 0 / 0 |
| shoots back badly (14 degrees off, 2 to 3.5 s late) | 32 / 10 / 10 | 32 / 29 / 0 | 44 / 36 / 0 | 0 / 0 / 0 |
| loots the Chandlery, never shoots | 0 / 0 / 41 | 0 / 0 / 0 | 0 / 0 / 0 | 200 / 200 / 0 |
| loots the Chandlery, shoots back badly | 0 / 0 / 15 | 0 / 0 / 0 | 0 / 0 / 0 | 200 / 200 / 0 |

The looter met nobody before, because the near Wader waited until his starting place was outside the picture, walls or not. `FirstFightFixesTest`, `HurtBehindACrateTest`, `OutOfRoundsTest` and `FirstManOnScreenTest` hold these.
