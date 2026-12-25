"""The full cue list: every sound the game needs, whether or not it is built yet.

Names use {a,b} to expand (gun.{tern,adder}.dry -> two cues). `write_docs` renders this table into docs/SOUND.md and marks each
row built / partly built / planned by comparing the expanded names with assets/audio/cues.json, so the doc cannot drift from the
assets. To add a cue: register it in art/audio/cues/*.py (it must use one of these names), build it, run `build.py --docs`.
Columns: name pattern, group, trigger (Fx event or state), variations, versions, note.
"""
import itertools
import json
import re
from pathlib import Path

W = "tern,adder,rook,harrier,kestrel,boar,heron"
S = "mud,grass,gravel,concrete,timber,metal,shallow_water"
GAITS = "creep,walk,sprint"
LOADS = "light,medium,heavy"

# (section, [(name, group, trigger, variations, versions, note)])
PLAN = [
    ("Guns", [
        ("gun.{%s}.shot.{near,far,indoor}" % W, "gun.shot", "Fx.Shot (near/far/indoor by listener rule below)", 4, "near, far, indoor",
         "Four layers per shot (mechanism, crack, body, tail), all baked into one file. Peak-normalised alike; the engine applies distance gain from ref_m."),
        ("gun.{%s}.reload.{mag_out,mag_in,charge}" % "tern,adder,harrier,kestrel,boar,heron", "gun.mech", "Fx.ReloadBeat step MAG_OUT / MAG_IN / CHARGE", 3, "near only (the engine low-passes it for far)", "Beat times come from the weapon's reload animation; one file per beat. Each gun has its own mechanism (see Character below)."),
        ("gun.rook.reload.{shell_in,pump}", "gun.mech", "Fx.ReloadBeat step SHELL_IN / PUMP", 3, "near, far", "Shell in repeats per shell; pump doubles as the cycling sound after a shot."),
        ("gun.{%s}.dry" % W, "gun.dry", "Fx.DryFire", 2, "near, far", "Hammer or striker on an empty chamber, no crack."),
        ("gun.{%s}.select" % W, "gun.mech", "weapon swap, safety", 2, "near", "Strap, grip and a small metal click."),
        ("case.{c9,c12,c545,c556,c762,c762r}.{concrete,metal,timber,gravel,soft}", "case", "Fx.Eject after delaySec (surface under the case)", 3, "near", "Brass or plastic bounce, two to three hops; shotgun hulls roll. `soft` covers mud and grass; water has no case sound."),
    ]),
    ("Hits, misses, bodies", [
        ("impact.{mud,grass,gravel,concrete,timber,metal,shallow_water}", "impact", "Fx.Impact by surface", 4, "near, far", "Hard surfaces also get a ricochet tail. No far version: the engine low-passes the near file."),
        ("impact.{concrete,metal,gravel}.rico", "impact", "Fx.Impact on hard surface, glancing", 3, "near", "Whine of a ricochet that falls in pitch as it leaves (a Doppler dive), kept short."),
        ("miss.whiz.{pistol,rifle,shell}", "miss", "Fx.NearMiss by weapon class", 3, "near", "Passes by in 150 ms; pitch drops after the closest point."),
        ("body.hit.{head,thorax,stomach,limb}", "body.hit", "Fx.Blood by Part (not blocked)", 4, "near, far", "Wet impact; head is a sharper crack."),
        ("body.armor", "body.hit", "Fx.Blood with blocked = true", 4, "near, far", "Plate or soft armor stopping a round."),
        ("body.player.hurt", "voice.player", "Fx.PlayerHurt", 3, "near", "Wordless grunt and breath cut; direction from fromAngle."),
        ("body.fall.{back,front,side}.{soft,hard,wet}", "body.fall", "Fx.BodyFall by fall and surface", 3, "near, far", "Soft = mud/grass, hard = concrete/timber/metal/gravel, wet = shallow water."),
        ("body.gear.{light,heavy}", "body.gear", "Fx.BodyFall load", 3, "near", "Rig and pack settling after the body."),
    ]),
    ("Footsteps and gear", [
        ("step.{%s}.{%s}" % (S, GAITS), "step", "Fx.Footstep by surface and gait", 6, "near; far and indoor made by the engine filter", "Round-robin with no immediate repeat; left and right come from alternating variations."),
        ("gear.step.{%s}.{%s}" % (LOADS, GAITS), "gear", "Fx.Footstep load (layered over the step)", 4, "near", "Straps, buckles and tin; heavier loads add metal."),
        ("gear.strap", "gear", "pick up a bag or weapon", 3, "near", ""),
        ("voice.breath.{light,winded}", "voice.player", "stamina state (loop)", 1, "loop", "Winded loop starts under 20 percent stamina."),
        ("heart.beat", "heart", "health under 30 percent or blacked limb", 1, "loop", "Rate follows health in the engine."),
    ]),
    ("Voices (wordless)", [
        ("voice.{wader_a,wader_b,wader_c}.{spotted,heard,lost,reloading,hurt,ally_down,searching,give_up,breathless}", "voice.bark", "Fx.Bark kind (planned event)", 2, "near, far", "Three Wader voices; wordless barks, rasps and breaths."),
        ("voice.{runner_a,runner_b}.{spotted,heard,lost,reloading,hurt,ally_down,searching,give_up,breathless}", "voice.bark", "Fx.Bark kind", 2, "near, far", "Two Runner voices, clipped and tight."),
        ("voice.keeper.{spotted,hurt,laugh,death}", "voice.bark", "Fx.Bark, boss", 2, "near, far", "The Lockkeeper, low and slow."),
        ("bell.hand", "bell", "Fx.Bell (planned)", 2, "near, far", "Hand bell; the one sound that carries across the whole map."),
        ("bell.hand.far", "bell", "Fx.Bell heard from across the water", 2, "far", "Same bell, highs gone, estuary slap."),
    ]),
    ("Doors, containers, items", [
        ("door.{open,close,unlock,rattle}.{timber,metal}", "door", "Fx.DoorEvent action", 3, "near, far", ""),
        ("box.{open,close}.{jacket,duffle,crate,weapon_box,med_case,toolbox,file_cabinet,pc,safe}", "box", "container opened or closed", 2, "near", "Closed by walking away or by the player."),
        ("search.rustle.{cloth,metal,paper,wood}", "search", "search in progress (loop per tick)", 4, "near", "One short rustle per search tick."),
        ("search.reveal.{common,uncommon,rare,key}", "search", "Fx.SearchReveal by value tier", 3, "near", "A soft tick; keys and rare items get a small chime of metal."),
        ("item.{pick,drop}.{metal,cloth,paper,plastic,glass,wood,ammo}", "item", "loot taken / dropped by item class", 3, "near", ""),
        ("med.{bandage,kit,surgery}.loop", "med", "Fx.HealStart (loops until HealEnd)", 2, "near", "Durations: 2.5 s, 4 s, 7 s."),
        ("med.{bandage,kit,surgery}.done", "med", "Fx.HealEnd completed", 2, "near", ""),
        ("med.cancel", "med", "Fx.HealEnd not completed", 2, "near", ""),
        ("sluice.wheel.{turn,done}", "sluice", "sluice wheel interaction", 2, "near, far", "Heavy iron wheel, rust squeal."),
        ("sluice.open", "sluice", "Fx.SluiceOpen (planned)", 1, "near, far", "Gate lifting then the water roar."),
        ("power.on", "sluice", "Fx.PowerOn", 1, "near, far", "Contactor, lamps and a motor ramp."),
    ]),
    ("Place sounds", [
        ("bed.wind.{open,street,fret,indoor}", "bed.wind", "region and mood", 1, "loop, stereo", "Open 24 s, the rest 20 s, all seamless. Street rings in the buildings' pipes and rattles loose tin; fret is mist (nothing above 2 kHz, drips); indoor is wind through a wall with a draught whistling under the door."),
        ("bed.water.{piles,lap,river_far,drain,sluice_roar}", "bed.water", "near water, per region", 1, "loop, stereo", "Piles: swell slapping timber on a six-second breath. Lap: three waves up a shingle shore. River far: all low. Drain: trickle in a tube. Sluice roar: wide and loud, the engine fades it with distance."),
        ("bed.rain.{mud,grass,concrete,timber,water}", "bed.rain", "Ebb Rain mood, by surface under the player", 1, "loop, stereo", "16 s; each surface is its own drop model (mud plops, grass hush, concrete hiss, timber patter, water bubbles)."),
        ("bed.rain.roof_{tin,timber,bitumen}", "bed.rain", "Ebb Rain, indoors under that roof", 1, "loop, stereo", "Tin clatters and rings, timber drums, felt is a dull pat over a loft boom at 125 Hz."),
        ("bed.rain.drip", "bed.rain", "indoor drips", 1, "loop, stereo", "Very quiet (-40 LUFS); a drop every second or two into a puddle in a hard room."),
        ("bed.int.{brick,tin,timber,stairwell}", "bed.int", "inside a room of that kind", 1, "loop, stereo", "Room tone, brick (34/68/103 Hz modes), tin (ringing sheets), timber (creaks, settling), stairwell (air up a long tube). Outdoor beds are filtered, not replaced."),
        ("bed.machine.{hum_power,lamp_hiss}", "bed.machine", "power on / near lamps", 1, "loop, stereo", "Hum is on 50 Hz multiples (a whole number of cycles in the 16 s loop); the lamp buzzes at 100 Hz with a flicker."),
        ("bed.far.buoy", "bed.far", "estuary side of the map", 1, "loop, stereo", "30 s: runs of one to three bell strokes, long silences, low-passed by distance."),
        ("ani.gull.{call,cry,wings}", "ani", "ambient, random", 4, "near, far", "Call: three to six laughing notes. Cry: one long wail. Wings: four to seven strokes."),
        ("prop.rope.{creak,slap}", "prop", "ambient near moorings", 3, "near, far", ""),
        ("prop.chain.{rattle,sway}", "prop", "ambient near cranes", 3, "near, far", ""),
        ("dist.gun.{single,burst,heavy,shotgun}", "dist.gun", "Fx.Shot beyond 120 tiles", 4, "far", "Pure low rumble and crack, no mechanism."),
        ("ripple.{near,far}", "ripple", "distant gunfire from the creek", 2, "far", "Very quiet, for dread."),
    ]),
    ("Interface", [
        ("ui.{plate.arrive,plate.leave,tick,latch.on,latch.off,stamp.deploy,stamp.extract,stamp.dead,cloth.swipe,tag,buy,sell,deny}", "ui", "UI events", 2, "dry", "Enamel, latch, stamp, cloth; no tones, no beeps."),
        ("ui.hit.{normal,head,armor,kill}", "ui", "Fx.HitMarker", 2, "dry", "A short tick that you feel more than hear."),
        ("ui.loop.{progress,extract}", "ui.loop", "extract hold and progress", 1, "loop", ""),
        ("raid.extract.done", "ui", "extraction complete", 1, "dry", ""),
    ]),
    ("Rooms (impulse responses for the reverb bus)", [
        ("ir.{estuary,street,brick,tin,timber,stairwell}", "ir", "reverb bus, selected by the room the listener is in", 1, "stereo", "Not played; convolved. rt60 values are in cues.json under rooms."),
    ]),
    ("Music", [
        ("music.{title,hideout}", "music", "title screen, hideout", 1, "loop, stereo", "105 s and 120 s, 48 bpm, D minor: a figure that returns, a build to one great bell, a silence."),
        ("music.{deploy,extract,death}", "music", "Fx deploy, extraction, death", 1, "stereo", "Stings of 6 s, 8 s and 10 s (the extraction swell grows, death ends in silence)."),
        ("music.last3.{base,pulse}", "music", "last three minutes, two layers", 1, "loop, stereo", "60 s each, same tempo and length: start together; base alone, pulse fades in as time runs out. Pulse is 4 dB under."),
        ("music.last3", "music", "last three minutes, one file", 1, "loop, stereo", "base + pulse already mixed, for an engine that plays one music file at a time. The raid audio asks for this one."),
    ]),
]


def expand(pattern):
    parts = re.split(r"(\{[^}]*\})", pattern)
    opts = [p[1:-1].split(",") if p.startswith("{") else [p] for p in parts]
    return ["".join(c) for c in itertools.product(*opts)]


def all_names():
    return [n for _, rows in PLAN for r in rows for n in expand(r[0])]


def status(manifest):
    have = set(manifest["cues"])
    out = []
    for sec, rows in PLAN:
        for r in rows:
            names = expand(r[0])
            built = sum(n in have for n in names)
            out.append((sec, r, names, built))
    return out


def render(manifest):
    lines = []
    total = built_all = 0
    for sec, rows in PLAN:
        lines += [f"### {sec}", "", "| Cue | Group | Trigger | Var. | Versions | Built | Notes |", "|---|---|---|---|---|---|---|"]
        for s, r, names, built in (x for x in status(manifest) if x[0] == sec):
            total += len(names)
            built_all += built
            state = "yes" if built == len(names) else (f"{built}/{len(names)}" if built else "no")
            pat = r[0].replace("|", "/")
            lines.append(f"| `{pat}` | {r[1]} | {r[2]} | {r[3]} | {r[4]} | {state} | {r[5]} |")
        lines.append("")
    head = f"{len(all_names())} cue names planned in {len(PLAN)} sections; {built_all} built."
    return head, "\n".join(lines)


def write_docs(path, manifest, cues=None):
    path = Path(path)
    head, body = render(manifest)
    text = path.read_text(encoding="utf-8")
    a, b = "<!-- cue-table:start -->", "<!-- cue-table:end -->"
    i, j = text.index(a) + len(a), text.index(b)
    path.write_text(text[:i] + "\n" + head + "\n\n" + body + "\n" + text[j:], encoding="utf-8")
    print("wrote", path, head)


if __name__ == "__main__":
    m = json.loads((Path(__file__).resolve().parents[2] / "app/src/main/assets/audio/cues.json").read_text())
    print(render(m)[0])
