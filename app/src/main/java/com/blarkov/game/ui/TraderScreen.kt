package com.blarkov.game.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.blarkov.game.core.ItemStack
import com.blarkov.game.core.Objective
import com.blarkov.game.core.Offer
import com.blarkov.game.core.Profile
import com.blarkov.game.core.TaskDef
import com.blarkov.game.core.Tasks
import com.blarkov.game.core.Trader
import com.blarkov.game.core.Traders
import com.blarkov.game.ui.theme.BrassTab
import com.blarkov.game.ui.theme.EnamelButton
import com.blarkov.game.ui.theme.Glyph
import com.blarkov.game.ui.theme.Ink
import com.blarkov.game.ui.theme.ItemTile
import com.blarkov.game.ui.theme.LocalFeedback
import com.blarkov.game.ui.theme.LocalNotices
import com.blarkov.game.ui.theme.Notices
import com.blarkov.game.ui.theme.Paper
import com.blarkov.game.ui.theme.PaperPlate
import com.blarkov.game.ui.theme.Plate
import com.blarkov.game.ui.theme.Stamp
import com.blarkov.game.ui.theme.SteelWell
import com.blarkov.game.ui.theme.Tex
import com.blarkov.game.ui.theme.TideGauge
import com.blarkov.game.ui.theme.Type
import com.blarkov.game.ui.theme.arrives
import com.blarkov.game.ui.theme.rememberUiBitmap

/** What one row of goods shows: whether you can buy it, and why not. */
enum class OfferState { CAN, TOO_DEAR, LOCKED }

fun offerState(p: Profile, o: Offer): OfferState = when {
    p.level < o.minLevel -> OfferState.LOCKED
    p.roubles < o.price -> OfferState.TOO_DEAR
    else -> OfferState.CAN
}

/** Goods in the order the shelves show them: what you can buy, then what is too dear, then what is locked. Stable inside each group. */
fun orderedOffers(p: Profile, t: Trader): List<Offer> = t.offers.sortedBy { offerState(p, it).ordinal }

/** Core's refusal texts are short and old; the menus say them in the game's voice. */
fun buyRefusal(p: Profile, t: Trader, o: Offer, core: String): String = when {
    core.startsWith("Needs level") -> TraderLines.locked(o.minLevel)
    core.startsWith("Not enough") -> TraderLines.tooDear(t, (o.price - p.roubles).toInt().coerceAtLeast(1))
    core.startsWith("Stash is full") -> StashOps.STASH_FULL
    else -> core
}

@Composable
fun TraderScreen(game: GameState, traderId: String, tab: TraderTab, setTab: (TraderTab) -> Unit, switchTo: (String) -> Unit, onBack: () -> Unit) {
    game.rev
    val p = game.profile
    val t = Traders.ALL.first { it.id == traderId }
    val levels = com.blarkov.game.core.Station.values().associateWith { p.hideout.level(it) }
    val room = rememberHideoutBake(levels, game.windowMood())
    var speech by remember(traderId) { mutableStateOf(TraderLines.greeting(t, p.level, p.raids, game.lastRaidLost, game.lastRaidRescued)) }

    Box(Modifier.fillMaxSize()) {
        Backdrop(room?.scene)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val portraitW = if (maxWidth < 800.dp) 220.dp else 300.dp
            Portrait(traderId, Modifier.width(portraitW).fillMaxHeight())
            SafeFrame {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.width(portraitW - 16.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconKey("back", "Back", onBack)
                        Box(Modifier.weight(1f))
                        Plate(Modifier.fillMaxWidth().arrives(0), fixings = false, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Column {
                                Text(t.name, style = Type.Title)
                                Text(t.blurb, style = Type.Note.copy(color = Ink.PewterLight), maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        PaperPlate(Modifier.fillMaxWidth().arrives(1), turn = -0.4f, contentPadding = PaddingValues(10.dp)) {
                            Text(speech, style = Paper.Body.copy(), maxLines = 6, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (other in Traders.ALL.filter { it.id != t.id }) {
                                val waiting = Tasks.active(p).count { it.traderId == other.id && Tasks.isMet(p, it) }
                                PlateKey(other.name.removePrefix("The "), { switchTo(other.id) }, Modifier.weight(1f), height = 48.dp, badge = waiting.takeIf { it > 0 }?.toString())
                            }
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            val ready = Tasks.active(p).count { it.traderId == t.id && Tasks.isMet(p, it) }
                            BrassTab("Goods", tab == TraderTab.GOODS, { setTab(TraderTab.GOODS) })
                            BrassTab("Sell", tab == TraderTab.SELL, { setTab(TraderTab.SELL) })
                            BrassTab("Tasks", tab == TraderTab.TASKS, { setTab(TraderTab.TASKS) }, count = ready)
                            Box(Modifier.weight(1f))
                            MarksBadge(game)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (tab) {
                                TraderTab.GOODS -> GoodsTab(game, t) { speech = it }
                                TraderTab.SELL -> SellTab(game, t) { speech = it }
                                TraderTab.TASKS -> TasksTab(game, t) { speech = it }
                            }
                        }
                    }
                }
                NoticeFoot()
            }
        }
    }
}

/** The trader, feathered into the dark at the right and at the foot. */
@Composable
private fun Portrait(id: String, modifier: Modifier) {
    val pic = rememberUiBitmap("ui/trader_$id.webp")
    Box(modifier) {
        if (pic != null) Image(
            pic, null,
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0.6f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
        )
    }
}

// ── Goods ──────────────────────────────────────────────────────────────────

@Composable
private fun GoodsTab(game: GameState, t: Trader, say: (String) -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    var slip by remember { mutableStateOf<Offer?>(null) }
    val scroll = rememberScrollState()
    // Two cards across on a timber shelf: the goods are things on a counter, not rows in a list.
    Plate(Modifier.fillMaxSize(), texture = Tex.Timber, contentPadding = PaddingValues(8.dp)) {
        Column(Modifier.fillMaxSize().edgeFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((r, pair) in orderedOffers(p, t).chunked(2).withIndex()) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (o in pair) GoodsCard(game, t, o, Modifier.weight(1f).fillMaxHeight().arrives(minOf(r, 2)), say) { slip = o }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    slip?.let { o -> DefSlip(game, t, o, { slip = null }, say) }
}

private val ART_W = 112.dp
private val ART_W_TIGHT = 76.dp
private val ART_H = 96.dp
private val TAG_W = 96.dp
private const val BIG_FONT = 1.15f

/** One thing on the shelf: its art, its name and what it does, and a brass price tag at the foot. Tap the card for the slip. */
@Composable
private fun GoodsCard(game: GameState, t: Trader, o: Offer, modifier: Modifier, say: (String) -> Unit, onSlip: () -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    val state = offerState(p, o)
    Plate(
        modifier.semantics { role = Role.Button }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { fb.tick(); onSlip() },
        texture = Tex.Steel, deep = state == OfferState.LOCKED, fixings = false, contentPadding = PaddingValues(8.dp),
    ) {
        // The card itself stays solid: a see-through one showed the nails of the counter.
        Row(Modifier.alpha(if (state == OfferState.LOCKED) 0.65f else 1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          // Large letters and narrow phones need the width for the words and the price.
          val tight = LocalDensity.current.fontScale > BIG_FONT || LocalConfiguration.current.screenWidthDp < 800
          SteelWell(Modifier.size(if (tight) ART_W_TIGHT else ART_W, ART_H)) { ItemTile(ItemStack(o.def), "", Modifier.fillMaxSize()) }
          Column(Modifier.weight(1f).heightIn(min = ART_H), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text(o.def.name + if (o.count > 1) " x ${o.count}" else "", style = Type.Label, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(offerLine(o), style = Type.Note.copy(color = Ink.PewterLight), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            when (state) {
                OfferState.LOCKED -> Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("lockbox", size = 22.dp); Text(TraderLines.locked(o.minLevel), style = Type.Label)
                }
                OfferState.TOO_DEAR -> EnamelButton("Needs ${marksText(o.price.toLong() - p.roubles)} more", { notices.say(TraderLines.tooDear(t, (o.price - p.roubles).toInt())) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), texture = Tex.Steel, enabled = false)
                OfferState.CAN -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    EnamelButton(marksText(o.price.toLong()), { if (buyNow(game, t, o, notices, say)) fb.buy() }, Modifier.widthIn(min = TAG_W).heightIn(min = 48.dp), texture = Tex.Brass)
                }
            }
          }
        }
    }
}

/** A purchase, and where it ends up said in words: worn at once if its place on you is empty, otherwise in the stash. */
private fun buyNow(game: GameState, t: Trader, o: Offer, notices: Notices, say: (String) -> Unit): Boolean {
    val p = game.profile
    val before = p.stash.items.map { it.stack }.toSet()
    val err = Traders.buy(p, o)
    if (err != null) { notices.say(buyRefusal(p, t, o, err)); return false }
    val bought = p.stash.items.map { it.stack }.firstOrNull { it !in before }
    val worn = bought != null && p.loadout.slotFor(bought)?.let { p.loadout.slots[it] == null } == true && p.stash.remove(bought) && p.loadout.equip(bought)
    say(TraderLines.bought(t, o.def.name) + if (worn) " It is on you." else " It is in the stash.")
    game.changed()
    return true
}

/** One line of what a thing is, from its real numbers. */
fun offerLine(o: Offer): String = o.def.weapon?.let { "${it.caliber.label}, ${it.magSize} rounds" } ?: itemEffects(ItemStack(o.def)).firstOrNull() ?: itemKind(o.def)

@Composable
private fun DefSlip(game: GameState, t: Trader, o: Offer, onClose: () -> Unit, say: (String) -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    val s = remember(o) { ItemStack(o.def, o.count) }
    PaperSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(o.def.name, style = Paper.Title, maxLines = 2)
            Text(itemKind(o.def) + if (o.count > 1) ", ${o.count} to a lot" else "", style = Paper.Small)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column { Text("Price", style = Paper.Small); Text(marksText(o.price.toLong()), style = Paper.Label) }
                Column { Text("Weight", style = Paper.Small); Text(itemWeight(s), style = Paper.Label) }
            }
            for (l in itemEffects(s)) Text(l, style = Paper.Body)
            val state = offerState(p, o)
            when (state) {
                OfferState.CAN -> EnamelButton("Buy, ${marksText(o.price.toLong())}", {
                    if (buyNow(game, t, o, notices, say)) fb.buy()
                    onClose()
                }, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Brass)
                OfferState.TOO_DEAR -> Text("Needs ${marksText(o.price.toLong() - p.roubles)} more.", style = Paper.Label)
                OfferState.LOCKED -> Text("${TraderLines.locked(o.minLevel)}.", style = Paper.Label)
            }
            EnamelButton("Close", onClose, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Steel)
        }
    }
}

// ── Sell ───────────────────────────────────────────────────────────────────

@Composable
private fun SellTab(game: GameState, t: Trader, say: (String) -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    val marked = remember(t.id) { mutableStateListOf<ItemStack>() }
    val confirmed = remember(t.id) { HashSet<ItemStack>() }
    val host = rememberTrayHost { _, _ -> }
    marked.removeAll { !p.stash.contains(it) }
    val plan = SellPlan.of(p, t, marked.toList())
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cell = ((maxWidth - 36.dp) / p.stash.w).coerceIn(30.dp, 48.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Plate(Modifier.weight(1f).width(cell * p.stash.w + 32.dp), texture = Tex.Steel, contentPadding = PaddingValues(12.dp)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    if (p.stash.items.isEmpty()) Text("Nothing on the shelves yet.", style = Type.Body.copy(color = Ink.PewterLight))
                    TrayView(
                        host, "sell", TrayGrid("Stash", p.stash.w, p.stash.h, p.stash.items.map { GridItem(it.stack, it.x, it.y) }), cell,
                        onTap = { s ->
                            when (SellPlan.tap(p, t, s, marked, confirmed)) {
                                SellPlan.Tap.REFUSE -> notices.say(SellPlan.refusal(t, s))
                                SellPlan.Tap.UNMARK -> { fb.tag(); marked.remove(s); confirmed -= s }
                                SellPlan.Tap.ASK -> { confirmed += s; notices.say(SellPlan.ASK_FIRST) }
                                SellPlan.Tap.MARK -> { fb.tag(); marked.add(s) }
                            }
                        },
                        onHold = { s -> notices.say(if (t.sellPrice(s) > 0) "${t.name} pays ${marksText(t.sellPrice(s).toLong())}." else SellPlan.refusal(t, s), refusal = t.sellPrice(s) <= 0) },
                        dim = { t.sellPrice(it) <= 0 || it.grid?.isEmpty() == false }, canDrag = false, acceptsDrops = false, marked = { it in marked },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (marked.isNotEmpty()) EnamelButton("Clear", { marked.clear() }, Modifier.size(96.dp, 48.dp), texture = Tex.Steel)
                EnamelButton(
                    if (plan.count == 0) "Tap what you want to sell" else plan.label,
                    {
                        val n = plan.execute(p) { notices.say(it) }
                        if (n > 0) { fb.sell(); say(TraderLines.sold(t, n)); marked.clear(); game.changed() }
                    },
                    Modifier.weight(1f).height(56.dp), primary = plan.count > 0, enabled = plan.count > 0, texture = Tex.Steel,
                )
            }
        }
    }
}

// ── Tasks ──────────────────────────────────────────────────────────────────

private sealed interface Docket {
    class Task(val def: TaskDef) : Docket
    object Order : Docket
}

@Composable
private fun TasksTab(game: GameState, t: Trader, say: (String) -> Unit) {
    val p = game.profile
    var open by remember(t.id) { mutableStateOf<Docket?>(null) }
    val available = Tasks.available(p, t.id).filter { p.taskLog.state(it.id) == null }
    val active = Tasks.active(p).filter { it.traderId == t.id }
    val done = Tasks.done(p).filter { it.traderId == t.id }
    val order = Tasks.standingOrder(p, t.id)
    val rows = (active.sortedByDescending { Tasks.isMet(p, it) } + available).map { Docket.Task(it) } + listOfNotNull(order?.let { Docket.Order }) + done.map { Docket.Task(it) }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().edgeFade(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (rows.isEmpty()) Plate(Modifier.fillMaxWidth(), texture = Tex.Steel, fixings = false) { Text(TraderLines.noTasks(t), style = Type.Body) }
        for ((i, r) in rows.withIndex()) Box(Modifier.arrives(minOf(i, 2))) {
            when (r) {
                is Docket.Task -> TaskDocket(game, r.def, if (i % 2 == 0) 0.4f else -0.4f) { open = r }
                Docket.Order -> OrderDocket(order) { open = r }
            }
        }
    }
    when (val o = open) {
        is Docket.Task -> TaskSlip(game, t, o.def, { open = null }, say)
        Docket.Order -> OrderSlip(game, t, { open = null }, say)
        null -> {}
    }
}

@Composable
private fun TaskDocket(game: GameState, def: TaskDef, turn: Float, onClick: () -> Unit) {
    val p = game.profile
    val st = p.taskLog.state(def.id)
    val isDone = st?.status == com.blarkov.game.core.TaskStatus.DONE
    val progressed = st != null
    val total = def.objectives.sumOf { it.target }
    val have = def.objectives.indices.sumOf { Tasks.progress(p, def, it) }
    val ready = progressed && !isDone && Tasks.isMet(p, def)
    val fb = LocalFeedback.current
    val multi = def.objectives.size == 1 && def.objectives.first().target > 1
    // A settled docket is a slip tucked under the open ones: low, dark, no reward line.
    PaperPlate(
        Modifier.fillMaxWidth().then(if (isDone) Modifier.height(44.dp).alpha(0.6f) else Modifier.heightIn(min = 88.dp)).semantics { role = Role.Button }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { fb.tick(); onClick() },
        turn = turn, contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (isDone) 6.dp else 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(def.title, style = Paper.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!isDone) {
                    Text(TraderLines.objectiveLine(def.objectives.map { it.text }), style = Paper.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Reward: ${def.reward.text()}", style = Paper.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (multi && progressed) TideGauge(have / total.toFloat(), Modifier.fillMaxWidth().height(10.dp), still = true)
                }
            }
            when {
                isDone -> Text("Settled", style = Paper.Label)
                ready -> Text("Hand it in", style = Paper.Label)
                progressed -> Text("$have of $total", style = Paper.Label)
                else -> Text("New", style = Paper.Label)
            }
        }
    }
}

@Composable
private fun OrderDocket(o: com.blarkov.game.core.StandingOrder?, onClick: () -> Unit) {
    if (o == null) return
    val fb = LocalFeedback.current
    PaperPlate(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).semantics { role = Role.Button }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { fb.tick(); onClick() },
        turn = 0.3f, contentPadding = PaddingValues(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Standing order", style = Paper.Title)
                Text("${o.count} ${o.item.name}", style = Paper.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Pays ${marksText(o.marks.toLong())}. Until your next raid.", style = Paper.Small, maxLines = 2)
            }
            Text("Fill it", style = Paper.Label)
        }
    }
}

/** What the trader says on a task's slip. A task that can be handed in says nothing: the waiting words (come back when it is done) would sit over the key that hands it in. */
internal fun taskSlipLine(def: TaskDef, accepted: Boolean, isDone: Boolean, ready: Boolean): String? = when {
    isDone -> def.done
    ready -> null
    accepted -> def.waiting
    else -> def.offer
}

@Composable
private fun TaskSlip(game: GameState, t: Trader, def: TaskDef, onClose: () -> Unit, say: (String) -> Unit) {
    val p = game.profile
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    val st = p.taskLog.state(def.id)
    val isDone = st?.status == com.blarkov.game.core.TaskStatus.DONE
    val ready = st != null && !isDone && Tasks.isMet(p, def)
    PaperSheet(onClose, width = 320.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(def.title, style = Paper.Title)
            taskSlipLine(def, st != null, isDone, ready)?.let { Text(it, style = Paper.Body) }
            for (i in def.objectives.indices) {
                val o = def.objectives[i]; val have = Tasks.progress(p, def, i)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row { Text(o.text, style = Paper.Body, modifier = Modifier.weight(1f)); if (o.target > 1) Text("$have of ${o.target}", style = Paper.Label) else if (have >= o.target) Glyph("done", size = 18.dp, tint = Ink.Soot, description = "Done") }
                    if (o.target > 1) TideGauge(have / o.target.toFloat(), Modifier.fillMaxWidth().height(10.dp), still = true)
                }
            }
            Text("Reward: ${def.reward.text()}", style = Paper.Label)
            when {
                isDone -> Stamp("Settled", Ink.Oxide, Modifier.align(Alignment.End))
                st == null -> EnamelButton("Take it on", {
                    val err = Tasks.accept(p, def.id)
                    if (err != null) notices.say(err) else { fb.stamp("deploy"); say(def.offer); game.changed() }
                    onClose()
                }, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Brass)
                ready -> EnamelButton("Hand it in", {
                    val err = Tasks.complete(p, def.id)
                    if (err != null) notices.say(err) else { fb.stamp("deploy"); say(def.done); game.changed() }
                    onClose()
                }, Modifier.fillMaxWidth().height(48.dp), primary = true)
                else -> Text("Not finished yet.", style = Paper.Small)
            }
            EnamelButton("Close", onClose, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Steel)
        }
    }
}

@Composable
private fun OrderSlip(game: GameState, t: Trader, onClose: () -> Unit, say: (String) -> Unit) {
    val p = game.profile
    val o = Tasks.standingOrder(p, t.id)
    val notices = LocalNotices.current
    val fb = LocalFeedback.current
    PaperSheet(onClose, width = 320.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Standing order", style = Paper.Title)
            if (o == null) Text("Settled.", style = Paper.Body) else {
                Text(Tasks.orderLine(o), style = Paper.Body)
                Text("${p.stash.count(o.item)} of ${o.count} ${o.item.short} in the stash", style = Paper.Label)
                EnamelButton("Fill it, ${marksText(o.marks.toLong())}", {
                    val err = Tasks.fillOrder(p, t.id)
                    if (err != null) notices.say(err) else { fb.sell(); say("Done. Next time, bring it sooner."); game.changed() }
                    onClose()
                }, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Brass, enabled = p.stash.count(o.item) >= o.count)
            }
            EnamelButton("Close", onClose, Modifier.fillMaxWidth().height(48.dp), texture = Tex.Steel)
        }
    }
}
