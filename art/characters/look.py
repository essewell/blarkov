import sys
sys.path.insert(0, 'art/characters')
import sheet
args = sys.argv[1:]
f, anim, out = args[0], args[1], args[2]
legs = args[3] if len(args) > 3 else None
frame = int(args[4]) if len(args) > 4 and args[4] else None
gear = [g for g in (args[5].split(',') if len(args) > 5 else []) if g]
L = sheet.person(f, anim, frame, gear=gear, legs=legs)
r = [sheet.render(L, ppt=sheet.SHOW_PPT, size=1.6, mood=m) for m in ('lowtide', 'rain', 'lastlight')]
big = sheet.render(L, ppt=300, size=1.6)
sheet.save(sheet.row(r + [big]), out, 2)
