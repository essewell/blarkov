# Screens

How each screen is laid out, in dp, and the words on it. Look and rules: `ART_BIBLE.md` 9 and 11. Content: `CONTENT.md` 4 to 7. Rules live in `core/`; screens call them and show the text they return.

## 1. Frame

| Phone | Width x height | Use it for |
|---|---|---|
| 2424 x 1080, 420 dpi | 923 x 411 | the reference; sizes below are for this |
| 2400 x 1080 with cutout | 914 x 411, minus the cutout on one side | safe area |
| 1920 x 1080 | 731 x 411 | the narrowest: nothing may be cut or overlap |

- **Pictures go edge to edge, controls stay in the safe area** plus a 16 margin (`WindowInsets.safeDrawing`). Backgrounds never shift for the cutout.
- **Fixed and flexible:** columns with a width in this document are fixed; one column per screen is marked *flex* and takes the rest.
- **Thumbs:** the two lower corners are cheap, the top middle is dear. In menus the one primary action is always **lower right**, 56 high; in the raid the lower corners are the sticks (section 11). Back is always **upper left**, 48 x 48. Nothing destructive sits within 24 of the primary.
- **Left-handed layout** mirrors the raid's sticks and side keys only. Menus do not move.
- **Targets** are 48 or more. Smaller drawings get a 48 touch box.
- **Font scale 1.3:** text columns scroll, buttons grow in height, numbers in the raid stop at 1.15. Never cut a price. Item names end in an ellipsis and are read in full in the detail.

## 2. Materials, and what each one means

One screen uses at most three, plus the picture. **No plate covers more than 45% of a screen.** Behind plates is the scene at 35% brightness, softened (or a still of it before Android 12), never flat colour.

| Material (`Tex`) | Means | Used for | Text on it |
|---|---|---|---|
| Enamel | the Authority says so | headings, HUD, the primary button, notices | Chalk |
| Steel | a tray you put things in | every item grid and slot | Chalk on tags |
| Timber | a counter, a shelf: somebody's place | trader counter, station foot, deploy table | Chalk, on a plate or tag only |
| Paper | written down | tasks, prices, forecast, result, chart, credits | Soot `#14181A`; second ink `#4E4636` (the first, `#5A5140`, was 4.3 to 1 on the darkest paper) |
| Brass | a small label you can turn or press | tabs, counts, level tags | Soot |
| Cloth | yours | under your own loadout | Chalk on tags |
| Oxide | wrong, dangerous, or cannot be undone | errors, Fire, "Leave the raid", "Start over" | Chalk, always with a glyph |

- Steel sits **lower** than its surroundings (inner shadow at the top), enamel sits **on** them (shadow below), paper lies on timber with a slight turn of 0.6 degrees or less.
- **Depth has one source, `theme/Enamel.kt`:** `castShadow` under everything that stands proud (5 dp, paper 3, pressed 1), `bevel` for its edge (light along the top, dark along the foot, turned over when pressed), `well` for trays and slots. Do not draw a border or a shadow in a screen.
- A key has a side: 2.5 dp of darker metal or enamel under its face, gone when it is pushed in. The primary is lettered like the Authority's signs, with a painted line inside the edge.
- Signal yellow: the primary button's face, and exits. Nothing else. Arterial: wounds only.
- Fixings at plate corners only, and only on plates wider than 160.
- Glyphs: `glyph_<name>` in `drawable-nodpi`, white, tint them. A glyph never replaces a word, except back, close, pause and the wound marks, which carry a `contentDescription`.

**Type:** screen title `Heading` 24, section `Title` 18, body and buttons 14 to 16, numbers `Number` 28 for the one figure that matters, 18 for the rest.

## 3. Motion

| Motion | Says | Timing |
|---|---|---|
| Plate arrives: drops 14 dp, shadow closes from 10 to 3 | something was put in front of you | 220 ms ease-out, thunk at the end; plates of one screen 40 ms apart, three at most |
| Plate leaves | done with it | 140 ms, no sound |
| Press: 2 dp down, shadow gone | it took your press | in the same frame, tick |
| Paper slides in from the side it was handed from | somebody gives you this | 240 ms, rustle |
| **Tide line** rises or falls | time or work passing | linear, true to the time left; never decoration |
| Stamp: 1.25 to 1.0 and a 1 dp shake of the paper | settled, cannot be changed | 160 ms, thunk |
| Marks count up or down | money moved | 400 ms, at most |
| Room to stash, stash to room: the picture grows 6% toward the station and dims | you walked over to it | 260 ms |
| Mist, water, lamp flicker | the place is alive | slow loops; the lamp moves within 6% |

**Remove animations** on: everything appears in place, counts jump, loops stop, stamps are just there. The tide line still moves: it is information.

**Tide line:** a 2 dp Chalk line with a 6 dp body of `Tide` blue below it, drawn in the plate, from the left. Full is done. It is the only progress bar in the game: search, reload, heal, leave, wheel, build. In the raid clock it rises from the foot of the plate instead.

## 4. How screens follow each other

```
Title -> Hideout -> Stash -> Deploy -> Raid -> Result -> Hideout
            |-> Trader (goods, sell, tasks)     |-> Loot, Chart, Pause (over the raid)
            |-> Station (over the room)
            |-> Chart, Settings
```

System back and the back key do the same thing: close what is on top, then go up. In the raid, back opens Pause. On the title, back leaves the app. The first ever start goes Title -> Deploy (first raid) and shows the cottage after it.

## 5. Pictures

All in `assets/ui`. Scenes are 16:9 (2560 x 1440). **Fill the width; crop top and bottom only.** A 923 x 411 phone sees the middle 79% of the height.

**Title** (`title.json` gives `[x, y, w, h]` in 0..1 of the canvas). Back to front: `title_far`, `title_hall`, `mist`, `title_front`. Drift with a 24 s sine: far 0, hall 4 dp, front 10 dp. Draw `title_front` 3% wider than the screen, from the middle, so the drift never uncovers its edge. `mist` is alpha only: tint `#A9A890`, 0.5, stretched to the full width at 46% of the height, sliding 1.5 dp/s and wrapping; its two ends match.

**Hideout** (`hideout/hideout.json`: `window`, `lamp`, `anchor` per station, `at` per layer). Draw in this order:

1. `window_<mood id>` in the window box, cropped to fill.
2. `room`, then a patch `<station><level>` for each station above level 0, in the order bench, stove, radio, strongbox, shelves.
3. The same names with `_w`, `BlendMode.Plus`, tinted by the mood: this is what the window adds.
4. `fire<stove level>`, `BlendMode.Plus`, flickering between 0.85 and 1.
5. Lamp flicker: a black layer of 0 to 6% over all but the window.

| Mood | Window tint | Strength |
|---|---|---|
| `lowtide` | `#C9C4AC` | 0.75 |
| `rain` | `#9FB0B8` | 0.55 |
| `fret` | `#B9C6C6` | 0.80 |
| `lastlight` | `#FF9E5E` | 0.80 |
| `deadwater` | `#7F9BC8` | 0.40 |

Draw steps 1 to 4 once into one bitmap when a level or the mood changes, not every frame. `art/ui/compose.py` does the same on the PC. Until the radio is built the player does not know the mood: the window shows the mood of the **last** raid (`lowtide` at first).

**Traders** `trader_gravik`, `trader_mira`, `trader_broker` (1080 x 1200; the screen crops the sides and its plates cover everything below 0.59 of the height, so head, hands and bench stand above that line). **Chart** `chart.webp`; `chart.json` turns tiles into picture pixels: `left + x * tile`, `top + y * tile`. **Sign** `wordmark.webp`, 2000 x 620.

## 6. Title

*Eye goes to: the figure with the lamp.* Materials: enamel.

| What | Where | Words |
|---|---|---|
| Wordmark | upper left, 28 from the top, 264 x 82 | |
| Primary | lower right, 208 x 56 | "Go to the cottage"; the first time "Go in" |
| Settings, credits | upper right, two 48 keys, glyph and word below | "Settings", "Credits" |
| Save line | lower left, one line, `Body` on the picture with a soft shadow | "Level 4. Out of Brackwater 11 times." |

No menu list, no version number, no "tap to start". Music starts here and nowhere else in the menus. The primary arrives 600 ms after the picture; a tap anywhere before that brings it at once. Credits are one sheet of paper, 420 wide, centred, scrolling.

If a raid was cut short by the app closing, a paper slip under the save line says "The last raid was cut short. What you carried is lost." and is shown once.

## 7. Hideout

*Eye goes to: the lamp, then the glow of whatever was built last.* Materials: brass, enamel. The room is the menu.

| What | Where | Words |
|---|---|---|
| Station | touch box over the station itself, 96 x 96 or more, at its `anchor` | brass tag at its foot, 28 high: "Stove 2" |
| Marks and level | upper left, enamel, 48 high | "61,250 mk", "Level 4" with the tide line for xp |
| Settings | upper right, 48 key | "Settings" |
| Next step | top, between the marks and the settings key, one enamel plate, at most two lines | one line from what you hold, in this order: "Hand in "Clean linen" to Mira.", "You have no gun. Take one from the stash." (or "Gravik sells them." when you can pay), "You can build the bench now.", "Gravik's task: Put down 6 Waders, 2 of 6." (`NextStep.line`). Silent when there is nothing to say, and when Hints is off |
| Stash | left foot, 120 x 56, steel | "Stash" |
| Traders | next to it, 120 x 56, steel | "Traders"; a brass "1" when a task can be handed in |
| Chart | on the wall by the door, touch box on the right wall, and a 96 x 56 key | "Chart" |
| Primary | lower right, 208 x 56 | "Go to Brackwater" |

A tag for a station that can be built now carries `glyph_take` and says "Build stove". Level 0 and out of reach: tag in steel, "Stove". There are no floating icons and no badges in colour alone.

**Station plate** (over the room, 380 wide, on the side **away** from the station; the room slides 60 dp so the station stays visible):

- Heading `title`, brass level tag "Level 1 of 3", `blurb`.
- "Now" and "Next": two lines, one number each. Shelves "40 rows" / "50 rows". Strongbox "2 x 2" / "3 x 2". Bench "Mends at 60% of new" / "45%, and packs rounds". Stove "+15 stamina" / "+25 stamina". Radio "Names the weather" / "and which ways out are open".
- What it takes: a steel tray of item icons, each with "2 of 4"; short ones get `glyph_warning` and Oxide.
- Primary "Build, 45,000 mk". Cannot pay: the key stays, in steel, and says why: "Needs 2 more Bolts". Building: tide line 700 ms, hammer, the new picture fades in, the lamp flickers once.
- At the top level: "As good as it gets."
- **Bench** adds a list of what can be mended, "Mend, 4,200 mk", and from level 2 "Pack 60 FMJ into 30 AP, 2,700 mk".
- **Stove** adds "Cook a meal". Eaten: "You have eaten. +25 stamina next raid."
- **Radio** shows the forecast slip of section 10.

## 8. Stash and loadout

*Eye goes to: your own gear on the cloth.* Materials: cloth, steel, paper for detail.

| Column | Width | What |
|---|---|---|
| Loadout | flex, 219 at the least | cloth. Slots: Main weapon and Sidearm 144 x 56, Helmet, Armor, Rig, Backpack 68 x 68, two by two; then Pockets, Rig, Backpack, Lockbox grids. Scrolls |
| Stash | 480 | steel tray, 10 cells of 48, scrolls. This is the only grid drawn edge to edge |

- Top bar 48: back, "Stash", marks, then "Sort" (96) and, last, weight: `glyph_weight` "14.2 kg", and in words "Heavy" or "Overloaded".
- Primary, lower right over the stash: "Go to Brackwater", 176 x 56. It hides while an item is held.
- **Tap** moves an item to where it belongs. **Hold** lifts it: 1.08 larger, shadow 10 dp, one finger's height above the finger; the cells it would fill lighten, or hatch and show `glyph_close` if it does not fit. **Turn** (72 x 56) appears beside the other thumb while an item is held.
- **Second tap or info:** paper slip, 280 wide, over the *other* column: name in full, three facts at most, value, then "Move", "Open", "Sell 5 for...", "Throw away" (Oxide, asks once: "Throw away the Harrier? You cannot get it back."). The Sell key on a stack a task still needs asks once on the slip itself: "A task needs this. Sell anyway?" and sells on the second press. The facts scroll with an edge fade when the comparison rows run past the keys.
- Empty slot: the stencil of what goes there, and its name. Empty stash: "Nothing on the shelves yet."
- Stash full: "Stash is full." on an enamel strip at the foot for 2.5 s. All refusals in all menus use this strip.

On 731 the loadout is 219: weapon slots stay 144 wide and the four small ones go two by two.

## 9. Trader

*Eye goes to: the trader.* Materials: timber (the counter), paper, steel.

- **Left, 300:** the portrait, full height, feathered into the dark on its right side, its own light. Name plate (enamel, 48 high) at its foot: "Gravik" and `blurb`. What they say sits above it on paper, two lines, 14 sp. A flick changes the trader; two 48 keys "Mira", "The Broker" at the top.
- **Right, flex:** the counter. Brass tabs 48 high: "Goods", "Sell", "Tasks" ("Tasks 1" when one can be handed in). Marks at the right end of the tabs.
- **Goods:** steel cards two across on the timber counter: the thing in a sunken well of 112 x 96 (76 wide under 800 dp or with large letters), beside it the name, count "x 60", what it is, and a brass price key 96 x 48 "3,900 mk" at the foot. Tap a card for its paper slip; the price key buys. Too dear: key in steel, "Needs 1,200 mk more". Locked: the card is dimmed, `glyph_lockbox`, "At level 4". Order: what you can buy, then dear, then locked.
- **Sell:** your stash as a steel tray, 48 cells, 8 wide, scrolling. Tap to mark (a brass tag "1,240"). Foot: "Sell 6 for 8,310 mk". What the trader does not take is dimmed with no price; tapping it says "Mira doesn't buy that". Items a task still needs carry the seal and ask once: "A task needs this. Sell anyway?"
- **Tasks:** one paper docket per task, 88 high, turned a little: title, what to do, "2 of 3", reward. Tap opens it: the trader's words, each objective with its tide line, "Take it on", "Hand it in" (primary), or nothing. Done tasks are stamped and lie under the open ones. No tasks: "Nothing for you today." The standing order is the last docket: "Standing order: 3 Bolts, 9,600 mk", "Fill it".

Buying: a tick, marks count down, the item's icon drops from the counter to "Stash" at the foot. Handing in: stamp.

On 731 the portrait is 220 wide.

## 10. Deploy

*Eye goes to: what you stand to lose.* Materials: timber table, paper, cloth.

- **Left, 340, cloth:** your loadout laid out, no editing: main weapon large (284 x 72), the rest in one row of 52, both to the same edge. Below, `Number`: "38,400 mk at risk", then "14.2 kg, moves freely" and what is in the lockbox: "Comes home whatever happens".
- **Right, flex, paper:** "Tide table", the forecast. Rows 40 high, glyph, words: weather "Ebb Rain. Sounds carry less."; exits "Storm Drain: open", "Eelman's Punt: 7,000 mk", "Sluice Gate: turn the wheel first"; "The Lockkeeper is out." What the radio cannot tell is a row too: "Weather: no radio". Active tasks below, two lines at most.
- Warnings on one Oxide strip over the primary, most serious first, one at a time: "No weapon.", "No rounds for the Harrier.", "Nothing to stop bleeding.", "Overloaded: you slow down and tire fast." They warn and never block.
- Stove: "Eat first, +25 stamina" 160 x 48, if there is something to cook.
- Foot: "Back to the stash" 160 x 56; primary "Go in" 208 x 56.

"Go in": the lamp goes out from the edges in 500 ms, water, then the raid. The loading time is this black, with the mood's name on it: "Ebb Rain".

Mood lines: Low Tide "Clear enough. You can be seen a long way." Ebb Rain "Sounds carry less. Boots leave marks." Fret "You will hear them before you see them." Last Light "The lamps are lit. Long shadows." Dead Water "Dark. Whoever is in there has a torch."

## 11. Raid HUD

*Eye goes to: the world.* Materials: enamel, small. The middle 60% of the screen stays empty. Every plate is 85% opaque, no blur.

| What | Where | Rule |
|---|---|---|
| Move | left 45%, a stick wherever the thumb lands, radius 60 | drawn only while touched |
| Aim and fire | right 45%, the same; past the dashed ring at 75% it fires | **both lower corners belong to the sticks: no key within 120 of the foot at either side** |
| "Fire" | 72, left edge, middle of the height | the still shot: the right thumb only aims. It stays Oxide: it is the one key that hurts |
| "Crouch" / "Stand" | 56, under Fire | |
| "Heal", "Reload" | 56, right edge, middle of the height | dimmed when they would do nothing, never moved; Reload pulses once at the last quarter of a magazine |
| "Mode", "Swap" | 56, a row above those | only if the weapon has modes, only with a second weapon |
| "Bag" | 56, foot, left of the middle | |
| "Open", "Search", "Use", "Leave" | 128 x 56, foot, right of Bag | one at a time, names the thing: "Search crate". It appears without moving Bag |
| Clock | upper left, 96 x 40 | the tide rises in the plate; last 3 minutes `glyph_clock` and "3 min" said once |
| Pause | upper right, 48 | |
| "Chart" | next to pause, 48 | |
| Exits | top middle, strip 300 x 40 | each exit a mark at its bearing, name and distance for the nearest one only; open is `glyph_exit` in Signal, closed is `glyph_shut` in Pewter |
| Ammo | upper right, left of Chart, 112 x 40 | "24 / 90", mode as rounds; the weapon's name only for 3 s after a swap |
| Body | upper left under the clock, 44 x 88 | only when something is wrong; the hurt part filled from the foot, `glyph_bleed` "Bleeding", `glyph_fracture` "Leg broken" |
| Progress | foot, middle, over the breath line, 220 x 32; the player stays uncovered | words and tide line: "Reloading", "Dressing the wound", "Leaving by the Toll Arch 4" |
| Coach | under the exits strip, one line, 14 sp | goes away by itself after 6 s |
| Note | above the progress, 2 s | "Locked. Needs the Purser's key.", "Picked up 60 FMJ" |

- Hit from a side: an Arterial edge on that side, 300 ms, plus the grunt. Not a red screen.
- Keys fade to 55% after 4 s without a touch in the raid, back in one frame. Words on keys stay.
- HUD size setting: 0.9, 1.0, 1.15. Never under 48.

## 12. Loot

*Eye goes to: what is in the box.* The raid goes on behind: it is dimmed to 55% and **not** covered in the middle top, so you can see someone coming.

Two trays on the foot of the screen, 300 high, the world visible above:

| Tray | Width | What |
|---|---|---|
| The box | 5 cells and the frame, 264, left | steel. Heading: "Crate"; under it the tide line while searching and "3 still hidden" |
| Yours | flex, right | cloth with steel grids: Rig, Pockets, Backpack side by side; Lockbox last, with its own frame and `glyph_lockbox`. Slots in one row above, 56 |

- Cells are 48. Hidden items are a dark folded cloth of the item's size, with a slow breath of light on the one being searched.
- Tap takes. Hold lifts. Hold again without moving opens the paper slip: "Take", "Use", "Turn", "Drop", "Close".
- "Done" 120 x 56 lower right, steel, not Signal: leaving a box is not the point of the screen. Tapping the world above does the same.
- Refusals beside the item, 2 s: "No room.", "Still hidden.", "Too heavy to run with."
- Nothing there: "Nothing here." Nothing left: "That was all."
- The body of a Runner has a paper tag with his name instead of "Crate".
- Bag alone: the left tray is the ground: "On the ground".

On 731 both trays scroll sideways inside their frames; the box never drops below 4 cells.

## 13. Chart

*Eye goes to: the river, then the exits.* Material: paper only. In the cottage on timber, in the raid over the dimmed world.

- The chart fills the width and scrolls up and down; pinch to 2.5x. It opens with the west road in view, never at your position. **It does not show where you are**: "You are not on it. Look for the river."
- Exits: drawn by the app at `exits`, a 28 stencil and the name in 14 sp, sizes fixed while the chart zooms. Open: `glyph_exit`, Soot, ringed in Signal. Not known: a dashed ring, "?". Closed: `glyph_shut` with "Closed". Under the name what it takes: "7,000 mk", "Wheel in the Pump House".
- Places a task names get a pencil ring and the task's title.
- "Close" upper left, 48. In the raid the clock stays on top.

## 14. Pause and settings

One plate, enamel, 420 wide, left; the picture or raid stays visible on the right.

- **Pause:** "Go on" (primary), "Settings", "Leave the raid" (Oxide, apart by 24). Leave asks: "Leave now and everything you carry stays here. The lockbox comes home." "Stay" / "Leave it all". The raid stands still while paused.
- **Settings:** rows 56 high, words left, control right.

| Row | Control |
|---|---|
| Sound, Music, Vibration, Shake | a brass slide on the tide line, 160 wide, five notches, "Off" to "Full" |
| Left-handed layout, Hints | two-part switch that shows both words: "Off" / "On" |
| HUD size | "Small", "Normal", "Large" |
| Start over | Oxide, last, apart: "Start over? The cottage, the stash and every mark are gone." and hold for 1.5 s, tide line |

Changes count at once; there is no "Save".

## 15. Result

*Eye goes to: the stamp.* Material: one sheet of paper on the dark, and the place you left behind it.

- **Left, 380, paper:** heading from `RaidStatus.label`, stamped at a slight angle: "Got out" (Bottle ink), "Left early" (Pewter), "Lost" and "Left behind" (Oxide). The exit, or how: "By the Storm Drain, 18:40" / "Boar, from the east, 14 m. Head." / "The water came in."
- Rows: "Brought out 62,300 mk", "Of that found 48,100 mk", or when lost "Lost 38,400 mk", "Came home in the lockbox 12,000 mk"; then xp with the tide line, task lines "Stock take, 4 of 6".
- **Right, flex, steel:** the things that came home, seals on what was found. Lost: the tray is empty but for the lockbox, which keeps its light.
- Lost for the first time: Gravik's words on a slip, "Gravik fished your things out. He won't again."
- Primary "Back to the cottage" 208 x 56. "Left early" adds one line why it pays less.
- Behind: got out, the title picture's water at the light of the raid's mood; lost, the same with no figure and no lamp.
- Order: paper slides in, rows 80 ms apart, the stamp last. A tap finishes it all at once.

## 16. Every screen has these states

Empty, full, long name, cannot afford, locked, refused, one item, very many. The strings above are the ones to use. Check each at 731, 914 with cutout, 923, and at font scale 1.3 on 731.

## 17. Rules every key obeys

- **One press counts once.** `EnamelButton`, `PlateKey` and `IconKey` pass a press only if the last one was more than 450 ms ago (`PressGate`), so a double tap on buy, sell, build, hand in, "Go in" or Back acts once. The HUD keys are not gated: they send commands that do the same twice.
- **Hold keys do not follow Remove animations.** "Start over" counts its 1.5 s from the frame clock; with animations off it still takes 1.5 s.
- **Remove animations** is read again whenever the game comes back to the front (`rememberReduceMotion`), not once at start.
- **Words for a screen reader.** Every key has a description. A tray item reads "name, count, found in a raid" and offers press and long press as actions; the finger gestures sit on one overlay a screen reader cannot press. The settings slides step by notch with the reader's own gesture.
- **Contrast** (measured on the texture files, against 4.5 to 1 for text and 3 to 1 for large text): Chalk on enamel, steel, timber and cloth 7.5 to 10; Chalk on oxide 5.1; Soot on brass 5.2; Soot on paper 9.8. Pewter on dark is only 3.1, so it is for large text only; small grey text on dark is `PewterLight` (4.8 to 6.2). Oxide as text on dark is 1.5, so a red number on dark is `OxideLight` (4.6). The "Left early" stamp is Steel, not Pewter (1.7 on paper).
- **Dead end.** Nothing to shoot with and under 15,000 marks: opening Deploy puts the Tern 9 pistol, 24 rounds and a bandage in the loadout and says so ("Gravik left a pistol..."). It happens once; after that the rule no longer holds.
- **English whatever the phone speaks.** The layout never mirrors (`supportsRtl="false"`) and every `Type` style is fixed left to right (`textDirection` in `Theme.kt`; a `ProvideTextStyle` would not reach a `Text` that is given its own style). On an Arabic phone the raid keys had flipped, full stops had jumped to the front of lines, and "11,700 mk" read "mk 11,700".
- **Digits** are formatted with `Locale.ROOT`, so a phone in Arabic or Persian still draws 0 to 9 in clocks, counts and sprite names.

Debug scenes only (nothing is saved): `--es profile empty` opens any menu scene with a poor profile (no marks, no gun, empty stash); `--ez left true` and `--ei hud 0|1|2` set the left-handed layout and the HUD size.
