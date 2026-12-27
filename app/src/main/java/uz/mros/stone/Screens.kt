package uz.mros.stone

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ochiq oyna. depth navigatsiya chuqurligi: animatsiya yo'nalishi uchun. */
data class Page(val kind: String, val repo: String = "", val index: Int = 0)

class Nav(val stack: MutableList<Page>) {
    fun go(p: Page) { if (stack.lastOrNull() != p) stack.add(p) }
    fun back() { stack.removeLastOrNull() }
}

private val top: Dp @Composable get() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
private val bottom: Dp @Composable get() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun Root(store: Store, tab: MutableIntState, askNotifications: () -> Unit) {
    val look = LocalLook.current
    val nav = remember { Nav(mutableStateListOf()) }
    val keep = rememberSaveableStateHolder()
    BackHandler(nav.stack.isNotEmpty() || tab.intValue != 0) { if (nav.stack.isNotEmpty()) nav.back() else tab.intValue = 0 }
    val page = nav.stack.lastOrNull() ?: Page("tab", index = tab.intValue)
    AnimatedContent(
        page, Modifier.fillMaxSize().background(look.bg),
        transitionSpec = {
            if (initialState.kind == "tab" && targetState.kind == "tab") fadeIn(tween(160)) togetherWith fadeOut(tween(120))
            else (fadeIn(tween(220)) + scaleIn(spring(1f, 500f), .95f)) togetherWith (fadeOut(tween(160)) + scaleOut(tween(200), 1.02f))
        },
        label = "oyna",
    ) { p ->
        keep.SaveableStateProvider(p.toString()) {
            Box(Modifier.fillMaxSize().background(look.bg), contentAlignment = Alignment.TopCenter) {
                when (p.kind) {
                    "app" -> store.app(p.repo)?.let { AppPage(store, nav, it) }
                    "shots" -> store.app(p.repo)?.let { ShotsPage(store, nav, it, p.index) }
                    "install" -> store.app(p.repo)?.let { InstallPage(store, nav, it, askNotifications) }
                    "search" -> SearchPage(store, nav)
                    "settings" -> SettingsPage(store, nav)
                    else -> TabPage(store, nav, tab, p.index)
                }
            }
        }
    }
}

// ---------- umumiy qismlar ----------

private fun word(s: Status) = when (s) {
    Status.INSTALL -> "O‘rnatish"
    Status.UPDATE -> "Yangilash"
    Status.OPEN -> "Ochish"
    Status.LOCKED -> "Yopiq"
}

@Composable
private fun action(store: Store, nav: Nav, app: App): () -> Unit {
    val c = LocalContext.current
    return {
        when {
            store.busy(app.repo) -> nav.go(Page("install", app.repo))
            app.status == Status.OPEN -> if (!store.open(app)) Toast.makeText(c, "Bu ilovani bosh ekrandan ochib bo‘lmaydi", Toast.LENGTH_SHORT).show()
            app.status == Status.LOCKED -> nav.go(Page("app", app.repo))
            else -> begin(store, listOf(app)) { nav.go(Page("install", app.repo)) }
        }
    }
}

/** Ruxsat bo'lmasa o'rnatish oynasi ochiladi va u yerda so'raladi. */
private fun begin(store: Store, list: List<App>, then: () -> Unit) {
    if (store.canInstall()) store.install(list) else store.asked = list
    then()
}

@Composable
private fun label(store: Store, app: App): String {
    val w = store.works[app.repo]
    return if (store.busy(app.repo) && w != null) { if (w.step == Step.DOWNLOAD) "${(w.progress * 100).toInt()}%" else "Kuting" } else word(app.status)
}

@Composable
private fun ActionPill(store: Store, nav: Nav, app: App, bg: Color = LocalLook.current.pill, ink: Color = LocalLook.current.accent) {
    val l = label(store, app)
    Pill(l, bg, if (app.status == Status.LOCKED && bg == LocalLook.current.pill) LocalLook.current.soft else ink, "${app.title}: $l", onClick = action(store, nav, app))
}

@Composable
private fun Title(text: String, right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(20.dp, top + 14.dp, 20.dp, 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(text, 34, Modifier.weight(1f).semantics { heading() }, 800, lines = 1)
        right()
    }
}

@Composable
private fun Trouble(store: Store) {
    val look = LocalLook.current
    if (store.trouble.isEmpty()) return
    Row(
        Modifier.padding(20.dp, 0.dp, 20.dp, 14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(look.pill).padding(16.dp, 6.dp, 6.dp, 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(store.trouble, 14, Modifier.weight(1f))
        Pill(if (store.loading) "Kuting" else "Qayta", Color.Transparent, look.accent, "Qayta tekshirish") { store.refresh(true) }
    }
}

// ---------- uch asosiy oyna ----------

@Composable
private fun TabPage(store: Store, nav: Nav, tab: MutableIntState, index: Int) {
    val backdrop = rememberBackdrop()
    val look = LocalLook.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().backdropSource(backdrop).background(look.bg).verticalScroll(rememberScrollState()).padding(bottom = bottom + 108.dp)) {
            when (index) {
                0 -> TopTab(store, nav)
                1 -> AppsTab(store, nav)
                else -> UpdatesTab(store, nav)
            }
        }
        NavBar(store, nav, tab, index, backdrop)
    }
}

@Composable
private fun BoxScope.NavBar(store: Store, nav: Nav, tab: MutableIntState, index: Int, backdrop: Backdrop) {
    val look = LocalLook.current
    val count = store.updates.size
    Row(Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, bottom + 14.dp), Arrangement.spacedBy(8.dp)) {
        Glass(Modifier.weight(1f).height(62.dp), 31.dp, backdrop) {
            Row(Modifier.fillMaxSize().padding(4.dp)) {
                listOf(Triple(Ic.STAR, "Top", 0), Triple(Ic.GRID, "Ilovalar", 1), Triple(Ic.DOWN, "Yangilash", 2)).forEach { (icon, name, i) ->
                    val on = i == index
                    val c = if (on) look.accent else look.ink
                    val extra = if (i == 2 && count > 0) ", $count ta yangilanish" else ""
                    Column(
                        Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(27.dp)).background(if (on) look.picked else Color.Transparent)
                            .press { tab.intValue = i }.semantics { selected = on; contentDescription = name + extra },
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Glyph(icon, 24.dp, 1.9f, c, fill = on && i != 2)
                            if (i == 2 && count > 0) Box(
                                Modifier.align(Alignment.TopEnd).offset(11.dp, (-3).dp).heightIn(min = 17.dp).widthIn(min = 17.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFFD92D20)).padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) { T("$count", 11, weight = 700, color = Color.White, lines = 1) }
                        }
                        T(name, 11, weight = 600, color = c, lines = 1)
                    }
                }
            }
        }
        Glass(Modifier.size(62.dp), 31.dp, backdrop, onClick = { nav.go(Page("search")) }, label = "Ilova qidirish") { Glyph(Ic.SEARCH, 26.dp, 2.2f) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopTab(store: Store, nav: Nav) {
    Title("Mr App Stone")
    Trouble(store)
    val order = listOf("mros", "kb", "sms", "cal", "mrgram", "notes", "mtm")
    val top = store.apps.filter { it.known != null }.sortedBy { (if (it.status == Status.LOCKED) 100 else 0) + order.indexOf(it.known!!.id) }.take(5)
    val state = rememberLazyListState()
    LazyRow(state = state, flingBehavior = rememberSnapFlingBehavior(state), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(top, key = { _, a -> a.repo }) { i, a -> TopCard(store, nav, a, if (i % 2 == 0) -5f else 5f) }
    }
    val fresh = store.apps.filter { a -> top.none { it.repo == a.repo } || a.release != null }.sortedByDescending { (if (it.known == null) "1" else "0") + (it.release?.date ?: "") }.take(8)
    if (fresh.isNotEmpty()) {
        T("Yangi qo‘shilgan", 22, Modifier.padding(20.dp, 26.dp, 20.dp, 14.dp).semantics { heading() }, 700)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(fresh, key = { it.repo }) { a ->
                Column(Modifier.width(82.dp).press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppIcon(a, 78.dp)
                    T(a.title.removePrefix("MROS "), 13, weight = 600, lines = 1)
                }
            }
        }
    }
}

@Composable
private fun TopCard(store: Store, nav: Nav, a: App, turn: Float) {
    val look = LocalLook.current
    val backdrop = rememberBackdrop()
    Box(Modifier.size(310.dp, 456.dp).clip(RoundedCornerShape(38.dp))) {
        Box(Modifier.fillMaxSize().press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) }.backdropSource(backdrop).background(Brush.linearGradient(listOf(Color(a.from), Color(a.to))))) {
            Column(Modifier.padding(24.dp, 24.dp, 24.dp, 0.dp)) {
                T(a.title, 30, weight = 800, color = Color.White, lines = 1, lead = 1.1f)
                T(a.about, 16, Modifier.padding(top = 7.dp), color = Color.White, lines = 1)
            }
            val pic = a.pics(look.dark).firstOrNull()
            if (pic != null) Box(Modifier.offset(48.dp, 126.dp).rotate(turn).wrap()) { Shot(pic, 214.dp, null, frame = 6.dp) }
            else AppIcon(a, 150.dp, Modifier.align(Alignment.Center).rotate(turn))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .42f)))))
        }
        val l = label(store, a)
        Glass(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp).widthIn(min = 148.dp).height(44.dp), 22.dp, backdrop, Color(0x61141418), 4.dp, Color(0xCCFFFFFF),
            action(store, nav, a), "${a.title}: $l",
        ) { T(l, 16, Modifier.padding(horizontal = 18.dp), 700, Color.White, 1) }
    }
}

/** Kartadan pastga chiqib turadigan rasm o'z o'lchamida qolsin. */
private fun Modifier.wrap() = wrapContentSize(Alignment.TopStart, unbounded = true)

@Composable
private fun AppsTab(store: Store, nav: Nav) {
    Title("Ilovalar") { RoundGlass(Ic.GEAR, "Sozlamalar", null, tint = LocalLook.current.pill) { nav.go(Page("settings")) } }
    Trouble(store)
    AppList(store, nav, store.apps)
}

@Composable
private fun AppList(store: Store, nav: Nav, list: List<App>) {
    val look = LocalLook.current
    Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(14.dp)) {
        list.forEachIndexed { i, a ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp), Arrangement.spacedBy(14.dp)) {
                AppIcon(a, 62.dp, Modifier.press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) })
                Column(Modifier.weight(1f)) {
                    Row(Modifier.heightIn(min = 62.dp).padding(end = 20.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) }) {
                            T(a.title, 17, weight = 600, lines = 1)
                            T(a.about, 14, Modifier.padding(top = 2.dp), color = look.soft, lines = 2)
                        }
                        ActionPill(store, nav, a)
                    }
                    if (i < list.lastIndex) Box(Modifier.fillMaxWidth().height(.7.dp).background(look.line))
                }
            }
        }
    }
}

// ---------- yangilanishlar: ustma-ust kartalar ----------

@Composable
private fun UpdatesTab(store: Store, nav: Nav) {
    val look = LocalLook.current
    val up = store.updates
    Title("Yangilash") {
        if (up.isNotEmpty()) BigButton("Hammasi, ${up.size} ta", height = 44.dp, modifier = Modifier) { begin(store, up) { nav.go(Page("install", up.first().repo)) } }
        else BigButton(if (store.loading) "Kuting" else "Tekshirish", height = 44.dp, bg = look.pill, ink = look.accent) { store.refresh(true) }
    }
    Trouble(store)
    val rest = store.apps.filter { it.status == Status.OPEN }
    val all = up + rest
    if (all.isEmpty()) {
        T("O‘rnatilgan ilova yo‘q. “Ilovalar” bo‘limidan birinchisini tanlang.", 16, Modifier.padding(20.dp, 6.dp), color = look.soft)
        return
    }
    if (up.isEmpty()) T("Hamma ilovangiz eng yangi versiyada.", 16, Modifier.padding(20.dp, 0.dp, 20.dp, 16.dp), color = look.soft)
    BoxWithConstraints(Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).fillMaxWidth()) {
        val w = maxWidth
        val big = 400.dp
        val tail = all.size - 1
        Box(Modifier.fillMaxWidth().height(if (tail == 0) big else 340.dp + 70.dp * (tail - 1) + 130.dp)) {
            BigCard(store, nav, all.first(), w, big)
            all.drop(1).forEachIndexed { i, a -> Strip(store, nav, a, Modifier.offset(y = 340.dp + 70.dp * i).zIndex(i + 1f), if (i == tail - 1) 130.dp else 110.dp) }
        }
    }
}

private fun App.versionLine(): String {
    val now = installed
    val next = release?.version
    return when (status) {
        Status.UPDATE -> "${show(now!!)} dan ${show(next!!)} ga"
        Status.OPEN -> show(now!!) + if (next != null) ", eng yangisi" else ""
        Status.INSTALL -> show(next!!)
        Status.LOCKED -> "Hali yuklab bo‘lmaydi"
    }
}

@Composable
private fun BigCard(store: Store, nav: Nav, a: App, w: Dp, h: Dp) {
    val look = LocalLook.current
    val pics = a.pics(look.dark)
    Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(34.dp)).background(Color(a.card)).press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) }) {
        if (pics.size >= 3) {
            Box(Modifier.offset((-26).dp, 118.dp).rotate(-7f).wrap()) { Shot(pics[1], 150.dp, null, frame = 4.dp) }
            Box(Modifier.offset(w - 124.dp, 118.dp).rotate(7f).wrap()) { Shot(pics[2], 150.dp, null, frame = 4.dp) }
            Box(Modifier.offset((w - 164.dp) / 2, 96.dp).wrap()) { Shot(pics[0], 164.dp, null, frame = 4.dp) }
        } else {
            AppIcon(a, 150.dp, Modifier.align(Alignment.Center))
        }
        Row(Modifier.padding(18.dp, 18.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(a.title, 30, weight = 800, color = Color.White, lines = 1, lead = 1.1f)
                T(a.versionLine(), 15, Modifier.padding(top = 4.dp), color = Color.White, lines = 1)
            }
            ActionPill(store, nav, a, Color.White, Color.Black)
        }
    }
}

@Composable
private fun Strip(store: Store, nav: Nav, a: App, modifier: Modifier, h: Dp) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(30.dp)
    val c = if (look.dark && a.known?.id == "mrgram") Color(0xFF2A2A2F) else Color(a.card)
    Row(
        modifier.fillMaxWidth().height(h).shadow(14.dp, shape).background(c, shape).press(a.title + " sahifasi") { nav.go(Page("app", a.repo)) }.padding(16.dp, 12.dp, 14.dp, 0.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        AppIcon(a, 42.dp)
        Column(Modifier.weight(1f)) {
            T(a.title, 17, weight = 700, color = Color.White, lines = 1)
            T(a.versionLine(), 13, Modifier.padding(top = 2.dp), color = Color.White.copy(alpha = .92f), lines = 1)
        }
        ActionPill(store, nav, a, Color.White, Color.Black)
    }
}

// ---------- ilova sahifasi ----------

@Composable
private fun foundShots(store: Store, app: App): List<String> {
    var names by remember(app.repo) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(app.repo) {
        if (app.known == null || app.known.shots.isEmpty()) names = withContext(Dispatchers.IO) { try { store.github.shots(app.repo) } catch (e: Exception) { emptyList() } }
    }
    return names
}

private fun App.gallery(dark: Boolean, found: List<String>) = pics(dark, found).ifEmpty { found.map { Pic(null, repo, it) } }

@Composable
private fun AppPage(store: Store, nav: Nav, app: App) {
    val look = LocalLook.current
    val context = LocalContext.current
    val backdrop = rememberBackdrop()
    val pics = app.gallery(look.dark, foundShots(store, app))
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().backdropSource(backdrop).background(look.bg).verticalScroll(rememberScrollState()).padding(top = top + 58.dp, bottom = bottom + 120.dp)) {
            Row(Modifier.padding(20.dp, 16.dp, 20.dp, 0.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                AppIcon(app, 104.dp)
                Column {
                    T(app.title, 29, Modifier.semantics { heading() }, 800, lines = 2, lead = 1.1f)
                    T(app.about, 16, Modifier.padding(top = 6.dp), color = look.soft, lines = 3)
                }
            }
            Row(Modifier.fillMaxWidth().padding(20.dp, 20.dp, 20.dp, 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Fact(app.release?.version?.let(app::show) ?: "Yo‘q", "Yangi versiya")
                Line()
                Fact(app.release?.size?.takeIf { it > 0 }?.let(::mb) ?: "Noma’lum", "Hajmi")
                Line()
                Fact(app.installed?.let(app::show) ?: "Yo‘q", "Sizda")
            }
            if (pics.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(pics) { i, p ->
                    Box(Modifier.press { nav.go(Page("shots", app.repo, i)) }) { Shot(p, 184.dp, "${app.title}, ${i + 1}-ko‘rinish. Kattalashtirish", fresh = true) }
                }
            }
            Column(Modifier.padding(20.dp, 20.dp, 20.dp, 0.dp)) {
                if (app.status == Status.LOCKED) {
                    T("Hali yuklab bo‘lmaydi", 20, weight = 700)
                    T("Ilovaning GitHub reposi yopiq. Repo ochilsa shu yerda o‘zi paydo bo‘ladi. Repo egasi bo‘lsangiz, sozlamalarga GitHub kalitingizni kiriting.", 16, Modifier.padding(top = 6.dp), lead = 1.45f)
                    BigButton("Sozlamalarni ochish", Modifier.padding(top = 14.dp).fillMaxWidth(), look.pill, look.ink) { nav.go(Page("settings")) }
                } else {
                    var open by rememberSaveable { mutableStateOf(false) }
                    val notes = app.release?.notes.orEmpty().ifEmpty { "Bu versiya haqida izoh yozilmagan." }
                    T("Nimasi yangi", 20, Modifier.semantics { heading() }, 700)
                    T(notes, 16, Modifier.padding(top = 6.dp), lines = if (open) Int.MAX_VALUE else 6, lead = 1.45f)
                    if (notes.length > 260 || notes.count { it == '\n' } > 5) Pill(if (open) "Yig‘ish" else "Hammasini o‘qish", look.pill, look.accent, "Izohni ${if (open) "yig‘ish" else "ochish"}", Modifier.padding(top = 6.dp)) { open = !open }
                    BigButton("Kamchilik yozish", Modifier.padding(top = 16.dp).fillMaxWidth(), look.pill, look.ink, Ic.PEN, 50.dp) {
                        AppNotice.report(context as Activity, "$OWNER/${app.repo}", app.title, app.installed ?: app.release?.version ?: "o‘rnatilmagan")
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp, top + 14.dp, 20.dp, 0.dp), Arrangement.SpaceBetween) {
            RoundGlass(Ic.BACK, "Orqaga", backdrop) { nav.back() }
            if (app.release != null) RoundGlass(Ic.SHARE, "Ulashish", backdrop) {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${app.title}: https://github.com/$OWNER/${app.repo}/releases/latest")
                context.startActivity(Intent.createChooser(i, null))
            }
        }
        InstallBar(store, nav, app, backdrop)
    }
}

private fun mb(b: Long) = if (b >= 10L shl 20) "${b shr 20} MB" else "%.1f MB".format(java.util.Locale.US, b / 1048576.0)

@Composable
private fun androidx.compose.foundation.layout.RowScope.Fact(a: String, b: String) = Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
    T(a, if (a.length > 9) 15 else 19, weight = 700, lines = 1, align = TextAlign.Center)
    T(b, 13, Modifier.padding(top = 3.dp), color = LocalLook.current.soft, lines = 1)
}

@Composable
private fun Line() = Box(Modifier.width(1.dp).height(38.dp).background(LocalLook.current.line))

@Composable
private fun BoxScope.InstallBar(store: Store, nav: Nav, app: App, backdrop: Backdrop) {
    if (app.status == Status.LOCKED) return
    val look = LocalLook.current
    Glass(Modifier.align(Alignment.BottomCenter).padding(16.dp, 0.dp, 16.dp, bottom + 14.dp).widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 76.dp), 38.dp, backdrop, blur = 9.dp) {
        Row(Modifier.fillMaxWidth().padding(14.dp, 12.dp, 12.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            AppIcon(app, 50.dp)
            Column(Modifier.weight(1f)) {
                T(when (app.status) { Status.UPDATE -> "Yangi versiya"; Status.INSTALL -> "Bepul"; else -> "O‘rnatilgan" }, 15, weight = 600, lines = 1)
                T(app.show(if (app.status == Status.OPEN) app.installed!! else app.release!!.version), 13, Modifier.padding(top = 2.dp), 500, lines = 1)
            }
            BigButton(label(store, app), onClick = action(store, nav, app))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShotsPage(store: Store, nav: Nav, app: App, start: Int) {
    val look = LocalLook.current
    val backdrop = rememberBackdrop()
    val pics = app.gallery(look.dark, foundShots(store, app))
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().backdropSource(backdrop).background(look.bg)) {
            // Balandlikka sig'adigan eng katta o'lcham
            val h = maxHeight - top - bottom - 78.dp - 104.dp
            val w = minOf(maxWidth - 80.dp, h * (1080f / 2400f))
            val state = rememberLazyListState(start)
            LazyRow(
                Modifier.padding(top = top + 78.dp), state, flingBehavior = rememberSnapFlingBehavior(state),
                contentPadding = PaddingValues(horizontal = (maxWidth - w) / 2), horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) { itemsIndexed(pics) { i, p -> Shot(p, w, "${app.title}, ${i + 1}-ko‘rinish", fresh = true) } }
        }
        Box(Modifier.fillMaxWidth().padding(20.dp, top + 14.dp, 20.dp, 0.dp)) {
            RoundGlass(Ic.CLOSE, "Yopish", backdrop) { nav.back() }
            T("Ko‘rinishlar", 17, Modifier.align(Alignment.Center), 700)
        }
        InstallBar(store, nav, app, backdrop)
    }
}

// ---------- o'rnatish ----------

@Composable
private fun InstallPage(store: Store, nav: Nav, app: App, askNotifications: () -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val backdrop = rememberBackdrop()
    val work = store.works[app.repo]
    val allowed = remember(work) { store.canInstall() }
    var waiting by rememberSaveable { mutableStateOf(false) }
    // Ruxsat berib qaytilganda o'zi davom etadi
    LifecycleResumeEffect(app.repo) {
        if (waiting && store.canInstall()) {
            waiting = false
            store.install(store.asked.ifEmpty { listOf(app) })
            store.asked = emptyList()
        }
        onPauseOrDispose { }
    }
    LaunchedEffect(work?.step) { if (work?.step == Step.DONE) askNotifications() }
    // Navbatdagi keyingi ilovaga o'tadi
    val next = store.works.entries.firstOrNull { (k, v) -> k != app.repo && v.step in listOf(Step.DOWNLOAD, Step.VERIFY, Step.INSTALL) }?.key
    LaunchedEffect(next, work?.step) { if (next != null && work?.step == Step.DONE) { nav.back(); nav.go(Page("install", next)) } }
    val close = { store.clear(app.repo); nav.back() }
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().backdropSource(backdrop).background(look.bg)) {
            Box(Modifier.fillMaxWidth().height(maxHeight * .66f).background(Brush.linearGradient(listOf(Color(app.from), Color(app.to)))), contentAlignment = Alignment.TopCenter) {
                val pic = app.pics(look.dark).firstOrNull()
                if (pic != null) Box(Modifier.padding(top = top + 30.dp).wrap()) { Shot(pic, 250.dp, null, frame = 6.dp) }
                else AppIcon(app, 150.dp, Modifier.padding(top = top + 90.dp))
            }
        }
        RoundGlass(Ic.CLOSE, "Yopish", backdrop, Modifier.align(Alignment.TopEnd).padding(top = top + 14.dp, end = 16.dp), Color(0x2EFFFFFF), Color.White, close)
        Glass(Modifier.align(Alignment.BottomCenter).padding(16.dp, 0.dp, 16.dp, bottom + 14.dp).widthIn(max = 520.dp).fillMaxWidth(), 38.dp, backdrop, look.sheet, 18.dp) {
            Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 72.dp)
                    Column {
                        T(app.title, 21, weight = 700, lines = 1)
                        val to = work?.to?.takeIf { it.isNotEmpty() } ?: app.release?.version ?: app.installed ?: ""
                        val from = if (work != null) work.from else app.installed
                        T(if (from != null && from != to) "${app.show(from)} dan ${app.show(to)} ga" else app.show(to), 15, Modifier.padding(top = 4.dp), color = look.soft, lines = 1)
                    }
                }
                when {
                    work == null && !allowed -> {
                        T("Birinchi marta ruxsat kerak", 17, weight = 600)
                        T("Android sozlamalari ochiladi. U yerda Mr App Stone uchun ilova o‘rnatishga ruxsat bering va orqaga qayting.", 16, color = look.soft, lead = 1.45f)
                        BigButton("Ruxsat berish", Modifier.fillMaxWidth()) {
                            waiting = true
                            context.startActivity(store.installPermission())
                        }
                    }
                    work == null && app.status == Status.OPEN || work?.step == Step.DONE -> {
                        T("Tayyor", 32, weight = 700)
                        BigButton("Ochish", Modifier.fillMaxWidth()) { if (store.open(app)) close() else Toast.makeText(context, "Bu ilovani bosh ekrandan ochib bo‘lmaydi", Toast.LENGTH_SHORT).show() }
                        BigButton("Yopish", Modifier.fillMaxWidth(), look.pill, look.ink, onClick = close)
                    }
                    work == null || work.step == Step.FAILED -> {
                        T(if (work == null) "To‘xtatildi" else work.error, 17, weight = 600)
                        BigButton("Qayta urinish", Modifier.fillMaxWidth()) { store.install(listOf(app)) }
                        BigButton("Yopish", Modifier.fillMaxWidth(), look.pill, look.ink, onClick = close)
                    }
                    else -> Progress(work) { store.stop(app.repo) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Progress(w: Work, stop: () -> Unit) {
    val look = LocalLook.current
    val p by animateFloatAsState(w.progress, tween(200), label = "yuklash")
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            T(when (w.step) { Step.WAIT -> "Navbatda"; Step.DOWNLOAD -> "Yuklanmoqda"; Step.VERIFY -> "Tekshirilmoqda"; else -> "O‘rnatilmoqda" }, 16, weight = 600)
            T("${(w.progress * 100).toInt()}%", 32, weight = 700)
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(look.track)) {
            Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(look.accent))
        }
    }
    val n = w.step.ordinal
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Yangi versiya topildi" to 0, "Fayl yuklanmoqda" to 1, "Imzo tekshiriladi" to 2, "Telefonga o‘rnatiladi" to 3).forEach { (t, i) ->
            val done = i == 0 || i < n
            val now = i == n && i > 0
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(if (done || now) look.accent else look.track), contentAlignment = Alignment.Center) {
                    if (done) Glyph(Ic.OK, 15.dp, 3f, look.onAccent)
                    else Box(Modifier.size(if (now) 10.dp else 20.dp).clip(RoundedCornerShape(10.dp)).background(if (look.dark) Color(0xFF1C1C1F) else Color.White))
                }
                T(t, 16, weight = if (now) 600 else 400, color = if (done || now) look.ink else look.soft)
            }
        }
    }
    BigButton("To‘xtatish", Modifier.fillMaxWidth(), look.pill, look.ink, onClick = stop)
}

// ---------- qidiruv ----------

@Composable
private fun Field(value: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, focus: FocusRequester? = null, onChange: (String) -> Unit) {
    val look = LocalLook.current
    BasicTextField(
        value, onChange, modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(25.dp)).background(look.pill).padding(horizontal = 18.dp, vertical = 14.dp)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = hint },
        textStyle = TextStyle(color = look.ink, fontSize = 17.sp, fontFamily = Inter), singleLine = true, cursorBrush = SolidColor(look.accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false) else KeyboardOptions.Default,
        decorationBox = { inner -> Box { if (value.isEmpty()) T(hint, 17, color = look.soft, lines = 1); inner() } },
    )
}

/** Tutuq belgilari har xil yozilishi mumkin: solishtirishda tashlanadi. */
private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

@Composable
private fun SearchPage(store: Store, nav: Nav) {
    val look = LocalLook.current
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (q.isEmpty()) focus.requestFocus() }
    val list = plain(q).let { p -> if (p.isEmpty()) store.apps.toList() else store.apps.filter { p in plain(it.title + it.about + it.repo) } }
    Column(Modifier.fillMaxSize().padding(top = top + 14.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            RoundGlass(Ic.BACK, "Orqaga", null, tint = look.pill) { nav.back() }
            Field(q, "Ilova qidirish", Modifier.weight(1f), focus = focus) { q = it }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = bottom + maxOf(20.dp, WindowInsets.ime.asPaddingValues().calculateBottomPadding()))) {
            if (list.isEmpty()) T("“${q.trim()}” topilmadi. Boshqa nom bilan qidirib ko‘ring.", 16, Modifier.padding(horizontal = 20.dp), color = look.soft)
            else AppList(store, nav, list)
        }
    }
}

// ---------- sozlamalar ----------

@Composable
private fun SettingsPage(store: Store, nav: Nav) {
    val look = LocalLook.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, top + 14.dp, 20.dp, bottom + 24.dp + WindowInsets.ime.asPaddingValues().calculateBottomPadding()), Arrangement.spacedBy(12.dp)) {
        RoundGlass(Ic.BACK, "Orqaga", null, tint = look.pill) { nav.back() }
        T("Sozlamalar", 34, Modifier.semantics { heading() }, 800)

        Head("Mavzu")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.pill).padding(4.dp)) {
            listOf("auto" to "Telefondek", "light" to "Oq", "dark" to "Qora").forEach { (k, n) ->
                val on = store.theme == k
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) look.accent else Color.Transparent).press { store.changeTheme(k) }.semantics { selected = on }, contentAlignment = Alignment.Center) {
                    T(n, 15, weight = 600, color = if (on) look.onAccent else look.ink, lines = 1)
                }
            }
        }

        Head("Yangilanishlar")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.pill).press { store.changeAuto(!store.autoCheck) }.semantics(mergeDescendants = true) { selected = store.autoCheck }.padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("O‘zi tekshirib tursin", 17, weight = 600)
                T("Kuniga ikki marta qaraydi, yangi versiya chiqsa xabar beradi", 14, Modifier.padding(top = 2.dp), color = look.soft)
            }
            val x by animateFloatAsState(if (store.autoCheck) 1f else 0f, spring(.7f, 600f), label = "kalit")
            Box(Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(if (store.autoCheck) look.accent else look.track)) {
                Box(Modifier.offset(3.dp + 20.dp * x, 3.dp).size(26.dp).shadow(2.dp, RoundedCornerShape(13.dp)).background(Color.White, RoundedCornerShape(13.dp)))
            }
        }
        val self = store.self
        BigButton(
            if (self.status == Status.UPDATE) "Do‘konni ${self.show(self.release!!.version)} ga yangilash" else if (store.loading) "Tekshirilmoqda" else "Hozir tekshirish",
            Modifier.fillMaxWidth(), look.pill, look.accent,
        ) { if (self.status == Status.UPDATE) begin(store, listOf(self)) { nav.go(Page("install", self.repo)) } else store.refresh(true) }

        Head("GitHub kaliti")
        T(
            if (store.hasToken) "Kalit saqlangan. Yopiq repolardagi ilovalar ham ko‘rinadi."
            else "Yopiq repolardagi ilovalarni yuklash uchun, faqat repo egasiga kerak. GitHub’da faqat o‘qish (Contents: read-only) huquqli kalit yarating. U shu telefonda shifrlangan holda saqlanadi va faqat GitHub’ga yuboriladi.",
            15, color = look.soft, lead = 1.45f,
        )
        if (store.hasToken) {
            BigButton("Kalitni o‘chirish", Modifier.fillMaxWidth(), look.pill, look.ink) { store.changeToken("") }
        } else {
            var t by remember { mutableStateOf("") }
            Field(t, "Kalitni shu yerga qo‘ying", Modifier.fillMaxWidth(), secret = true) { v -> t = v.filter { it.isLetterOrDigit() || it == '_' } }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                BigButton("Yaratish", Modifier.weight(1f), look.pill, look.ink) {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/settings/personal-access-tokens/new"))) } catch (e: Exception) { Toast.makeText(context, "Brauzer topilmadi", Toast.LENGTH_SHORT).show() }
                }
                BigButton("Saqlash", Modifier.weight(1f)) { if (t.length >= 20) store.changeToken(t) else Toast.makeText(context, "Kalit to‘liq emas", Toast.LENGTH_SHORT).show() }
            }
        }

        Head("Yordam")
        BigButton("Kamchilik yozish", Modifier.fillMaxWidth(), look.pill, look.ink, Ic.PEN) { AppNotice.report(context as Activity) }
        T("Mr App Stone ${self.installed?.let { Ver.shown(it, true) } ?: ""}", 14, Modifier.fillMaxWidth().padding(top = 8.dp), color = look.soft, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Head(t: String) = T(t, 20, Modifier.padding(top = 12.dp).semantics { heading() }, 700)

