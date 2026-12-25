package com.blarkov.game

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import com.blarkov.game.raid.KillerInfo
import com.blarkov.game.raid.RaidSession
import com.blarkov.game.raid.TaskProbe
import com.blarkov.game.core.TaskChange
import com.blarkov.game.ui.ResultData
import com.blarkov.game.ui.ResultScreen
import com.blarkov.game.ui.ResultText

/** Top-level screens. */
sealed class Screen {
    object Menu : Screen()
    class Raid(val session: RaidSession) : Screen()
    class PostRaid(val data: ResultData, val firstLoss: Boolean) : Screen()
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
    /** Counts returns from the background; the menu music is started again on each. */
    private var resumed by mutableIntStateOf(0)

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
            // The title theme on the title, the hideout theme everywhere else in the menus. Coming back from the background the
            // engine has stopped the track, so a new `resumed` count starts it again.
            val track = if (shown is Screen.Menu) (if (router.base == Dest.Title) "music.title" else "music.hideout") else null
            LaunchedEffect(track, resumed) {
                track?.let { name -> audio.cues.find(name)?.let { audio.playMusic(it, true, 1.5f) } }
            }
            // The settings screen is the one place these are set; the audio engine and the renderer keep their own copies.
            val settings = game.settings
            LaunchedEffect(settings) {
                if (!persist) return@LaunchedEffect
                audio.settings.effects = settings.level(settings.sound)
                audio.settings.music = settings.level(settings.music)
                audio.settings.vibration = settings.level(settings.vibration)
                RenderConfig.shake = settings.level(settings.shake)
                getSharedPreferences(RenderConfig.SETTINGS, MODE_PRIVATE).edit().putFloat(RenderConfig.SHAKE_KEY, RenderConfig.shake).apply()
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE0B050), background = Color.Black)) {
              ProvideFeedback(ui.feedback()) {
                when (val s = screen) {
                    Screen.Menu -> MenuHost(game, router, onRaid = { deploy() }, onExit = { finish() })
                    is Screen.Raid -> RaidScreen(s.session, game)
                    is Screen.PostRaid -> ResultScreen(s.data, game.lastMood, s.firstLoss) { router.reset(Dest.Hideout); screen = Screen.Menu }
                }
              }
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        resumed++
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
            SceneName.RESULT -> screen = Screen.PostRaid(sampleResult(intent.getStringExtra("result")), firstLoss = intent.getStringExtra("result") in setOf("lost", "left"))
            else -> if (scene.scene.inRaid) deploy(scene)
        }
    }
    /** A made-up result for the result scene: `--es result got|early|lost|left` (default got). */
    private fun sampleResult(kind: String?): ResultData {
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        player.equipment.moveAllFrom(profile.loadout)
        // The first things in the bags were found in the raid: they carry a seal.
        player.equipment.allStacks().filter { it.def.maxStack == 1 && it.def.weapon == null }.take(4).forEach { it.foundInRaid = true }
        val tasks = listOf(
            TaskChange("stock_take", "Stock take", "Search crates", 3, 4, 6, false),
            TaskChange("first_blood", "Thin the herd", "Kill wanderers", 1, 2, 2, true),
        )
        val before = profile.xp
        val xp = 640
        val status = when (kind) { "early" -> RaidStatus.RUN_THROUGH; "lost" -> RaidStatus.KIA; "left" -> RaidStatus.MIA; else -> RaidStatus.SURVIVED }
        val lostStacks = player.equipment.allStacks().filter { s -> player.equipment.secure.items.none { it.stack === s } }
        val result = RaidResult(
            status, 18 * 60 + 40, xp, listOf("Grisha (Wader) (Thorax)"), if (status == RaidStatus.KIA) "Boar" else null, if (status == RaidStatus.KIA) "Head" else null,
            player, 54_000, taskChanges = tasks, exitName = "Storm Drain",
            killer = if (status == RaidStatus.KIA) KillerInfo("Boar", "harrier", 14.2f, 0f, "Head") else null,
            timedOut = status == RaidStatus.MIA,
        )
        val home = ResultText.home(player.equipment)
        val lost = if (status == RaidStatus.KIA || status == RaidStatus.MIA) ResultText.items(lostStacks) else emptyList()
        val shown = if (lost.isEmpty()) result else result.copy(lostValue = lost.sumOf { it.value }, lockboxValue = home.filter { it.lockbox }.sumOf { it.value })
        return ResultData(shown, home, lost, before, before + xp)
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
        val session = RaidSession(map, player, ::saveLostRaid, world, if (scene == null) TaskProbe.of(profile) else null, onEnd, hints = profile.hints)
        screen = Screen.Raid(session)
    }

    private fun onRaidEnd(result: RaidResult) {
        // What came home is read before the profile takes it: applying the raid moves the stacks away.
        val home = ResultText.home(result.survivor.equipment)
        val lost = ResultText.items(result.lost)
        val xpBefore = profile.xp
        val changes = profile.applyRaid(result.survivor.equipment, result.status, result.xp, result.log)
        val returned = profile.gearReturned
        profile.gearReturned = false
        game.raidEnded()
        game.changed()
        val alive = result.status == RaidStatus.SURVIVED || result.status == RaidStatus.RUN_THROUGH
        screen = Screen.PostRaid(ResultData(result.copy(taskChanges = changes, gearReturned = returned), home, lost, xpBefore, profile.xp), firstLoss = returned)
    }
}
