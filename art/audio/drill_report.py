"""Turns the logcat of a debug sound drill into the table of docs/SOUND_ENGINE.md.

    python art/audio/drill_report.py drill_*.log            # markdown table, then the cues nothing played
    python art/audio/drill_report.py --cues a.log b.log     # only the cue list
    python art/audio/drill_report.py --by-step weather.log  # what started under each marker (the weather drill)

The drill (`--es sounddrill all` on a debug launch of the raid scene) writes one `DRILL <label>` line per step, then for
each thing it injected the sound lines the engine wrote and one `drill-event` line that says how many sounds it made.
"""
import json
import re
import sys
from pathlib import Path

CUES = Path(__file__).resolve().parents[2] / "app/src/main/assets/audio/cues.json"
LINE = re.compile(r"BlarkovAudio: (.*)$")
PLAY = re.compile(r"^(play|music) (\S+)")
SKIP = re.compile(r"^skip (\S+) (.*)$")
NUM = re.compile(r"(plays|d|walls)=(-?[\d.]+)")


def read(paths):
    """Yields (label, outcome) for every injected event, and the set of cue names that played anywhere."""
    rows, played = [], set()
    label = None
    pending = None
    for path in paths:
        for raw in Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
            m = LINE.search(raw)
            if not m:
                continue
            t = m.group(1)
            pm = PLAY.match(t)
            if pm and pm.group(2) != "stop":
                played.add(pm.group(2))
            if t.startswith("DRILL "):
                label = t[6:]
                pending = None
            elif t == "begin":
                pending = []
            elif pending is not None and (pm or SKIP.match(t)):
                pending.append(t)
            elif t.startswith("drill-event") and pending is not None:
                nums = dict(NUM.findall(t))
                cues = [PLAY.match(x).group(2) for x in pending if PLAY.match(x)]
                skips = [SKIP.match(x).group(1) + " (" + SKIP.match(x).group(2) + ")" for x in pending if SKIP.match(x)]
                rows.append((label, cues, skips, nums, t))
                pending = None
            elif t.startswith("event"):
                pending = None
    return rows, played


def table(rows):
    out = ["| Step | Cues started | Distance | Walls | Seen |", "|---|---|---|---|---|"]
    for label, cues, skips, nums, _ in rows:
        seen = "yes" if cues else ("NOT DECODED" if skips else "silent")
        d = nums.get("d", "-1")
        w = nums.get("walls", "-1")
        out.append(f"| {label} | {', '.join(cues) or ', '.join(skips) or '-'} | {'-' if d.startswith('-') else d} | {'-' if w.startswith('-') else w} | {seen} |")
    return "\n".join(out)


def by_step(paths):
    """The weather drill injects nothing: list every cue that started under each `DRILL <label>` marker, with how many times."""
    steps, label = {}, None
    for path in paths:
        for raw in Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
            m = LINE.search(raw)
            if not m:
                continue
            t = m.group(1)
            if t.startswith("DRILL "):
                label = t[6:]
                steps.setdefault(label, {})
            elif label and PLAY.match(t) and PLAY.match(t).group(2) != "stop":
                n = PLAY.match(t).group(2)
                steps[label][n] = steps[label].get(n, 0) + 1
    out = ["| Step | Cues started (times) |", "|---|---|"]
    for label, c in steps.items():
        out.append(f"| {label} | {', '.join(f'{n} x{k}' for n, k in c.items()) or '-'} |")
    return "\n".join(out)


def main(argv):
    if "--by-step" in argv:
        print(by_step([a for a in argv if not a.startswith("--")]))
        return
    only_cues = "--cues" in argv
    paths = [a for a in argv if not a.startswith("--")]
    rows, played = read(paths)
    names = list(json.loads(CUES.read_text(encoding="utf-8"))["cues"]) if CUES.exists() else []
    if not only_cues:
        print(table(rows))
        print()
    never = [n for n in names if n not in played and not n.startswith("ir.")]
    print(f"{len(rows)} injected events, {sum(1 for r in rows if r[1])} made sound, {sum(1 for r in rows if not r[1])} did not")
    print(f"{len(played)} cues started, {len(never)} never: " + ", ".join(never))


if __name__ == "__main__":
    main(sys.argv[1:])
