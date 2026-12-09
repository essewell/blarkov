package com.blarkov.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.Faction
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Equipment
import com.blarkov.game.core.starterEquipment
import com.blarkov.game.core.RaidStatus
import com.blarkov.game.core.Slot
import com.blarkov.game.raid.RaidResult
import com.blarkov.game.raid.RaidScreen
import com.blarkov.game.raid.RaidSession

/** Top-level screens. */
sealed class Screen {
    object Menu : Screen()
    class Raid(val session: RaidSession) : Screen()
    class PostRaid(val result: RaidResult) : Screen()
}

class MainActivity : ComponentActivity() {
    private val map: GameMap by lazy { Brackwater.build() }
    private var screen by mutableStateOf<Screen>(Screen.Menu)
    /** Gear carried into the next raid. Kept between raids if you survive. */
    private var kit: Equipment = starterEquipment()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE0B050), background = Color.Black)) {
                when (val s = screen) {
                    Screen.Menu -> MenuScreen(kit, onDeploy = ::deploy)
                    is Screen.Raid -> {
                        BackHandler { /* swallow back in raid: use the menu button to leave */ }
                        RaidScreen(s.session)
                    }
                    is Screen.PostRaid -> PostRaidScreen(s.result) { screen = Screen.Menu }
                }
            }
        }
    }

    private fun deploy() {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(kit)
        player.activeSlot = if (player.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        val session = RaidSession(map, player) { result ->
            // Called on the game thread; hop to the UI thread.
            runOnUiThread { onRaidEnd(result) }
        }
        screen = Screen.Raid(session)
    }

    private fun onRaidEnd(result: RaidResult) {
        val e = result.survivor.equipment
        val alive = result.status == RaidStatus.SURVIVED || result.status == RaidStatus.RUN_THROUGH
        // Until the stash and traders arrive, a death re-issues the starter kit (plus your secure container).
        kit = if (alive) Equipment().also { it.moveAllFrom(e) }
        else starterEquipment().also { k -> e.secure.items.forEach { k.secure.add(it.stack) } }
        screen = Screen.PostRaid(result)
    }
}

private val Amber = Color(0xFFE0B050)
private val Tan = Color(0xFFD8CCA8)
private val Dim = Color(0xFF8A8270)

@Composable
private fun BigButton(label: String, onTap: () -> Unit) {
    Box(
        Modifier.background(Color(0xFF3A3020), RoundedCornerShape(8.dp)).clickable(onClick = onTap).padding(horizontal = 28.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Amber, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp) }
}

@Composable
fun MenuScreen(kit: Equipment, onDeploy: () -> Unit) {
    Row(Modifier.fillMaxSize().background(Color(0xFF0C0C0A)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("BLARKOV", color = Amber, fontSize = 44.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 6.sp)
            Text("Location: Brackwater", color = Tan, fontSize = 16.sp)
            Text(
                "A river splits the town. Cross at the road bridge, the footbridge or the rail bridge. " +
                    "Dorms hold locked rooms, the warehouses have an office, the gas station has a back room. " +
                    "Five exits: Old Checkpoint and Crane Gap are always open, the Culvert sometimes, " +
                    "Rail Yard Gate needs the power station switched on, and the Smuggler's Boat takes 7,000 RUB.",
                color = Dim, fontSize = 13.sp,
            )
            BigButton("DEPLOY", onDeploy)
            Text(
                "Controls: left stick moves, right stick aims (push it to the edge to fire). " +
                    "FIRE on the left lets you shoot while moving. Search containers and bodies with the green button, " +
                    "BAG opens your inventory. Die and you lose your gear except the secure container.",
                color = Dim, fontSize = 12.sp,
            )
        }
        Column(Modifier.width(260.dp).verticalScroll(rememberScrollState())) {
            Text("YOUR KIT", color = Tan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            for (s in kit.allStacks()) Text("${s.def.name}${if (s.count > 1) " x${s.count}" else ""}", color = Dim, fontSize = 12.sp)
            Text("Value ${kit.totalValue() / 1000}k RUB", color = Amber, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun PostRaidScreen(r: RaidResult, onContinue: () -> Unit) {
    val (title, color) = when (r.status) {
        RaidStatus.SURVIVED -> "SURVIVED" to Color(0xFF60C070)
        RaidStatus.RUN_THROUGH -> "RUN THROUGH" to Amber
        RaidStatus.KIA -> "KILLED IN ACTION" to Color(0xFFD04040)
        RaidStatus.MIA -> "MISSING IN ACTION" to Color(0xFFD04040)
        RaidStatus.IN_PROGRESS -> "RAID OVER" to Tan
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF0C0C0A)).padding(28.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = color, fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
        Text("Time in raid ${r.seconds / 60}:${"%02d".format(r.seconds % 60)}    XP +${r.xp}", color = Tan, fontSize = 15.sp)
        if (r.status == RaidStatus.KIA) Text("Killed by ${r.killedBy ?: "unknown"}${r.killedPart?.let { " ($it)" } ?: ""}. Your gear is lost; the secure container comes home.", color = Dim, fontSize = 13.sp)
        if (r.status == RaidStatus.MIA) Text("You didn't reach an exit in time. Your gear is lost; the secure container comes home.", color = Dim, fontSize = 13.sp)
        if (r.status == RaidStatus.RUN_THROUGH) Text("Out quickly with little XP: a run through. You keep your gear.", color = Dim, fontSize = 13.sp)
        if (r.status == RaidStatus.SURVIVED) Text("You made it out with ${r.lootValue / 1000}k RUB of new loot.", color = Dim, fontSize = 13.sp)
        Text("Kills: ${if (r.kills.isEmpty()) "none" else r.kills.joinToString()}", color = Tan, fontSize = 13.sp)
        BigButton("CONTINUE", onContinue)
    }
}
