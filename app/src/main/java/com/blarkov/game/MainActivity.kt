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
import com.blarkov.game.core.Placed
import com.blarkov.game.core.Profile
import com.blarkov.game.core.ProfileCodec
import com.blarkov.game.ui.BaseScreen
import android.util.Log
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
    private lateinit var profile: Profile

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        profile = loadProfile()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE0B050), background = Color.Black)) {
                when (val s = screen) {
                    Screen.Menu -> BaseScreen(profile, onChanged = ::saveProfile, onDeploy = ::deploy)
                    is Screen.Raid -> {
                        BackHandler { /* swallow back in raid so a stray swipe doesn't quit */ }
                        RaidScreen(s.session)
                    }
                    is Screen.PostRaid -> PostRaidScreen(s.result) { screen = Screen.Menu }
                }
            }
        }
    }

    private fun prefs() = getSharedPreferences("blarkov", MODE_PRIVATE)

    private fun loadProfile(): Profile {
        val text = prefs().getString("profile", null) ?: return Profile.fresh()
        return try {
            ProfileCodec.decode(text) ?: Profile.fresh()
        } catch (e: Exception) {
            // A broken save must not brick the game: keep a copy and start fresh.
            Log.e("Blarkov", "save unreadable, starting fresh", e)
            prefs().edit().putString("profile_broken", text).apply()
            Profile.fresh()
        }
    }

    private fun saveProfile() {
        prefs().edit().putString("profile", ProfileCodec.encode(profile)).apply()
    }

    /**
     * Save as if the raid were lost (gear gone, [secure] kept), in case the app is killed mid-raid.
     * Called on the game thread during a raid; the UI thread leaves [profile] alone until the raid ends.
     */
    private fun saveLostRaid(secure: List<Placed>) {
        secure.forEach { profile.loadout.secure.placeAt(it.stack, it.x, it.y) }
        profile.raids++; profile.deaths++
        saveProfile()
        profile.raids--; profile.deaths--
        profile.loadout.secure.clear()
    }

    private fun deploy() {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        val secure = profile.loadout.secure.items.toList()
        player.equipment.moveAllFrom(profile.loadout)
        player.activeSlot = if (player.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        saveLostRaid(secure)
        val session = RaidSession(map, player, onSecureChanged = ::saveLostRaid) { result ->
            // Called on the game thread; hop to the UI thread.
            runOnUiThread { onRaidEnd(result) }
        }
        screen = Screen.Raid(session)
    }

    private fun onRaidEnd(result: RaidResult) {
        val alive = result.status == RaidStatus.SURVIVED || result.status == RaidStatus.RUN_THROUGH
        profile.applyRaid(result.survivor.equipment, alive, result.xp, result.kills.size)
        saveProfile()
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
        if (r.status == RaidStatus.SURVIVED) Text("You made it out with ${r.lootValue / 1000}k RUB of new loot. Cash goes to your balance; gear stays on your loadout.", color = Dim, fontSize = 13.sp)
        Text("Kills: ${if (r.kills.isEmpty()) "none" else r.kills.joinToString()}", color = Tan, fontSize = 13.sp)
        BigButton("CONTINUE", onContinue)
    }
}
