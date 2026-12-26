package com.blarkov.game.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.Words
import com.blarkov.game.ui.SafeFrame
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives

/** What leaving the raid says it costs, in the words of the pause plate. Pure so it can be tested. */
internal fun leaveWords(atRisk: Int): String =
    if (atRisk > 0) "Leave now and everything you carry stays here, ${Words.marks(atRisk)} of it. The lockbox comes home."
    else "Leave now and everything you carry stays here. The lockbox comes home."

/** The clock and what is at stake, under "Paused": a player stopping to think wants both. */
internal fun pausedLine(hud: HudState): String =
    HudRules.clock(hud.timeLeft) + " of the tide left" + if (hud.atRisk > 0) ", " + Words.marks(hud.atRisk) + " at risk" else ""

/** The raid stands still behind it (docs/SCREENS.md 14): one enamel plate on the left, the raid visible on the right. */
@Composable
fun PausePlate(hud: HudState, onGo: () -> Unit, onSettings: () -> Unit, onLeave: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (asking) asking = false else onGo() }) {
        SafeFrame {
            Plate(
                Modifier.align(Alignment.CenterStart).width(420.dp).arrives().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paused", style = Type.Heading)
                    Text(hud.area, style = Type.Note)
                    Text(pausedLine(hud), style = Type.Label)
                    Spacer(Modifier.height(8.dp))
                    // Asked to leave, the plate has one yellow key: "Stay". "Go on" and "Settings" would be a second way to say the same.
                    if (!asking) {
                        EnamelButton("Go on", onGo, Modifier.fillMaxWidth().height(56.dp), primary = true)
                        EnamelButton("Settings", onSettings, Modifier.fillMaxWidth().height(56.dp), texture = Tex.Steel, glyph = "settings")
                    }
                    Spacer(Modifier.height(16.dp))
                    if (!asking) EnamelButton("Leave the raid", { asking = true }, Modifier.fillMaxWidth().height(56.dp), texture = Tex.Oxide, glyph = "warning")
                    else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(leaveWords(hud.atRisk), style = Type.Body)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EnamelButton("Stay", { asking = false }, Modifier.weight(1f).height(56.dp), primary = true)
                            EnamelButton("Leave it all", onLeave, Modifier.weight(1f).height(56.dp), texture = Tex.Oxide)
                        }
                    }
                }
            }
        }
    }
}
