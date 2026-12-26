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
import com.blarkov.game.core.Autopilot
import com.blarkov.game.core.Brackwater
import com.blarkov.game.core.DebugScene
import com.blarkov.game.core.DebugSetup
import com.blarkov.game.core.SceneName
import com.blarkov.game.render.RenderConfig
import com.blarkov.game.core.Faction
import com.blarkov.game.core.GameMap
import com.blarkov.game.core.Profile
import com.blarkov.game.core.ProfileCodec
import com.blarkov.game.core.RaidCheckpoint
import com.blarkov.game.core.RunWatch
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
import kotlin.random.Random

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
            intent.getStringExtra("profile") == "empty" -> SampleProfile.empty(map, scene.seed)
            intent.getStringExtra("profile") == "fresh" -> SampleProfile.fresh(map, scene.seed)
            else -> SampleProfile.build(map, scene.seed)
        }
        game = GameState(start, map, persist, prefs()) { p -> if (persist) prefs().edit().putString("profile", ProfileCodec.encode(p)).apply() }
        if (persist) tellSave("loaded")
        // Debug scenes only (nothing is saved): --ez left true, --ei hud 2 (0 small, 1 normal, 2 large).
        if (scene != null) game.update(game.settings.copy(leftHanded = intent.getBooleanExtra("left", false), hudSize = intent.getIntExtra("hud", 1)))
        router = Router(Dest.Title)
        scene?.let(::openDebugScene)
        setContent {
            val audio = remember { AudioEngine.get(applicationContext) }
            val ui = remember { UiSounds(audio, audio.cues, audio.haptics) }
            val shown = screen
            // The title theme on the title, the hideout theme everywhere else in the menus. (The engine starts the track again
            // when the app comes back from the background.)
            val track = if (shown is Screen.Menu) (if (router.base == Dest.Title) "music.title" else "music.hideout") else null
            LaunchedEffect(track) {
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
              ProvideFeedback(ui.feedback(), vibrate = false) {
                when (val s = screen) {
                    Screen.Menu -> MenuHost(game, router, onRaid = { ui.stamp("deploy"); deploy() }, onExit = { finish() })
                    is Screen.Raid -> RaidScreen(s.session, game) { runOnUiThread(::raidBroke) }
                    is Screen.PostRaid -> ResultScreen(s.data, game.lastMood, s.firstLoss) { router.reset(Dest.Hideout); screen = Screen.Menu }
                }
              }
            }
        }
    }

    private val debuggable get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    /** What tools/play.sh reads. */
    private fun run(line: String) { if (debuggable) Log.i("BlarkovRun", line) }
    private fun tellSave(what: String) = run("SAVE $what: raids=${profile.raids} deaths=${profile.deaths} marks=${profile.roubles} stash ${RunWatch.tally(profile.stash.items.map { it.stack })} | on him ${RunWatch.tally(profile.loadout)}")

    private fun prefs() = getSharedPreferences("blarkov", MODE_PRIVATE)

    /** Debug launches (`--es scene raid ...`) are honoured only by debuggable builds, so a release build ignores them. */
    private fun readDebugScene(): DebugScene? {
        if (!debuggable) return null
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
            status, 18 * 60 + 40, xp, listOf("Grisha (Wader) (Chest)"), if (status == RaidStatus.KIA) "Boar" else null, if (status == RaidStatus.KIA) "Head" else null,
            player, 54_000, taskChanges = tasks, exitName = "Storm Drain",
            killer = if (status == RaidStatus.KIA) KillerInfo("Boar", "harrier", 14.2f, 0f, "Head") else null,
            timedOut = status == RaidStatus.MIA,
            gearReturned = kind in setOf("lost", "left"),
        )
        val home = ResultText.home(player.equipment)
        val lost = if (status == RaidStatus.KIA || status == RaidStatus.MIA) ResultText.items(lostStacks) else emptyList()
        val shown = if (lost.isEmpty()) result else result.copy(lostValue = lost.sumOf { it.value }, lockboxValue = home.filter { it.lockbox }.sumOf { it.value })
        return ResultData(shown, home, lost, before, before + xp, rescued = if (result.gearReturned) lost.filterNot { it.found } else emptyList())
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
     * What the save says while the raid runs (see [RaidCheckpoint]). Null outside a raid and in debug scenes.
     * The lockbox and a death reach it on the game thread; the UI thread leaves [profile] alone until the raid ends.
     */
    private var checkpoint: RaidCheckpoint? = null

    override fun onStart() { super.onStart(); checkpoint?.back() }
    override fun onStop() { checkpoint?.away(); super.onStop() }
    /** Another app may have taken the sound for good while its window was on top: nothing else tells the menus to ask for it again. */
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) AudioEngine.get(applicationContext).retakeFocus() }

    private fun deploy(scene: DebugScene? = null) {
        // A second tap on "Go in" while the first raid is starting must not start another.
        if (screen is Screen.Raid) return
        val player = Actor(0, "You", Faction.PLAYER, 0f, 0f)
        // The raid is the one the radio described; rolled before the save is kept, so a raid the phone cut off is still that raid.
        val forecast = profile.nextForecast(map)
        val before = ProfileCodec.encode(profile)
        val secure = profile.loadout.secure.items.toList()
        player.equipment.moveAllFrom(profile.loadout)
        profile.rememberCarried(player.equipment)
        player.activeSlot = if (player.equipment[Slot.PRIMARY] != null) Slot.PRIMARY else Slot.HOLSTER
        if (scene == null) game.raidStarted(forecast)
        val kept = if (!persist) null else RaidCheckpoint(before, ProfileCodec.encodeLostRaid(profile, secure)) { save, kitKept ->
            prefs().edit().putString("profile", save).putBoolean(GameState.KEY_CUT_KEPT, kitKept).apply()
        }
        checkpoint = kept
        // The forecast and the meal are spent on this raid.
        profile.forecast = null
        player.staminaMax += profile.takeMeal()
        player.stamina = player.staminaMax
        val world = scene?.let { DebugSetup.raidWorld(it, map, player) } ?: Spawner.newRaid(map, player, forecast = forecast)
        val onEnd: (RaidResult) -> Unit = { result ->
            // Called on the game thread; hop to the UI thread.
            runOnUiThread { onRaidEnd(result) }
        }
        // `--ez pilot true` on an ordinary launch: the autopilot plays the real save's raids (tools/play.sh save).
        val pilot = debuggable && intent.getBooleanExtra("pilot", false)
        if (pilot) world.autopilot = Autopilot(rng = Random(forecast.seed))
        // `--ez watch true`: the same report for a raid played by hand or by a script's thumbs.
        val watch = if (world.autopilot != null || debuggable && intent.getBooleanExtra("watch", false)) RunWatch(::run) else null
        watch?.let { run("KIT in: ${RunWatch.tally(player.equipment)}") }
        val session = RaidSession(
            map, player, { kept?.lockbox(ProfileCodec.encodeLostRaid(profile, it)) }, world, if (scene == null) TaskProbe.of(profile) else null, onEnd,
            hints = profile.hints, onLost = { kept?.decided() }, watch = watch,
            exitsKnown = scene != null || profile.hideout.radio(forecast).openChanceExits != null,
        )
        screen = Screen.Raid(session)
    }

    /** The game's own fault, not the player's: the same as the phone closing it in the background. The kit is back and the title says so. */
    private fun raidBroke() {
        val kept = checkpoint ?: return
        kept.away()
        kept.close()
        checkpoint = null
        recreate()
    }

    private fun onRaidEnd(result: RaidResult) {
        checkpoint?.close()
        checkpoint = null
        // What came home, and how a course judges it, is read before the profile takes it: applying the raid moves the stacks away.
        val home = ResultText.home(result.survivor.equipment)
        val lost = ResultText.items(result.lost)
        val xpBefore = profile.xp
        run("KIT out: ${RunWatch.tally(result.survivor.equipment)}")
        debugScene?.course?.let { c -> (screen as? Screen.Raid)?.session?.world?.let { w -> run("VERDICT ${c.verdict(w)?.let { "not as it should: $it" } ?: "ok"}") } }
        val changes = profile.applyRaid(result.survivor.equipment, result.status, result.xp, result.log)
        val returned = profile.gearReturned
        profile.gearReturned = false
        game.raidEnded(lost = result.status != RaidStatus.SURVIVED && result.status != RaidStatus.RUN_THROUGH, rescued = returned)
        game.changed()
        run("RESULT ${result.status} seconds=${result.seconds} exit=${result.exitName} xp=${result.xp} loot=${result.lootValue} lost=${result.lostValue} returned=$returned")
        tellSave("after the raid")
        // Read after the raid is applied: what Gravik put back is in the loadout now, and the lockbox is not part of it.
        val rescued = if (returned) ResultText.home(profile.loadout).filterNot { it.lockbox } else emptyList()
        screen = Screen.PostRaid(ResultData(result.copy(taskChanges = changes, gearReturned = returned), home, lost, xpBefore, profile.xp, rescued), firstLoss = returned)
    }
}
