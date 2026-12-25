# Sound events, as seen on the test phone

Every sound event of a raid, the cue it started, and whether it was seen on the phone (the shared emulator, debug build, 25 December). Made by `SoundDrill` and `art/audio/drill_report.py`; how to run it is in `docs/SOUND_ENGINE.md`. **Distance** is tiles between the listener and the event, **Walls** is the occlusion count the engine used (a wall is 1.0, thick ones more, 0.5 for a doorway). "Seen" is `yes` when the engine's own trace shows a cue started, `silent` when none did (the reasons are listed under the table), `NOT DECODED` when the file had not been decoded yet.

The guns, hits, people and player groups ran on the build before the sample bank stopped evicting one-shots; world ran on the build after it. The sound code those groups exercise did not change in between.

| Step | Cues started | Distance | Walls | Seen |
|---|---|---|---|---|
| shot.own.w_p9 | gun.tern.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_kord | gun.adder.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_rook | gun.rook.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_vk74 | gun.harrier.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_kestrel | gun.kestrel.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_boar | gun.boar.shot.near | 0.0 | 0.00 | yes |
| shot.own.w_strelok | gun.heron.shot.near | 0.0 | 0.00 | yes |
| shot.enemy.d12.w_p9 | gun.tern.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_kord | gun.adder.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_rook | gun.rook.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_vk74 | gun.harrier.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_kestrel | gun.kestrel.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_boar | gun.boar.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d12.w_strelok | gun.heron.shot.near | 12.0 | 0.00 | yes |
| shot.enemy.d45.w_p9 | gun.tern.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_kord | gun.adder.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_rook | gun.rook.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_vk74 | gun.harrier.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_kestrel | gun.kestrel.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_boar | gun.boar.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d45.w_strelok | gun.heron.shot.far | 45.0 | 4.00 | yes |
| shot.enemy.d122.w_p9 | dist.gun.single | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_kord | dist.gun.single | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_rook | dist.gun.shotgun | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_vk74 | dist.gun.burst | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_kestrel | dist.gun.burst | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_boar | dist.gun.heavy | 123.1 | 0.00 | yes |
| shot.enemy.d122.w_strelok | dist.gun.heavy | 123.1 | 0.00 | yes |
| shot.own.indoors.w_p9 | gun.tern.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_kord | gun.adder.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_rook | gun.rook.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_vk74 | gun.harrier.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_kestrel | gun.kestrel.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_boar | gun.boar.shot.indoor | 0.0 | 0.00 | yes |
| shot.own.indoors.w_strelok | gun.heron.shot.indoor | 0.0 | 0.00 | yes |
| shot.enemy.indoors.nextroom.w_p9 | gun.tern.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_kord | gun.adder.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_rook | gun.rook.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_vk74 | gun.harrier.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_kestrel | gun.kestrel.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_boar | gun.boar.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.indoors.nextroom.w_strelok | gun.heron.shot.indoor | 7.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_p9 | gun.tern.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_kord | gun.adder.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_rook | gun.rook.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_vk74 | gun.harrier.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_kestrel | gun.kestrel.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_boar | gun.boar.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.outside.heard.inside.w_strelok | gun.heron.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_p9 | gun.tern.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_kord | gun.adder.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_rook | gun.rook.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_vk74 | gun.harrier.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_kestrel | gun.kestrel.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_boar | gun.boar.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.inside.heard.outside.w_strelok | gun.heron.shot.far | 8.0 | 1.00 | yes |
| shot.enemy.d3.w_vk74 | gun.harrier.shot.near | 3.0 | 0.00 | yes |
| dry.w_p9 | gun.tern.dry | - | - | yes |
| dry.w_kord | gun.adder.dry | - | - | yes |
| dry.w_rook | gun.rook.dry | - | - | yes |
| dry.w_vk74 | gun.harrier.dry | - | - | yes |
| dry.w_kestrel | gun.kestrel.dry | - | - | yes |
| dry.w_boar | gun.boar.dry | - | - | yes |
| dry.w_strelok | gun.heron.dry | - | - | yes |
| select.w_p9 | gun.tern.select | 0.0 | 0.00 | yes |
| select.w_kord | gun.adder.select | 0.0 | 0.00 | yes |
| select.w_rook | gun.rook.select | 0.0 | 0.00 | yes |
| select.w_vk74 | gun.harrier.select | 0.0 | 0.00 | yes |
| select.w_kestrel | gun.kestrel.select | 0.0 | 0.00 | yes |
| select.w_boar | gun.boar.select | 0.0 | 0.00 | yes |
| select.w_strelok | gun.heron.select | 0.0 | 0.00 | yes |
| reload.player.w_p9.MAG_OUT | gun.tern.reload.mag_out | - | - | yes |
| reload.player.w_p9.MAG_IN | gun.tern.reload.mag_in | - | - | yes |
| reload.player.w_p9.CHARGE | gun.tern.reload.charge | - | - | yes |
| reload.player.w_kord.MAG_OUT | gun.adder.reload.mag_out | - | - | yes |
| reload.player.w_kord.MAG_IN | gun.adder.reload.mag_in | - | - | yes |
| reload.player.w_kord.CHARGE | gun.adder.reload.charge | - | - | yes |
| reload.player.w_rook.SHELL_IN | gun.rook.reload.shell_in | - | - | yes |
| reload.player.w_rook.SHELL_IN | gun.rook.reload.shell_in | - | - | yes |
| reload.player.w_rook.PUMP | gun.rook.reload.pump | - | - | yes |
| reload.player.w_vk74.MAG_OUT | gun.harrier.reload.mag_out | - | - | yes |
| reload.player.w_vk74.MAG_IN | gun.harrier.reload.mag_in | - | - | yes |
| reload.player.w_vk74.CHARGE | gun.harrier.reload.charge | - | - | yes |
| reload.player.w_kestrel.MAG_OUT | gun.kestrel.reload.mag_out | - | - | yes |
| reload.player.w_kestrel.MAG_IN | gun.kestrel.reload.mag_in | - | - | yes |
| reload.player.w_kestrel.CHARGE | gun.kestrel.reload.charge | - | - | yes |
| reload.player.w_boar.MAG_OUT | gun.boar.reload.mag_out | - | - | yes |
| reload.player.w_boar.MAG_IN | gun.boar.reload.mag_in | - | - | yes |
| reload.player.w_boar.CHARGE | gun.boar.reload.charge | - | - | yes |
| reload.player.w_strelok.MAG_OUT | gun.heron.reload.mag_out | - | - | yes |
| reload.player.w_strelok.MAG_IN | gun.heron.reload.mag_in | - | - | yes |
| reload.player.w_strelok.CHARGE | gun.heron.reload.charge | - | - | yes |
| reload.enemy.d8.w_vk74.MAG_OUT | gun.harrier.reload.mag_out | 8.0 | 0.00 | yes |
| reload.enemy.d8.w_vk74.MAG_IN | gun.harrier.reload.mag_in | 8.0 | 0.00 | yes |
| reload.enemy.d8.w_vk74.CHARGE | gun.harrier.reload.charge | 8.0 | 0.00 | yes |
| eject.C9.concrete.w_p9 | case.c9.concrete | 0.0 | 0.00 | yes |
| eject.C9.metal.w_p9 | case.c9.metal | 0.0 | 0.00 | yes |
| eject.C9.timber.w_p9 | case.c9.timber | 0.0 | 0.00 | yes |
| eject.C9.gravel.w_p9 | case.c9.gravel | 0.0 | 0.00 | yes |
| eject.C9.mud.w_p9 | case.c9.soft | 0.0 | 0.00 | yes |
| eject.C9.concrete.w_kord | case.c9.concrete | 0.0 | 0.00 | yes |
| eject.C9.metal.w_kord | case.c9.metal | 0.0 | 0.00 | yes |
| eject.C9.timber.w_kord | case.c9.timber | 0.0 | 0.00 | yes |
| eject.C9.gravel.w_kord | case.c9.gravel | 0.0 | 0.00 | yes |
| eject.C9.mud.w_kord | case.c9.soft | 0.0 | 0.00 | yes |
| eject.C12.concrete.w_rook | case.c12.concrete | 0.0 | 0.00 | yes |
| eject.C12.metal.w_rook | case.c12.metal | 0.0 | 0.00 | yes |
| eject.C12.timber.w_rook | case.c12.timber | 0.0 | 0.00 | yes |
| eject.C12.gravel.w_rook | case.c12.gravel | 0.0 | 0.00 | yes |
| eject.C12.mud.w_rook | case.c12.soft | 0.0 | 0.00 | yes |
| eject.C545.concrete.w_vk74 | case.c545.concrete | 0.0 | 0.00 | yes |
| eject.C545.metal.w_vk74 | case.c545.metal | 0.0 | 0.00 | yes |
| eject.C545.timber.w_vk74 | case.c545.timber | 0.0 | 0.00 | yes |
| eject.C545.gravel.w_vk74 | case.c545.gravel | 0.0 | 0.00 | yes |
| eject.C545.mud.w_vk74 | case.c545.soft | 0.0 | 0.00 | yes |
| eject.C556.concrete.w_kestrel | case.c556.concrete | 0.0 | 0.00 | yes |
| eject.C556.metal.w_kestrel | case.c556.metal | 0.0 | 0.00 | yes |
| eject.C556.timber.w_kestrel | case.c556.timber | 0.0 | 0.00 | yes |
| eject.C556.gravel.w_kestrel | case.c556.gravel | 0.0 | 0.00 | yes |
| eject.C556.mud.w_kestrel | case.c556.soft | 0.0 | 0.00 | yes |
| eject.C762.concrete.w_boar | case.c762.concrete | 0.0 | 0.00 | yes |
| eject.C762.metal.w_boar | case.c762.metal | 0.0 | 0.00 | yes |
| eject.C762.timber.w_boar | case.c762.timber | 0.0 | 0.00 | yes |
| eject.C762.gravel.w_boar | case.c762.gravel | 0.0 | 0.00 | yes |
| eject.C762.mud.w_boar | case.c762.soft | 0.0 | 0.00 | yes |
| eject.C762R.concrete.w_strelok | case.c762r.concrete | 0.0 | 0.00 | yes |
| eject.C762R.metal.w_strelok | case.c762r.metal | 0.0 | 0.00 | yes |
| eject.C762R.timber.w_strelok | case.c762r.timber | 0.0 | 0.00 | yes |
| eject.C762R.gravel.w_strelok | case.c762r.gravel | 0.0 | 0.00 | yes |
| eject.C762R.mud.w_strelok | case.c762r.soft | 0.0 | 0.00 | yes |
| impact.mud | impact.mud | 6.0 | 0.00 | yes |
| impact.grass | impact.grass | 6.0 | 0.00 | yes |
| impact.gravel | impact.gravel, impact.gravel.rico | 6.0 | 0.00 | yes |
| impact.concrete | impact.concrete, impact.concrete.rico | 6.0 | 0.00 | yes |
| impact.timber | impact.timber | 6.0 | 0.00 | yes |
| impact.metal | impact.metal, impact.metal.rico | 6.0 | 0.00 | yes |
| impact.shallow_water | impact.shallow_water | 6.0 | 0.00 | yes |
| nearmiss.tern | miss.whiz.pistol | - | - | yes |
| nearmiss.harrier | miss.whiz.rifle | - | - | yes |
| nearmiss.rook | miss.whiz.shell | - | - | yes |
| nearmiss.far | miss.whiz.rifle | - | - | yes |
| blood.HEAD | body.hit.head | 9.0 | 0.00 | yes |
| blood.THORAX | body.hit.thorax | 9.0 | 0.00 | yes |
| blood.STOMACH | body.hit.stomach | 9.0 | 0.00 | yes |
| blood.LARM | body.hit.limb | 9.0 | 0.00 | yes |
| blood.armor | body.armor | 9.0 | 0.00 | yes |
| armor.broken | body.armor | 15.2 | 0.00 | yes |
| hitmarker.body | ui.hit.normal | - | - | yes |
| hitmarker.head | ui.hit.head | - | - | yes |
| hitmarker.armor | ui.hit.armor | - | - | yes |
| hitmarker.kill | ui.hit.kill | - | - | yes |
| hurt.small | body.player.hurt | - | - | yes |
| hurt.big | body.player.hurt | - | - | yes |
| bodyfall.BACK.mud | body.fall.back.soft, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.BACK.concrete | body.fall.back.hard, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.BACK.shallow_water | body.fall.back.wet, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.FRONT.mud | body.fall.front.soft, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.FRONT.concrete | body.fall.front.hard, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.FRONT.shallow_water | body.fall.front.wet, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.SIDE.mud | body.fall.side.soft, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.SIDE.concrete | body.fall.side.hard, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.SIDE.shallow_water | body.fall.side.wet, body.gear.heavy | 7.0 | 0.00 | yes |
| bodyfall.light | body.fall.front.soft, body.gear.light | 7.0 | 0.00 | yes |
| bodyfall.keeper | body.fall.back.hard, body.gear.heavy, voice.keeper.death | 9.0 | 0.00 | yes |
| bark.wader_a.SPOTTED | voice.wader_a.spotted | 14.0 | 0.00 | yes |
| bark.wader_a.HEARD | voice.wader_a.heard | 14.0 | 0.00 | yes |
| bark.wader_a.LOST | voice.wader_a.lost | 14.0 | 0.00 | yes |
| bark.wader_a.RELOADING | voice.wader_a.reloading | 14.0 | 0.00 | yes |
| bark.wader_a.HURT | voice.wader_a.hurt | 14.0 | 0.00 | yes |
| bark.wader_a.ALLY_DOWN | voice.wader_a.ally_down | 14.0 | 0.00 | yes |
| bark.wader_a.SEARCHING | voice.wader_a.searching | 14.0 | 0.00 | yes |
| bark.wader_a.GIVE_UP | voice.wader_a.give_up | 14.0 | 0.00 | yes |
| bark.wader_a.BREATHLESS | voice.wader_a.breathless | 14.0 | 0.00 | yes |
| bark.wader_b.SPOTTED | voice.wader_b.spotted | 14.0 | 0.00 | yes |
| bark.wader_b.HEARD | voice.wader_b.heard | 14.0 | 0.00 | yes |
| bark.wader_b.LOST | voice.wader_b.lost | 14.0 | 0.00 | yes |
| bark.wader_b.RELOADING | voice.wader_b.reloading | 14.0 | 0.00 | yes |
| bark.wader_b.HURT | voice.wader_b.hurt | 14.0 | 0.00 | yes |
| bark.wader_b.ALLY_DOWN | voice.wader_b.ally_down | 14.0 | 0.00 | yes |
| bark.wader_b.SEARCHING | voice.wader_b.searching | 14.0 | 0.00 | yes |
| bark.wader_b.GIVE_UP | voice.wader_b.give_up | 14.0 | 0.00 | yes |
| bark.wader_b.BREATHLESS | voice.wader_b.breathless | 14.0 | 0.00 | yes |
| bark.wader_c.SPOTTED | voice.wader_c.spotted | 14.0 | 0.00 | yes |
| bark.wader_c.HEARD | voice.wader_c.heard | 14.0 | 0.00 | yes |
| bark.wader_c.LOST | voice.wader_c.lost | 14.0 | 0.00 | yes |
| bark.wader_c.RELOADING | voice.wader_c.reloading | 14.0 | 0.00 | yes |
| bark.wader_c.HURT | voice.wader_c.hurt | 14.0 | 0.00 | yes |
| bark.wader_c.ALLY_DOWN | voice.wader_c.ally_down | 14.0 | 0.00 | yes |
| bark.wader_c.SEARCHING | voice.wader_c.searching | 14.0 | 0.00 | yes |
| bark.wader_c.GIVE_UP | voice.wader_c.give_up | 14.0 | 0.00 | yes |
| bark.wader_c.BREATHLESS | voice.wader_c.breathless | 14.0 | 0.00 | yes |
| bark.runner_a.SPOTTED | voice.runner_a.spotted | 14.0 | 0.00 | yes |
| bark.runner_a.HEARD | voice.runner_a.heard | 14.0 | 0.00 | yes |
| bark.runner_a.LOST | voice.runner_a.lost | 14.0 | 0.00 | yes |
| bark.runner_a.RELOADING | voice.runner_a.reloading | 14.0 | 0.00 | yes |
| bark.runner_a.HURT | voice.runner_a.hurt | 14.0 | 0.00 | yes |
| bark.runner_a.ALLY_DOWN | voice.runner_a.ally_down | 14.0 | 0.00 | yes |
| bark.runner_a.SEARCHING | voice.runner_a.searching | 14.0 | 0.00 | yes |
| bark.runner_a.GIVE_UP | voice.runner_a.give_up | 14.0 | 0.00 | yes |
| bark.runner_a.BREATHLESS | voice.runner_a.breathless | 14.0 | 0.00 | yes |
| bark.runner_b.SPOTTED | voice.runner_b.spotted | 14.0 | 0.00 | yes |
| bark.runner_b.HEARD | voice.runner_b.heard | 14.0 | 0.00 | yes |
| bark.runner_b.LOST | voice.runner_b.lost | 14.0 | 0.00 | yes |
| bark.runner_b.RELOADING | voice.runner_b.reloading | 14.0 | 0.00 | yes |
| bark.runner_b.HURT | voice.runner_b.hurt | 14.0 | 0.00 | yes |
| bark.runner_b.ALLY_DOWN | voice.runner_b.ally_down | 14.0 | 0.00 | yes |
| bark.runner_b.SEARCHING | voice.runner_b.searching | 14.0 | 0.00 | yes |
| bark.runner_b.GIVE_UP | voice.runner_b.give_up | 14.0 | 0.00 | yes |
| bark.runner_b.BREATHLESS | voice.runner_b.breathless | 14.0 | 0.00 | yes |
| bark.wader.SPOTTED.d30 | voice.wader_b.spotted | 30.0 | 1.50 | yes |
| bark.wader.SPOTTED.d50.outofrange | - | - | - | silent |
| bark.keeper.SPOTTED | voice.keeper.spotted | 14.0 | 0.00 | yes |
| bark.keeper.HEARD | voice.keeper.spotted | 14.0 | 0.00 | yes |
| bark.keeper.LOST | voice.keeper.laugh | 14.0 | 0.00 | yes |
| bark.keeper.RELOADING | - | - | - | silent |
| bark.keeper.HURT | voice.keeper.hurt | 14.0 | 0.00 | yes |
| bark.keeper.ALLY_DOWN | voice.keeper.hurt | 14.0 | 0.00 | yes |
| bark.keeper.SEARCHING | voice.keeper.laugh | 14.0 | 0.00 | yes |
| bark.keeper.GIVE_UP | - | - | - | silent |
| bark.keeper.BREATHLESS | voice.keeper.hurt | 14.0 | 0.00 | yes |
| stamina.out.player | - | - | - | silent |
| stamina.out.bot | voice.wader_b.breathless | 8.0 | 0.00 | yes |
| giveup | - | - | - | silent |
| step.player.mud.CREEP | step.mud.creep, gear.step.medium.creep | - | - | yes |
| step.player.mud.CREEP | step.mud.creep, gear.step.medium.creep | - | - | yes |
| step.player.mud.WALK | step.mud.walk, gear.step.medium.walk | - | - | yes |
| step.player.mud.WALK | step.mud.walk, gear.step.medium.walk | - | - | yes |
| step.player.mud.SPRINT | step.mud.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.mud.SPRINT | step.mud.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.grass.CREEP | step.grass.creep, gear.step.medium.creep | - | - | yes |
| step.player.grass.CREEP | step.grass.creep, gear.step.medium.creep | - | - | yes |
| step.player.grass.WALK | step.grass.walk, gear.step.medium.walk | - | - | yes |
| step.player.grass.WALK | step.grass.walk, gear.step.medium.walk | - | - | yes |
| step.player.grass.SPRINT | step.grass.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.grass.SPRINT | step.grass.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.gravel.CREEP | step.gravel.creep, gear.step.medium.creep | - | - | yes |
| step.player.gravel.CREEP | step.gravel.creep, gear.step.medium.creep | - | - | yes |
| step.player.gravel.WALK | step.gravel.walk, gear.step.medium.walk | - | - | yes |
| step.player.gravel.WALK | step.gravel.walk, gear.step.medium.walk | - | - | yes |
| step.player.gravel.SPRINT | step.gravel.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.gravel.SPRINT | step.gravel.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.concrete.CREEP | step.concrete.creep, gear.step.medium.creep | - | - | yes |
| step.player.concrete.CREEP | step.concrete.creep, gear.step.medium.creep | - | - | yes |
| step.player.concrete.WALK | step.concrete.walk, gear.step.medium.walk | - | - | yes |
| step.player.concrete.WALK | step.concrete.walk, gear.step.medium.walk | - | - | yes |
| step.player.concrete.SPRINT | step.concrete.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.concrete.SPRINT | step.concrete.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.timber.CREEP | step.timber.creep, gear.step.medium.creep | - | - | yes |
| step.player.timber.CREEP | step.timber.creep, gear.step.medium.creep | - | - | yes |
| step.player.timber.WALK | step.timber.walk, gear.step.medium.walk | - | - | yes |
| step.player.timber.WALK | step.timber.walk, gear.step.medium.walk | - | - | yes |
| step.player.timber.SPRINT | step.timber.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.timber.SPRINT | step.timber.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.metal.CREEP | step.metal.creep, gear.step.medium.creep | - | - | yes |
| step.player.metal.CREEP | step.metal.creep, gear.step.medium.creep | - | - | yes |
| step.player.metal.WALK | step.metal.walk, gear.step.medium.walk | - | - | yes |
| step.player.metal.WALK | step.metal.walk, gear.step.medium.walk | - | - | yes |
| step.player.metal.SPRINT | step.metal.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.metal.SPRINT | step.metal.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.shallow_water.CREEP | step.shallow_water.creep, gear.step.medium.creep | - | - | yes |
| step.player.shallow_water.CREEP | step.shallow_water.creep, gear.step.medium.creep | - | - | yes |
| step.player.shallow_water.WALK | step.shallow_water.walk, gear.step.medium.walk | - | - | yes |
| step.player.shallow_water.WALK | step.shallow_water.walk, gear.step.medium.walk | - | - | yes |
| step.player.shallow_water.SPRINT | step.shallow_water.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.shallow_water.SPRINT | step.shallow_water.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.LIGHT.CREEP | step.concrete.creep, gear.step.light.creep | - | - | yes |
| step.player.LIGHT.CREEP | step.concrete.creep, gear.step.light.creep | - | - | yes |
| step.player.LIGHT.WALK | step.concrete.walk, gear.step.light.walk | - | - | yes |
| step.player.LIGHT.WALK | step.concrete.walk, gear.step.light.walk | - | - | yes |
| step.player.LIGHT.SPRINT | step.concrete.sprint, gear.step.light.sprint | - | - | yes |
| step.player.LIGHT.SPRINT | step.concrete.sprint, gear.step.light.sprint | - | - | yes |
| step.player.MEDIUM.CREEP | step.concrete.creep, gear.step.medium.creep | - | - | yes |
| step.player.MEDIUM.CREEP | step.concrete.creep, gear.step.medium.creep | - | - | yes |
| step.player.MEDIUM.WALK | step.concrete.walk, gear.step.medium.walk | - | - | yes |
| step.player.MEDIUM.WALK | step.concrete.walk, gear.step.medium.walk | - | - | yes |
| step.player.MEDIUM.SPRINT | step.concrete.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.MEDIUM.SPRINT | step.concrete.sprint, gear.step.medium.sprint | - | - | yes |
| step.player.HEAVY.CREEP | step.concrete.creep, gear.step.heavy.creep | - | - | yes |
| step.player.HEAVY.CREEP | step.concrete.creep, gear.step.heavy.creep | - | - | yes |
| step.player.HEAVY.WALK | step.concrete.walk, gear.step.heavy.walk | - | - | yes |
| step.player.HEAVY.WALK | step.concrete.walk, gear.step.heavy.walk | - | - | yes |
| step.player.HEAVY.SPRINT | step.concrete.sprint, gear.step.heavy.sprint | - | - | yes |
| step.player.HEAVY.SPRINT | step.concrete.sprint, gear.step.heavy.sprint | - | - | yes |
| step.enemy.behind4.mud | step.mud.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.mud | step.mud.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.grass | step.grass.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.grass | step.grass.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.gravel | step.gravel.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.gravel | step.gravel.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.concrete | step.concrete.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.concrete | step.concrete.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.timber | step.timber.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.timber | step.timber.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.metal | step.metal.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.metal | step.metal.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.shallow_water | step.shallow_water.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.behind4.shallow_water | step.shallow_water.walk, gear.step.medium.walk | 4.0 | 0.00 | yes |
| step.enemy.sprint.behind3 | step.gravel.sprint, gear.step.heavy.sprint | 3.0 | 0.00 | yes |
| step.enemy.creep.d6 | step.concrete.creep, gear.step.light.creep | 6.0 | 0.00 | yes |
| step.enemy.walk.d20 | step.concrete.walk, gear.step.light.walk | 20.0 | 1.00 | yes |
| step.enemy.walk.d40.outofrange | - | - | - | silent |
| step.enemy.insideWall.d8 | step.concrete.walk, gear.step.medium.walk | 6.0 | 1.00 | yes |
| door.timber.OPEN | door.open.timber | 4.0 | 1.00 | yes |
| door.timber.CLOSE | door.close.timber | 4.0 | 1.00 | yes |
| door.timber.UNLOCK | door.unlock.timber | 4.0 | 1.00 | yes |
| door.timber.RATTLE | door.rattle.timber | 4.0 | 1.00 | yes |
| door.steel.OPEN | door.open.metal | 2.2 | 0.00 | yes |
| door.steel.CLOSE | door.close.metal | 2.2 | 0.00 | yes |
| door.steel.UNLOCK | door.unlock.metal | 2.2 | 0.00 | yes |
| door.steel.RATTLE | door.rattle.metal | 2.2 | 0.00 | yes |
| door.timber.enemy.d12 | door.open.timber | 12.0 | 0.00 | yes |
| box.open.JACKET | box.open.jacket | 1.0 | 0.00 | yes |
| search.rustle.JACKET | search.rustle.cloth | - | - | yes |
| box.close.JACKET | box.close.jacket | 1.0 | 0.00 | yes |
| box.open.DUFFLE | box.open.duffle | 1.0 | 0.00 | yes |
| search.rustle.DUFFLE | search.rustle.cloth | - | - | yes |
| box.close.DUFFLE | box.close.duffle | 1.0 | 0.00 | yes |
| box.open.CRATE | box.open.crate | 1.0 | 0.00 | yes |
| search.rustle.CRATE | search.rustle.wood | - | - | yes |
| box.close.CRATE | box.close.crate | 1.0 | 0.00 | yes |
| box.open.WEAPON_BOX | box.open.weapon_box | 1.0 | 0.00 | yes |
| search.rustle.WEAPON_BOX | search.rustle.wood | - | - | yes |
| box.close.WEAPON_BOX | box.close.weapon_box | 1.0 | 0.00 | yes |
| box.open.MED_CASE | box.open.med_case | 1.0 | 0.00 | yes |
| search.rustle.MED_CASE | search.rustle.metal | - | - | yes |
| box.close.MED_CASE | box.close.med_case | 1.0 | 0.00 | yes |
| box.open.TOOLBOX | box.open.toolbox | 1.0 | 0.00 | yes |
| search.rustle.TOOLBOX | search.rustle.metal | - | - | yes |
| box.close.TOOLBOX | box.close.toolbox | 1.0 | 0.00 | yes |
| box.open.FILE_CABINET | box.open.file_cabinet | 1.0 | 0.00 | yes |
| search.rustle.FILE_CABINET | search.rustle.paper | - | - | yes |
| box.close.FILE_CABINET | box.close.file_cabinet | 1.0 | 0.00 | yes |
| box.open.PC | box.open.pc | 1.0 | 0.00 | yes |
| search.rustle.PC | search.rustle.paper | - | - | yes |
| box.close.PC | box.close.pc | 1.0 | 0.00 | yes |
| box.open.SAFE | box.open.safe | 1.0 | 0.00 | yes |
| search.rustle.SAFE | search.rustle.metal | - | - | yes |
| box.close.SAFE | box.close.safe | 1.0 | 0.00 | yes |
| box.open.LOOSE | - | - | - | silent |
| search.rustle.LOOSE | search.rustle.wood | - | - | yes |
| box.close.LOOSE | - | - | - | silent |
| box.open.GROUND | - | - | - | silent |
| search.rustle.GROUND | search.rustle.wood | - | - | yes |
| box.close.GROUND | - | - | - | silent |
| search.reveal.common | search.reveal.common | 1.0 | 0.00 | yes |
| search.reveal.uncommon | search.reveal.uncommon | 1.0 | 0.00 | yes |
| search.reveal.rare | search.reveal.rare | 1.0 | 0.00 | yes |
| search.reveal.key | search.reveal.key | 1.0 | 0.00 | yes |
| itemdropped.w_vk74 | item.drop.metal | 1.0 | 0.00 | yes |
| itemdropped.a_vest_soft | item.drop.plastic | 1.0 | 0.00 | yes |
| itemdropped.f_canned | item.drop.metal | 1.0 | 0.00 | yes |
| itemdropped.m_bandage | item.drop.plastic | 1.0 | 0.00 | yes |
| itemdropped.v_cigs | item.drop.paper | 1.0 | 0.00 | yes |
| itemdropped.v_lamp | item.drop.glass | 1.0 | 0.00 | yes |
| itemdropped.a_556 | item.drop.plastic | 1.0 | 0.00 | yes |
| itemdropped.v_sextant | item.drop.wood | 1.0 | 0.00 | yes |
| itemdropped.v_intel | item.drop.paper | 1.0 | 0.00 | yes |
| itemdropped.v_eelskins | item.drop.cloth | 1.0 | 0.00 | yes |
| heal.start.m_bandage | med.bandage.loop | - | - | yes |
| heal.done.m_bandage | med.bandage.done | - | - | yes |
| heal.start.m_kit | med.kit.loop | - | - | yes |
| heal.done.m_kit | med.kit.done | - | - | yes |
| heal.start.m_surgery | med.surgery.loop | - | - | yes |
| heal.done.m_surgery | med.surgery.done | - | - | yes |
| heal.cancelled.start | med.kit.loop | - | - | yes |
| heal.cancelled | med.cancel | - | - | yes |
| heal.bot.start.d8 | med.bandage.loop | - | - | yes |
| heal.bot.end.d8 | med.bandage.done | - | - | yes |
| power.on | sluice.wheel.turn, sluice.wheel.done, power.on | 1.0 | 0.00 | yes |
| sluice.open | sluice.wheel.turn, sluice.open | 1.0 | 0.00 | yes |
| bell.d25 | bell.hand | 25.0 | - | yes |
| bell.d95 | bell.hand.far | 95.0 | - | yes |
| extract.started | ui.loop.extract | - | - | yes |
| extract.aborted | - | - | - | silent |
| extract.started.again | ui.loop.extract | - | - | yes |
| extract.finished.SURVIVED | raid.extract.done, music.extract | - | - | yes |
| music.death | music.death | - | - | yes |

377 injected events, 366 made sound, 11 did not
280 cues started, 45 never: bed.int.stairwell, bed.int.timber, bed.machine.hum_power, bed.machine.lamp_hiss, bed.rain.concrete, bed.rain.drip, bed.rain.grass, bed.rain.mud, bed.rain.roof_bitumen, bed.rain.roof_timber, bed.rain.roof_tin, bed.rain.timber, bed.rain.water, bed.wind.fret, gear.strap, item.drop.ammo, item.pick.ammo, item.pick.cloth, item.pick.glass, item.pick.metal, item.pick.paper, item.pick.plastic, item.pick.wood, music.hideout, music.last3.base, music.last3.pulse, music.title, prop.rope.creak, prop.rope.slap, ripple.far, ripple.near, ui.buy, ui.cloth.swipe, ui.deny, ui.latch.off, ui.latch.on, ui.loop.progress, ui.plate.arrive, ui.plate.leave, ui.sell, ui.stamp.dead, ui.stamp.deploy, ui.stamp.extract, ui.tag, ui.tick

## Silent on purpose

| Step | Why |
|---|---|
| `bark.wader.SPOTTED.d50.outofrange`, `step.enemy.walk.d40.outofrange` | Beyond the range a bark (about 35 tiles) or a footstep (28) can be heard. |
| `bark.keeper.RELOADING`, `bark.keeper.GIVE_UP` | The Lockkeeper has no word for either (his voices are spotted, hurt, laugh, death). |
| `stamina.out.player` | The player's own gasp is the breath loop (`voice.breath.*`), which starts by itself when stamina is low; a second sound on top would double it. A bot running out of breath does bark. |
| `giveup` | `Fx.GiveUp` always comes with an `ItemDropped` for the gun and a `GIVE_UP` bark, which are the sounds. |
| `box.open.LOOSE`, `box.close.LOOSE`, `box.open.GROUND`, `box.close.GROUND` | A heap on the floor has no lid. |
| `extract.aborted` | It only stops the countdown loop (`ui.loop.extract`). |

## Not seen on the phone

Everything else in `cues.json` was seen starting on the phone at least once (312 of 325 cues across the drills, the weather drill, the natural raid and the menu probes). The rest:

- `item.pick.*` and `item.drop.*` for metal, paper, plastic, glass, wood and ammo, and `gear.strap`: the debug `UI` broadcast asked for them 25 s after launch and the emulator had not decoded them yet (`skip ... not decoded yet`); cloth was decoded by then and played. The loot panel itself was not driven by touch.
- `bed.machine.lamp_hiss`, `ripple.far`: seen in the first weather run, not in the second (they depend on a lamp near the player and on a random roll).
- `bed.int.stairwell`: Brackwater has no room the place classifier calls a stairwell (the weather drill says `NOT_ON_THIS_MAP`).
- `music.last3.base`, `music.last3.pulse`: not played; they are the sources of `music.last3`.

All of these are started by the JVM drill (`SoundCoverageTest`) except the stairwell and the two layers, which are allowlisted there for the same reasons.

## Menus

The menu probe (`adb shell am broadcast -a com.blarkov.audio.UI`, and real taps on Settings) showed `ui.tick`, `ui.plate.arrive`, `ui.plate.leave`, `ui.cloth.swipe`, `ui.latch.on/off`, `ui.deny`, `ui.buy`, `ui.sell`, `ui.tag`, `ui.stamp.deploy/extract/dead` and `ui.loop.progress` starting on the `ui` bus with their vibrations (tick 6 ms, thunk 18 ms, scaled by the Vibration setting; a second pulse inside the first is dropped on purpose). Until this check the menus made no sound and no vibration at all: `MenuHost` had its own `ProvideFeedback` that replaced the audio one with empty hooks.

## Weather and rooms

`--es sounddrill weather` stands the player in every mood and every kind of room, and on rain-soaked grass, mud, water, gravel and timber. What started under each step (the bots of the live raid shoot and walk in the background, so footsteps and shots are in the lists too):

| Step | Beds, ambience and props that started (a bed that is already running is not started again, so each row lists only what began there) |
|---|---|
| weather.begin | - |
| weather.mood.LOW_TIDE | ani.gull.wings |
| weather.mood.EBB_RAIN | bed.rain.concrete, ani.gull.wings |
| weather.mood.FRET | bed.wind.fret |
| weather.mood.LAST_LIGHT | bed.wind.open, prop.chain.sway |
| weather.mood.DEAD_WATER | ani.gull.call |
| weather.rooms.begin | bed.rain.concrete |
| weather.place.ESTUARY | bed.rain.timber, ani.gull.wings |
| weather.place.STREET | bed.wind.street, prop.chain.rattle |
| weather.place.BRICK | bed.water.drain, bed.wind.indoor, bed.rain.roof_bitumen, bed.rain.drip, bed.int.brick |
| weather.place.TIN | bed.rain.roof_tin, bed.int.tin |
| weather.place.TIMBER | bed.water.piles, bed.water.lap, bed.rain.roof_timber, bed.int.timber |
| weather.place.STAIRWELL | - |
| weather.place.STAIRWELL.NOT_ON_THIS_MAP | - |
| weather.rain.GRASS | bed.wind.street, bed.water.drain, bed.rain.grass, prop.chain.sway |
| weather.rain.MUD | bed.wind.open, bed.rain.mud, ani.gull.wings |
| weather.rain.SHALLOW_WATER | bed.water.piles, bed.water.lap, bed.rain.water, ani.gull.wings |
| weather.rain.GRAVEL | bed.rain.concrete, prop.rope.creak |
| weather.rain.TIMBER | bed.wind.street, bed.rain.timber, ani.gull.call |
| weather.pumphouse.power | bed.water.piles, bed.water.lap, bed.wind.indoor, bed.rain.roof_tin, bed.rain.drip, bed.int.tin, bed.machine.hum_power |
| weather.dead_water | bed.wind.open, bed.water.drain, ripple.near, ani.gull.wings |
| weather.restore | prop.chain.sway |
| last | - |
| end | - |

## Natural raid

An automatic raid in god mode ran for about five minutes of wall time on the phone: 1073 sounds started, 203 shots, 774 footsteps, 76 barks, hurt, heal, doors, an extraction. Most voices at once 31 of 40, one voice stolen. Events with no sound were out of range (barks past 35 tiles, doors and heals far away) or the player's hurt with a damage of 0 (god mode).

