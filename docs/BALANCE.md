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
