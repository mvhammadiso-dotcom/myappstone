package uz.mros.stone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
class Look(
    val dark: Boolean,
    val bg: Color,
    val ink: Color,
    val soft: Color,
    val line: Color,
    val pill: Color,
    val accent: Color,
    /** Asosiy rang ustidagi yozuv. */
    val onAccent: Color,
    val picked: Color,
    val track: Color,
    val bar: Color,
    val sheet: Color,
    val rim: Color,
    val shade: Color,
)

val White = Look(
    false, Color.White, Color.Black, Color(0xFF66666B), Color(0x2E3C3C43), Color(0xFFEEEEF0), Color(0xFF0063D6), Color.White,
    Color(0x12000000), Color(0x1F000000), Color(0xB8FFFFFF), Color(0xD1FFFFFF), Color(0xF2FFFFFF), Color(0x40000000),
)
val Black = Look(
    true, Color.Black, Color.White, Color(0xFFA0A0A8), Color(0x2BFFFFFF), Color(0xFF2A2A2E), Color(0xFF5CB0FF), Color.Black,
    Color(0x29FFFFFF), Color(0x2EFFFFFF), Color(0xAD18181B), Color(0xD11C1C1F), Color(0x80FFFFFF), Color(0x99000000),
)
val LocalLook = staticCompositionLocalOf { White }

@OptIn(ExperimentalTextApi::class)
val Inter = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

@Composable
fun T(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    weight: Int = 400,
    color: Color = LocalLook.current.ink,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
    lead: Float = 1.25f,
) = BasicText(
    text, modifier,
    TextStyle(
        color = color, fontSize = size.sp, fontWeight = FontWeight(weight), fontFamily = Inter, textAlign = align,
        lineHeight = (size * lead).sp, letterSpacing = if (size >= 26) (-0.03).em else if (size >= 19) (-0.02).em else if (size >= 17) (-0.01).em else 0.em,
    ),
    maxLines = lines, overflow = TextOverflow.Ellipsis,
)

/** 24x24 chiziqli belgilar. */
object Ic {
    const val PERSON = "M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0zM4.500 20c.8-4 3.700-6 7.500-6s6.700 2 7.500 6"
    const val PHOTO = "M6.500 5h11a2.500 2.500 0 0 1 2.500 2.500v9a2.500 2.500 0 0 1-2.500 2.500h-11a2.500 2.500 0 0 1-2.500-2.500v-9A2.500 2.500 0 0 1 6.500 5zM4.500 16l4.500-4.500 4 4 2.500-2.500 4 4M16.500 9a1 1 0 1 1-2 0a1 1 0 1 1 2 0z"
    const val STAR = "M12 3.5l2.6 5.4 5.9 .8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9L3.5 9.700l5.9-.8z"
    const val GRID = "M6 4h2.500a2 2 0 0 1 2 2v2.500a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM15.500 4H18a2 2 0 0 1 2 2v2.500a2 2 0 0 1-2 2h-2.500a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM6 13.500h2.500a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-2.500a2 2 0 0 1 2-2zM15.500 13.500H18a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2h-2.500a2 2 0 0 1-2-2v-2.500a2 2 0 0 1 2-2z"
    const val DOWN = "M12 4v11M7.500 11l4.500 4.500L16.500 11M5 20h14"
    const val SEARCH = "M17.500 11a6.500 6.500 0 1 1-13 0a6.500 6.500 0 1 1 13 0zM20 20l-4.300-4.300"
    const val CLOSE = "M6.500 6.500l11 11M17.500 6.500l-11 11"
    const val OK = "M5.500 12.500l4.500 4.500 8.500-10"
    const val BACK = "M14.500 5l-7 7 7 7"
    const val NEXT = "M9 5l7 7-7 7"
    const val PEN = "M5 19l1-4L16 5l3 3L9 18z"
    const val SHARE = "M12 15V4M8 7.500l4-4 4 4M6 11v8h12v-8"
    const val GEAR = "M4 7h9M17 7h3M4 17h3M11 17h9M17 7a2 2 0 1 1-4 0a2 2 0 1 1 4 0zM11 17a2 2 0 1 1-4 0a2 2 0 1 1 4 0z"
    const val LOCK = "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2zM8 11V8a4 4 0 0 1 8 0v3"
}

@Composable
fun Glyph(path: String, size: Dp = 24.dp, stroke: Float = 2f, color: Color = LocalLook.current.ink, fill: Boolean = false, modifier: Modifier = Modifier) {
    val p = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            if (fill) drawPath(p, color, style = Fill)
            drawPath(p, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Suyuq shisha: ostidagi rasm linzada egiladi, ustida yorug' qirra. Android 12 dan pastda zichroq fon. */
@Composable
fun Glass(
    modifier: Modifier,
    corner: Dp,
    backdrop: Backdrop?,
    tint: Color = LocalLook.current.bar,
    blur: Dp = 7.dp,
    rim: Color = LocalLook.current.rim,
    onClick: (() -> Unit)? = null,
    label: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val look = LocalLook.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && onClick != null) 1.06f else 1f, spring(0.45f, 420f), label = "shisha")
    val live = backdrop != null && glassSupported
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .graphicsLayer { scaleX = s; scaleY = s }
            .shadow(14.dp, shape, clip = false, ambientColor = look.shade, spotColor = look.shade)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(src, null, role = Role.Button, onClickLabel = label, onClick = onClick) else Modifier)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (live) BackdropLayer(backdrop!!, Modifier.matchParentSize(), blur = blur, saturation = 1.5f, lensCorner = corner, lensDepth = 16.dp, lensStrength = 14.dp, lensChroma = 1.2.dp)
        Box(
            Modifier.matchParentSize().drawWithCache {
                val w = 1.4.dp.toPx()
                val r = minOf(corner.toPx(), size.minDimension / 2f)
                val edge = Brush.linearGradient(0f to rim, 0.4f to rim.copy(alpha = rim.alpha * .15f), 0.6f to rim.copy(alpha = rim.alpha * .15f), 1f to rim, start = Offset.Zero, end = Offset(size.width, size.height))
                val glow = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (look.dark) .07f else .3f), Color.Transparent))
                val body = if (live) tint else tint.copy(alpha = maxOf(tint.alpha, .96f))
                onDrawBehind {
                    drawRect(body)
                    drawRoundRect(glow, cornerRadius = CornerRadius(r))
                    drawRoundRect(edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w))
                }
            },
        )
        content()
    }
}

@Composable
fun RoundGlass(icon: String, label: String, backdrop: Backdrop?, modifier: Modifier = Modifier, tint: Color = LocalLook.current.bar, ink: Color = LocalLook.current.ink, onClick: () -> Unit) =
    Glass(modifier.size(44.dp), 22.dp, backdrop, tint, 3.dp, onClick = onClick, label = label) { Glyph(icon, 22.dp, 2.3f, ink) }

/** Bosiladigan har qanday joy: 44 dp dan kichik bo'lmasin. */
@Composable
fun Modifier.press(label: String? = null, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val a by animateFloatAsState(if (down) 0.62f else 1f, label = "bosish")
    return this.graphicsLayer { alpha = a }.clickable(src, null, enabled, label, Role.Button, onClick)
}

@Composable
fun Pill(text: String, bg: Color, ink: Color, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 44.dp).press(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(17.dp)).background(bg).padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            T(text, 14, weight = 700, color = ink, lines = 1)
        }
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, bg: Color = LocalLook.current.accent, ink: Color = LocalLook.current.onAccent, icon: String? = null, height: Dp = 52.dp, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        modifier.heightIn(min = height).clip(RoundedCornerShape(height / 2)).press(onClick = onClick).background(bg).padding(horizontal = 24.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, 20.dp, 2f, ink, modifier = Modifier.padding(end = 8.dp))
        T(text, 17, weight = 650, color = ink, lines = 1)
    }
}

// ---------- rasmlar ----------

/** Rasm manzili: do'kon ichidagi nusxasi va repodagi fayli. */
@Immutable
data class Pic(val asset: String?, val repo: String, val file: String)

fun App.pics(dark: Boolean, found: List<String> = emptyList()): List<Pic> {
    val k = known ?: return found.map { Pic(null, repo, it) }
    return k.shots.mapIndexed { i, f ->
        val d = if (dark) k.darkShots[i + 1] else null
        if (d != null) Pic("ilova/${k.id}/${i + 1}d.webp", repo, "$d.png") else Pic("ilova/${k.id}/${i + 1}.webp", repo, "$f.png")
    }
}

private object Images {
    val cache = object : LruCache<String, Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    fun file(f: File, want: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        var s = 1
        while (o.outWidth / (s * 2) >= want) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }
}

/** Avval ichki nusxa, fresh bo'lsa keyin repodagi eng yangi rasm. */
@Composable
fun rememberPic(pic: Pic?, fresh: Boolean): ImageBitmap? {
    val context = LocalContext.current
    val key = pic?.let { it.repo + "/" + it.file }
    var bmp by remember(key) { mutableStateOf(key?.let { Images.cache.get("n:$it") ?: Images.cache.get("a:$it") }) }
    LaunchedEffect(key, fresh) {
        if (pic == null) return@LaunchedEffect
        if (bmp == null && pic.asset != null) {
            bmp = withContext(Dispatchers.IO) {
                try { context.assets.open(pic.asset).use { BitmapFactory.decodeStream(it) } } catch (e: java.io.IOException) { null }
            }?.also { Images.cache.put("a:$key", it) }
        }
        if (fresh && Images.cache.get("n:$key") == null) {
            val store = Store.get(context)
            val b = withContext(Dispatchers.IO) { store.github.shotFile(pic.repo, pic.file)?.let { Images.file(it, 540) } }
            if (b != null) {
                Images.cache.put("n:$key", b)
                bmp = b
            }
        }
    }
    return remember(bmp) { bmp?.asImageBitmap() }
}

@Composable
fun AppIcon(app: App, size: Dp, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(size * .235f)
    val id = app.known?.id
    val key = "icon:" + app.repo + (if (id == "kb" && look.dark) "d" else "") + app.installed
    var bmp by remember(key) { mutableStateOf(Images.cache.get(key)) }
    LaunchedEffect(key) {
        if (bmp == null) bmp = withContext(Dispatchers.IO) {
            try {
                if (id != null) {
                    context.assets.open("ilova/$id/" + (if (id == "kb" && look.dark) "icon-d.webp" else "icon.webp")).use { BitmapFactory.decodeStream(it) }
                } else {
                    // Yangi ilova: telefonga o'rnatilgan bo'lsa o'z ikonkasi
                    val pkg = app.pkg ?: return@withContext null
                    val d = context.packageManager.getApplicationIcon(pkg)
                    val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(b)
                    if (d is android.graphics.drawable.AdaptiveIconDrawable) {
                        for (l in listOfNotNull(d.background, d.foreground)) { l.setBounds(-64, -64, 320, 320); l.draw(c) }
                    } else { d.setBounds(0, 0, 256, 256); d.draw(c) }
                    b
                }
            } catch (e: Exception) { null }
        }?.also { Images.cache.put(key, it) }
    }
    Box(modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(Color(app.to), Color(app.from)))).border(.5.dp, look.line, shape), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(remember(b) { b.asImageBitmap() }, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else if (id == null) T(app.title.take(1).uppercase(), (size.value * .45f).toInt(), weight = 700, color = Color.White)
    }
}

/** Ilova ekrani: telefon ko'rinishidagi yumaloq rasm. */
@Composable
fun Shot(pic: Pic?, width: Dp, label: String?, modifier: Modifier = Modifier, frame: Dp = 0.dp, fresh: Boolean = false) {
    val look = LocalLook.current
    val img = rememberPic(pic, fresh)
    val shape = RoundedCornerShape(width * .115f)
    Box(
        modifier.width(width).aspectRatio(1080f / 2400f)
            .then(if (frame > 0.dp) Modifier.shadow(18.dp, shape).background(Color(0xFF0B0B0D), shape).padding(frame) else Modifier)
            .clip(RoundedCornerShape((width - frame * 2) * .1f)).background(look.pill)
            .then(if (frame > 0.dp) Modifier else Modifier.border(1.dp, look.line, shape)),
    ) {
        if (img != null) Image(img, label, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
    }
}
