package com.blarkov.game

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.blarkov.game.audio.AudioEngine
import com.blarkov.game.audio.UiSounds
import com.blarkov.game.ui.theme.ProvideFeedback
import com.blarkov.game.core.Actor
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.DebugScene
import com.blarkov.game.core.DebugSetup
import com.blarkov.game.core.SceneName
import com.blarkov.game.render.RenderConfig
import com.blarkov.game.core.Words
import com.blarkov.game.core.Faction
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Placed
import com.blarkov.game.core.Profile
import com.blarkov.game.core.ProfileCodec
import com.blarkov.game.core.Spawner
import com.blarkov.game.core.Station
import com.blarkov.game.ui.Dest
import com.blarkov.game.ui.GameState
import com.blarkov.game.ui.MenuHost
import com.blarkov.game.ui.Router
import com.blarkov.game.ui.SampleProfile
import com.blarkov.game.ui.TraderTab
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
    private lateinit var game: GameState
    private lateinit var router: Router
    private val profile: Profile get() = game.profile
    /** False for debug launches: they run on a throwaway profile and never touch the real save. */
    private var persist = true
    private var debugScene: DebugScene? = null
    private var titlePlayed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        debugScene = readDebugScene()
        persist = debugScene == null
        val scene = debugScene
        val start = when {
            scene == null -> loadProfile()
            scene.scene.inRaid -> Profile.fresh()
            else -> SampleProfile.build(map, scene.seed)
        }
        game = GameState(start, map, persist, prefs()) { p -> if (persist) prefs().edit().putString("profile", ProfileCodec.encode(p)).apply() }
        router = Router(Dest.Title)
        scene?.let(::openDebugScene)
        setContent {
            val audio = remember { AudioEngine.get(applicationContext) }
            val ui = remember { UiSounds(audio, audio.cues) }
            val shown = screen
            // the title theme once per launch, the hideout theme every time the menu comes back
            LaunchedEffect(shown is Screen.Menu) {
                if (shown is Screen.Menu) audio.cues.find(if (titlePlayed) "music.hideout" else "music.title")?.let { audio.playMusic(it, true, 1.5f) }
                if (shown is Screen.Menu) titlePlayed = true
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE0B050), background = Color.Black)) {
              ProvideFeedback(ui.feedback()) {
                when (val s = screen) {
                    Screen.Menu -> MenuHost(game, router, onRaid = { deploy() }, onExit = { finish() })
                    is Screen.Raid -> {
                        BackHandler { /* swallow back in raid so a stray swipe doesn't quit */ }
                        RaidScreen(s.session)
                    }
                    is Screen.PostRaid -> PostRaidScreen(s.result) { router.reset(Dest.Hideout); screen = Screen.Menu }
                }
              }
            }
        }
    }

    private fun prefs() = getSharedPreferences("blarkov", MODE_PRIVATE)

    /** Debug launches (`--es scene raid ...`) are honoured only by debuggable builds, so a release build ignores them. */
    private fun readDebugScene(): DebugScene? {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
        val extras = intent.extras ?: return null
        return try {
            DebugScene.parse(extras.keySet().associateWith { extras.get(it) })?.also { Log.i("Blarkov", "debug scene: $it") }
        } catch (e: IllegalArgumentException) {
            Log.e("Blarkov", "bad debug launch, opening normally: ${e.message}")
            null
        }
    }

    /** Menu scenes open their screen over a full sample profile; raid scenes build a staged raid; result shows a sample result. */
    private fun openDebugScene(scene: DebugScene) {
        RenderConfig.renderScale = scene.rscale
        RenderConfig.perf = scene.perf
        when (scene.scene) {
            SceneName.TITLE -> router.reset(Dest.Title)
            SceneName.HIDEOUT -> router.reset(Dest.Hideout)
            SceneName.STASH -> router.reset(Dest.Hideout, Dest.Stash)
            SceneName.TRADERS -> router.reset(Dest.Hideout, Dest.Trader("gravik"))
            SceneName.TASKS -> router.reset(Dest.Hideout, Dest.Trader("gravik", TraderTab.TASKS))
            SceneName.DEPLOY -> router.reset(Dest.Hideout, Dest.Stash, Dest.Deploy)
            SceneName.SETTINGS -> router.reset(Dest.Hideout, Dest.Settings)
            SceneName.CHART -> router.reset(Dest.Hideout, Dest.Chart)
            SceneName.RESULT -> screen = Screen.PostRaid(sampleResult())
            else -> if (scene.scene.inRaid) deploy(scene)
        }
    }
    private fun sampleResult(): RaidResult {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(profile.loadout)
        return RaidResult(RaidStatus.SURVIVED, 8 * 60 + 14, 640, listOf("Grisha (Wader) (Thorax)"), null, null, player, 54_000)
    }

    private fun loadProfile(): Profile {
        val text = prefs().getString("profile", null) ?: return Profile.fresh()
        val decoded = try { ProfileCodec.decode(text) } catch (e: Exception) { Log.e("Blarkov", "save unreadable", e); null }
        if (decoded != null) return decoded
        // A broken or unknown-format save must not brick the game: keep a copy and start fresh.
        prefs().edit().putString("profile_broken", text).apply()
        return Profile.fresh()
    }

    /**
     * Save as if the raid were lost (gear gone, [secure] kept), in case the app is killed mid-raid.
     * Called on the game thread during a raid; the UI thread leaves [profile] alone until the raid ends.
     */
    private fun saveLostRaid(secure: List<Placed>) {
        if (!persist) return
        prefs().edit().putString("profile", ProfileCodec.encodeLostRaid(profile, secure)).apply()
    }

    private fun deploy(scene: DebugScene? = null) {
        // A second tap on "Go in" while the first raid is starting must not start another.
        if (screen is Screen.Raid) return
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        val secure = profile.loadout.secure.items.toList()
        player.equipment.moveAllFrom(profile.loadout)
        profile.rememberFirstRaidGear(player.equipment)
        player.activeSlot = if (player.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        saveLostRaid(secure)
        // The raid is the one the radio described; the forecast and the meal are spent on it.
        val forecast = profile.nextForecast(map)
        if (scene == null) game.raidStarted(forecast.mood)
        profile.forecast = null
        player.staminaMax += profile.takeMeal()
        player.stamina = player.staminaMax
        val world = scene?.let { DebugSetup.raidWorld(it, map, player) } ?: Spawner.newRaid(map, player, forecast = forecast)
        val onEnd: (RaidResult) -> Unit = { result ->
            // Called on the game thread; hop to the UI thread.
            runOnUiThread { onRaidEnd(result) }
        }
        val session = RaidSession(map, player, ::saveLostRaid, world, onEnd, hints = profile.hints)
        screen = Screen.Raid(session)
    }

    private fun onRaidEnd(result: RaidResult) {
        val changes = profile.applyRaid(result.survivor.equipment, result.status, result.xp, result.log)
        val returned = profile.gearReturned
        profile.gearReturned = false
        game.raidEnded()
        game.changed()
        screen = Screen.PostRaid(result.copy(taskChanges = changes, gearReturned = returned))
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
        RaidStatus.SURVIVED -> r.status.label.uppercase() to Color(0xFF60C070)
        RaidStatus.RUN_THROUGH -> r.status.label.uppercase() to Amber
        RaidStatus.KIA -> r.status.label.uppercase() to Color(0xFFD04040)
        RaidStatus.MIA -> r.status.label.uppercase() to Color(0xFFD04040)
        RaidStatus.IN_PROGRESS -> "RAID OVER" to Tan
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF0C0C0A)).padding(28.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = color, fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
        Text("Time in raid ${r.seconds / 60}:${"%02d".format(r.seconds % 60)}    XP +${r.xp}", color = Tan, fontSize = 15.sp)
        if (r.status == RaidStatus.KIA) Text("Killed by ${r.killedBy ?: "unknown"}${r.killedPart?.let { " ($it)" } ?: ""}. Your gear is gone; the lockbox comes home.", color = Dim, fontSize = 13.sp)
        if (r.gearReturned) Text(Words.GEAR_RETURNED, color = Amber, fontSize = 13.sp)
        if (r.status == RaidStatus.MIA) Text("You didn't reach an exit in time. Your gear is gone; the lockbox comes home.", color = Dim, fontSize = 13.sp)
        if (r.status == RaidStatus.RUN_THROUGH) Text("Out quickly with little XP. You keep your gear.", color = Dim, fontSize = 13.sp)
        if (r.status == RaidStatus.SURVIVED) Text("You got out with ${Words.marksShort(r.lootValue)} of new loot. Cash goes to your balance; gear stays on your loadout.", color = Dim, fontSize = 13.sp)
        Text("Kills: ${if (r.kills.isEmpty()) "none" else r.kills.joinToString()}", color = Tan, fontSize = 13.sp)
        BigButton("CONTINUE", onContinue)
    }
}
