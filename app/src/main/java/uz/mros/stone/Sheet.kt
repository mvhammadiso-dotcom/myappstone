package uz.mros.stone

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val RUN = listOf(Step.DOWNLOAD, Step.INSTALL)

private fun title(w: Work) = when (w.step) {
    Step.WAIT -> "Navbatda"
    Step.INSTALL -> "O‘rnatilmoqda"
    else -> "Ilova yuklanmoqda"
}

/** Pastdan chiqadigan kichik o'rnatish oynasi. Chetiga bosilsa, pastga tortilsa yoki orqaga qaytilsa yig'iladi, yuklash davom etadi. */
@Composable
fun InstallSheet(store: Store, backdrop: Backdrop, askNotifications: () -> Unit) {
    val open = store.sheet?.let(store::app)
    var last by remember { mutableStateOf<App?>(null) }
    if (open != null) last = open
    val close = {
        store.sheet?.let(store::clear)
        store.sheet = null
    }
    // Navbatdagi keyingi ilovaga o'zi o'tadi
    val next = store.works.entries.firstOrNull { (k, v) -> k != store.sheet && v.step in RUN }?.key
    val doneNow = store.sheet?.let { store.works[it]?.step } == Step.DONE
    LaunchedEffect(doneNow, next) {
        if (doneNow && next != null) store.sheet = next else if (doneNow) askNotifications()
    }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        AnimatedVisibility(open != null, Modifier.matchParentSize(), fadeIn(tween(220)), fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))
                    .clickable(remember { MutableInteractionSource() }, null, onClick = close).semantics { contentDescription = "Oynani yig‘ish" },
            )
        }
        AnimatedVisibility(open != null, enter = slideInVertically(spring(.86f, 420f)) { it }, exit = slideOutVertically(tween(240)) { it }) {
            BackHandler(open != null, close)
            last?.let { Sheet(store, it, backdrop, close) }
        }
    }
}

@Composable
private fun Sheet(store: Store, app: App, backdrop: Backdrop, close: () -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
    val work = store.works[app.repo]
    var waiting by rememberSaveable { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(store.canInstall()) }
    // Ruxsat berib qaytilganda o'zi davom etadi
    LifecycleResumeEffect(app.repo) {
        allowed = store.canInstall()
        if (waiting && allowed) {
            waiting = false
            store.install(store.asked.ifEmpty { listOf(app) })
            store.asked = emptyList()
        }
        onPauseOrDispose { }
    }
    val scope = rememberCoroutineScope()
    val y = remember { Animatable(0f) }
    val drag = rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d).coerceAtLeast(0f)) } }
    Glass(
        Modifier.offset { IntOffset(0, y.value.roundToInt()) }.padding(8.dp, 0.dp, 8.dp, bottom + 8.dp).widthIn(max = 520.dp).fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, null) { }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (y.value > 180f || v > 1400f) close() else y.animateTo(0f, spring(.8f, 500f)) }),
        36.dp, backdrop, look.sheet, 18.dp,
    ) {
        Column(Modifier.fillMaxWidth().animateContentSize(spring(.9f, 600f)).padding(20.dp, 8.dp, 20.dp, 20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(38.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(look.track))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                AppIcon(app, 64.dp)
                Column(Modifier.weight(1f)) {
                    T(app.title, 20, weight = 700, lines = 1)
                    val to = work?.to?.takeIf { it.isNotEmpty() } ?: app.release?.version ?: app.installed.orEmpty()
                    T(app.change(if (work != null) work.from else app.installed, to), 15, Modifier.padding(top = 3.dp), color = look.soft, lines = 1)
                }
                if (work?.step == Step.DONE || work == null && app.status == Status.OPEN) Box(Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0xFF1E9E45)).semantics { contentDescription = "Tayyor" }, Alignment.Center) { Glyph(Ic.OK, 20.dp, 3f, Color.White) }
            }
            when {
                work == null && app.status == Status.OPEN || work?.step == Step.DONE ->
                    BigButton("Ochish", Modifier.fillMaxWidth()) { if (store.open(app)) close() else Toast.makeText(context, "Bu ilovani bosh ekrandan ochib bo‘lmaydi", Toast.LENGTH_SHORT).show() }
                work == null && !allowed -> {
                    T("Birinchi marta ruxsat kerak. Android sozlamalari ochiladi: Mr App Stone uchun ruxsatni yoqing va orqaga qayting.", 15, color = look.soft, lead = 1.4f)
                    BigButton("Ruxsat berish", Modifier.fillMaxWidth()) {
                        waiting = true
                        context.startActivity(store.installPermission())
                    }
                }
                work == null -> BigButton(if (store.ready(app.repo) || app.status == Status.INSTALL) "O‘rnatish" else "Yangilash", Modifier.fillMaxWidth()) { store.install(listOf(app)) }
                work.step == Step.FAILED -> {
                    T(work.error, 16, Modifier.fillMaxWidth(), 600)
                    BigButton("Qayta urinish", Modifier.fillMaxWidth()) { store.install(listOf(app)) }
                }
                else -> {
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            T(title(work), 16, weight = 600)
                            if (work.step == Step.DOWNLOAD) T("${(work.progress * 100).toInt()}%", 16, weight = 600, color = look.soft)
                        }
                        Bar(work.progress)
                    }
                    if (work.step != Step.INSTALL) BigButton("To‘xtatish", Modifier.fillMaxWidth(), look.pill, look.ink) { store.stop(app.repo) }
                }
            }
        }
    }
}

@Composable
private fun Bar(progress: Float) {
    val look = LocalLook.current
    val p by animateFloatAsState(progress, tween(200), label = "yuklash")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.track)) {
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.accent))
    }
}

/** Oyna yig'ilganda yuklash pastdagi menyu ustida ko'rinib turadi, bosilsa qayta ochiladi. */
@Composable
fun BoxScope.MiniBar(store: Store, backdrop: Backdrop) {
    val run = store.works.entries.firstOrNull { it.value.step in RUN }
    val app = run?.key?.let(store::app)
    var last by remember { mutableStateOf<Pair<App, Work>?>(null) }
    if (run != null && app != null) last = app to run.value
    AnimatedVisibility(
        app != null && store.sheet == null, Modifier.align(Alignment.BottomCenter).padding(16.dp, 0.dp, 16.dp, bottom + 84.dp).widthIn(max = 520.dp).fillMaxWidth(),
        fadeIn() + slideInVertically { it }, fadeOut() + slideOutVertically { it },
    ) {
        val (a, w) = last ?: return@AnimatedVisibility
        Glass(Modifier.fillMaxWidth().height(60.dp), 30.dp, backdrop, onClick = { store.sheet = a.repo }, label = "${a.title}: ${title(w)}") {
            Row(Modifier.fillMaxWidth().padding(12.dp, 0.dp, 18.dp, 0.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                AppIcon(a, 40.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    T("${a.title}: ${title(w).lowercase()}", 14, weight = 600, lines = 1)
                    Bar(w.progress)
                }
            }
        }
    }
}
