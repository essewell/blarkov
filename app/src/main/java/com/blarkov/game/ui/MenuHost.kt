package com.blarkov.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.blarkov.game.ui.theme.LocalNotices

/** Every menu screen and what sits over it, one at a time (docs/SCREENS.md 4). The raid and the result are drawn by the activity. */
@Composable
fun MenuHost(game: GameState, router: Router, onRaid: () -> Unit, onExit: () -> Unit) {
    game.rev
    CompositionLocalProvider(LocalNotices provides game.notices) {
        // the sounds and the vibration come from MainActivity's ProvideFeedback; a second one here would replace them with nothing
        run {
            BackHandler { if (!router.back()) onExit() }
            val overlay = router.overlay
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                key(router.base) {
                    FadeIn {
                        when (val d = router.base) {
                            Dest.Title -> TitleScreen(
                                game,
                                onPlay = { if (game.profile.raids == 0) router.push(Dest.Intro) else router.push(Dest.Hideout) },
                                onSettings = { router.push(Dest.Settings) },
                                onCredits = { router.push(Dest.Credits) },
                            )
                            Dest.Intro -> IntroScreen(onGo = { game.takeFirstTask(); onRaid() })
                            Dest.Hideout -> HideoutScreen(
                                game, (overlay as? Dest.StationSheet)?.station, go = router::push,
                                onDeploy = { router.push(Dest.Deploy) }, closeSheet = { router.back() },
                            )
                            Dest.Stash -> StashScreen(game, onBack = { router.back() }, onGo = { router.push(Dest.Deploy) })
                            Dest.Deploy -> DeployScreen(
                                game, if (router.before == Dest.Stash) "Back to the stash" else "Back to the cottage",
                                onBack = { router.back() }, onStash = { if (router.before == Dest.Stash) router.back() else router.push(Dest.Stash) },
                                onTraders = { router.push(Dest.Trader("gravik")) }, onGo = onRaid,
                            )
                            is Dest.Trader -> TraderScreen(
                                game, d.id, d.tab, setTab = { router.replace(d.copy(tab = it)) },
                                switchTo = { router.replace(Dest.Trader(it, d.tab)) }, onBack = { router.back() },
                            )
                            else -> Unit
                        }
                    }
                }
                when (overlay) {
                    Dest.Settings -> SettingsPlate(game, onClose = { router.back() }, onStartOver = { game.startOver(); router.reset(Dest.Title) })
                    Dest.Credits -> CreditsSheet { router.back() }
                    Dest.Chart -> ChartScreen(game) { router.back() }
                    else -> Unit
                }
            }
        }
    }
}
