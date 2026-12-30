# Content: what the finished game contains

Binding, like `ART_BIBLE.md` (look) and `ARCHITECTURE.md` (how parts meet). Decided on 2026-12-24. If a number plays badly, change the number here and in `Tuning`, and say so in the commit.

## 1. The raid

Loop: hideout, deploy, land, search, fight or avoid, carry too much, get out, count it. A raid is 25 minutes at most; a good one is 8 to 15.

**Stamina.** Pushing the move stick past 92% sprints (1.35x walking speed) and spends stamina: 100 units, 12 per second light, rising in a straight line to 26 per second at 40 kg. It returns at 14 per second after 0.8 s without sprinting, half as fast when heavy. At 0 you cannot sprint until 25 is back, and your breath is heard by you and by anyone within 4 tiles. You cannot fire while sprinting; the gun comes up in 0.2 s.

**Threats are readable before they are lethal.**
- A bot that sees you barks and raises its weapon before the first shot: Waders 0.7 to 1.2 s, Runners 0.4 to 0.7 s, the Lockkeeper 0.9 s. The first burst goes wide on purpose (aim error starts high and settles).
- Every shot, step, door and bark outside your sight gives a faint ripple at the screen edge in its direction; gunfire is stronger than steps.
- The death screen says who, with what, from how far, where it hit, and shows the direction.

**Bots** use cover (a solid tile between them and the threat within 6 tiles), lean out to fire, reload and heal behind it, give each other covering fire, flank when two or more fight one target, search where they lost you, and run when badly hurt. They pick up better guns and loot boxes when calm, open doors, and leave by an exit when their bag is full (Runners). Waders are nervous, loud and miss; Runners are quiet, quick and patient. A Wader alone and badly hurt may give up: drops his gun, hands up, walks away. Killing him then costs Mira's goodwill (no reward from her for that raid's tasks).

`Fx.Bark(actorId, x, y, kind)` with kinds SPOTTED, HEARD, LOST, RELOADING, HURT, ALLY_DOWN, SEARCHING, GIVE_UP, BREATHLESS. Barks are wordless voices.

## 2. The Lockkeeper

He still keeps the sluices for an Authority that left. `Faction.KEEPER`, name "The Lockkeeper". Long Bottle enamel coat, brass-bound peaked cap, a lantern at his belt (a warm light you see before him). In 30% of raids from the third raid on, or always while the task "Slack water" is active. Lives at the Pump House, walks the sluice and quay.

- 1.6x health, class 4 plates under the coat, Boar with penetrating rounds. Two Waders in Authority oilskins (`KEEPER` too) walk with him.
- **The bell.** When he first sees you, or hears a shot within 30 tiles, he rings the handbell (`Fx.Bell`, heard over the whole map, 1.6 s in which he does not shoot). Every keeper comes to it.
- **He walks, never runs.** Phase 1: slow advance, long bursts that pin you behind cover. Under 50%: falls back into the Pump House, shuts the doors, waits by the wheel and heals once (6 s, interruptible). What counts is the worse of his whole health and his chest or head, because a chest wound kills while the limbs are whole (by whole health alone the sluice opened in one kill out of five; now in about three). Under 35%: opens the sluice (`Fx.SluiceOpen`): all lamps near the Pump House go out for 20 s and he comes for you by lantern light.
- He drops the **Lock key** (`k_lock`, opens the new strongroom in the Pump House) and the **Tide book** (`v_tidebook`, 1 x 2, 210,000 mk).

## 3. New items (ids are final)

| id | Name | Cells | Notes |
|---|---|---|---|
| `k_lock` | Lock key | 1 x 1 | Pump House strongroom |
| `v_tidebook` | Tide book | 1 x 2 | the Lockkeeper's ledger |
| `v_bell` | Brass handbell | 1 x 1 | 38,000, valuable |
| `v_eelskins` | Bundle of eel skins | 1 x 1 | 6,500, barter, stack 3 |
| `v_ledger` | Tally ledger | 1 x 2 | 27,000, valuable, Tally Office and hostel |
| `v_sextant` | Sextant | 1 x 1 | 46,000, valuable, rare |
| `v_rope` | Coil of rope | 1 x 1 | 3,200, barter, stack 3 |
| `v_lamp` | Hurricane lamp | 1 x 2 | 8,000, barter |
| `f_flask` | Flask of tea | 1 x 1 | use: 40 stamina back at once, 1.5 s |
| `m_splint` | Splint | 1 x 1 | 5,000, brings one limb back at 20%, 4 s |

`v_gpu`, `v_crypto`, `v_board` and `v_scanner` keep their ids and prices but become things of this place: **Chart recorder** (Recorder), **Punched code cards** (Cards), **Relay board** (Board), **Barometer** (Barometer). Icons change to match.

## 4. Hideout: the lock cottage

Five stations, levels 0 to 3. `Station` enum, costs in marks plus items from the stash.

| Station | Each level |
|---|---|
| `SHELVES` | stash grows by 10 rows (40 to 70) |
| `STRONGBOX` | lockbox 2 x 2, 3 x 2, 3 x 3, 4 x 3 |
| `BENCH` | repairs armor for marks (at 60%, 45%, 30% of new price for full durability); level 2 packs loose rounds: trades 60 basic for 30 penetrating of the same calibre plus marks |
| `STOVE` | a meal before a raid (uses one Canned beef or Water): +15, +25, +40 stamina that raid |
| `RADIO` | level 1 shows the coming mood, level 2 which chance exits are open, level 3 whether the Lockkeeper is out |

Costs, level 1, 2, 3: marks 15,000 / 45,000 / 120,000 plus for SHELVES bolts 2 / 4 / 5 and rope 1 / 2 / 3; STRONGBOX bolts 2, chain 1, code cards 1; BENCH bolts 3, wires 3, relay board 2; STOVE fuel 1, lamp 1, fuel 2; RADIO wires 2, battery 1, chart recorder 1.

The hideout screen is one room, drawn in the game's own art, lit by a lamp and by the raid mood outside the window. Stations sit in it and visibly change with each level.

## 5. Tasks

Traders give tasks; progress is counted in the raid and only kept if you get out, except kills and visits, which always count. Item tasks need found-in-raid items (the wax seal), so the seal is saved.

| id | Trader | Title | Do | Reward |
|---|---|---|---|---|
| `t_firstout` | Gravik | Get your feet wet | Leave Brackwater alive | 5,000 mk, 60 5.45 FMJ |
| `t_shelves` | The Broker | Stock take | Search 6 containers in the Chandlery | Back room key, 200 xp |
| `t_bandage` | Mira | Clean linen | Bring 3 Bandages and 1 Field medkit | Surgical kit, 6,000 mk |
| `t_waders` | Gravik | Thin the reeds | Lose 6 Waders | Rook-12, 40 Buck |
| `t_hostel` | Mira | Bed count | Visit both hostel houses in one raid and get out | Tac rig, 8,000 mk |
| `t_eel` | The Broker | Eelman's due | Leave by Eelman's Punt with 2 Bundles of eel skins | Day pack, 12,000 mk |
| `t_office` | The Broker | Double entry | Bring 2 Tally ledgers | Purser's key, 15,000 mk |
| `t_wheel` | Gravik | Turn the wheel | Turn the sluice wheel and leave by the Sluice Gate | Adder 9, 120 9mm AP |
| `t_runner` | Gravik | Professional courtesy | Lose 3 Runners, one of them with a Heron or Rook-12 | Plate carrier, 20,000 mk |
| `t_cold` | Mira | Cold chain | Bring a Barometer from the Cold Store | Combat helmet, 25,000 mk |
| `t_heavy` | The Broker | Heavy water | Get out carrying more than 35 kg | Raid pack, 15,000 mk |
| `t_slack` | Gravik | Slack water | Lose the Lockkeeper and bring back his Tide book | Kestrel, Assault plates, the last page |

`t_firstout`, `t_shelves` and `t_bandage` are open from the start; the rest open in order per trader, `t_slack` after any nine. After a task from each trader is done, each trader also has one **standing order** (bring N of a barter item for marks, 1.6x its price), new after every raid, so there is always something to do. Each trader's lines for offering, waiting and finishing are two sentences at most, in the voice of the art bible, section 11.

## 6. First raid

Always Low Tide, spawn at the west road by the Chandlery, Storm Drain open, 4 Waders and no Runners for the first 6 minutes. A `Coach` in `core` watches the raid and shows one line at a time, each at the moment it is useful, each once (a line cut short before it was up for 4 s comes back): move, aim, search, take, heavy, hurt, exits, stay in the exit, lockbox. Never pauses the game, never blocks the view, can be turned off. Dying in the first raid gives the gear back once ("Gravik fished your things out. He won't again.").

The first raid has four Waders at the start and one more later: 25 s in (`Tuning.FIRST_RAID_NEAR_SEC`), if the player cannot see the east end of the Chandlery forecourt (off the screen, or behind a wall), a fifth Wader starts walking the forecourt (`Tuning.FIRST_RAID_NEAR_ROUTE`), so a player who stands still or loots the first building meets him (about 30 s). A player who has not had him on screen after 55 s (`FIRST_RAID_MEET_SEC`) is walked up to by him (`World.meetWader`, `Brain.lookAt`). To a player who keeps that spot in view he comes from the nearest round out of sight. He carries the pistol and 20 rounds (`FIRST_RAID_NEAR_ROUNDS`), so a beginner who only stands there dies about one time in ten. **Any Wader without a round left drops his gun and walks off**, as one who is badly hurt may. The aim lesson is shown only while a man is on the screen and in sight, outlasts him by 0.7 s and comes back with him (`Coach`, `ViewBox`). Limit: a player who walks straight to the Toll Arch leaves in about 34 s and may never see a man (not asserted; `FirstManOnScreenTest` prints it).

**Nobody fires from where you cannot see him.** A bot that is not inside the picture the player has (`core/ViewBox.kt`: the camera's rectangle at rest and when aiming, less a margin, and not the area under the exit strip) does not shoot at him, nor pins him down with suppressing fire; he closes in or goes round until he is on the screen. The Lockkeeper is the exception. The aspect comes from the real view (`World.viewAspect`, set by `RaidView`). A key or the exit strip fades while a man the player can see stands under it (`HudRules.under`).

**A raid the phone cut off.** Leaving the app pauses the raid. If Android closes the game while it is in the background, the player gets back exactly what he took in and nothing he found there, and the title slip says so. If the game stops while he is playing, he dies, the tide takes him or he leaves by the pause menu, it costs the gear as always; the lockbox stays (`RaidCheckpoint`).

## 7. Screens

Title, Hideout (room with stations, tasks, traders, stash, deploy), Stash and loadout, Trader (buy, sell, tasks), Deploy (what you bring, what it is worth, the forecast), Raid HUD, Loot, Map (a tide chart on the wall and in the raid: no live position, marks for exits), Pause and settings, Result (Got out, Left early, Lost, Left behind). Settings: sound, music, vibration, shake, left-handed layout, HUD size, hints.

## 8. Weapons: one design language

Built or altered in the Authority's own shops: cast and folded steel in Bottle or Pewter paint, brass fittings, riveted plates, waxed cord, cork and dark timber. **None may be mistaken for a real firearm**, and each is told apart from straight above, because that is how the player sees it.

| Weapon | From above | From the side (icon) |
|---|---|---|
| Tern | stubby, wide square slide, brass cocking ring | deep slab body, cork grip, trigger ring of bent rod |
| Adder | short box with a wire stock folded along the right | box receiver, forward grip like a tap handle, straight magazine |
| Rook-12 | long twin tubes side by side, fat timber pump | tube over tube, brass loading gate, paddle butt |
| Harrier | **curved magazine out of the left side**, short barrel in a wide slotted brass jacket | flat enamelled receiver with a rope-wrapped carrying bar, ring-shaped butt in oxide-painted timber |
| Kestrel | thin and straight, rail like a ruler along the top, open frame stock | girder-like frame with round holes, small canted drum |
| Boar | widest body, timber cheeks both sides, big slotted muzzle block | heavy curved magazine, belly of dark timber, brass straps |
| Heron | longest, brass telescope offset to the left, skeleton stock | thin barrel with a folded bipod, scope with leather cap, wire cheek rest |

## 9. People

The **Runner** is dark and hard-edged, but the head must never merge with the body from above: a lighter weathered hood or helmet (at least 18% brighter than the shoulders), a clear dark gap at the collar, shoulders wider than the pack straps, and a face or goggles that point the way he looks. The player's Chalk mark is **one painted bar across the right shoulder pad**, never a band that closes into a ring. Waders are light, round and shapeless with three variants (sou'wester, wool cap, sack hood). The Runners you meet are never taken for the player: red-lead sleeves and helmet, square black boards over the vest and a square black pack, no shoulder pads; two variants. The grey sleeves, round pads and tan pack are the player's alone. Keepers wear Bottle oilskins; the Lockkeeper's coat reaches the ground.
