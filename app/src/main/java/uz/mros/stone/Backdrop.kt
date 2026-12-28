package uz.mros.stone

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

// MROS Notes ilovasidagi Liquid Glass moduli: orqa fon xiralashadi va qirralarda linza kabi egiladi.

val glassSupported: Boolean get() = Build.VERSION.SDK_INT >= 31 && Tezlik.daraja < 2

@Stable
class Backdrop internal constructor(val layer: GraphicsLayer) {
    /** Coordinates of the source node (stable object; positions are read lazily at draw time). */
    internal var coords: LayoutCoordinates? = null
    internal var version by mutableIntStateOf(0)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

/** Marks the content that glass placed above it should refract. Put the background *after* this modifier. */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onPlaced {
        if (backdrop.coords !== it) {
            backdrop.coords = it
            backdrop.version += 1
        }
    }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/** Remembers a node's coordinates; its bounds are only computed when actually needed (on tap). */
class BoundsHolder {
    internal var coords: LayoutCoordinates? = null

    val rect: Rect
        get() {
            val c = coords
            return if (c != null && c.isAttached) c.boundsInRoot() else Rect.Zero
        }
}

fun Modifier.trackBounds(holder: BoundsHolder): Modifier =
    this.onPlaced { holder.coords = it }

/** Compile the lens shader once, up front, so the first glass button never stalls a frame. */
fun warmUpGlass() {
    if (Build.VERSION.SDK_INT >= 33) Api33.shader()
}

private const val LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float strength;
uniform float zoom;
uniform float chroma;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
}

half4 main(float2 coord) {
    float2 hs = size * 0.5;
    float2 p = coord - hs;
    float d = sdRoundRect(p, hs, radius);
    float t = clamp(1.0 + d / depth, 0.0, 1.0);
    float e = 1.5;
    float dx = sdRoundRect(p + float2(e, 0.0), hs, radius) - sdRoundRect(p - float2(e, 0.0), hs, radius);
    float dy = sdRoundRect(p + float2(0.0, e), hs, radius) - sdRoundRect(p - float2(0.0, e), hs, radius);
    float2 g = float2(dx, dy);
    float2 n = g / max(length(g), 0.0001);
    float k = t * t * t;
    float2 lo = float2(0.5, 0.5);
    float2 hi = size - float2(0.5, 0.5);
    float2 base = hs + p * zoom - n * (k * strength);
    float2 ca = n * (k * chroma);
    float4 cg = float4(content.eval(clamp(base, lo, hi)));
    float cr = float4(content.eval(clamp(base - ca, lo, hi))).r;
    float cb = float4(content.eval(clamp(base + ca, lo, hi))).b;
    float rim = smoothstep(0.55, 1.0, t);
    float3 col = float3(cr, cg.g, cb) * (1.0 + 0.12 * rim);
    col = min(col, float3(cg.a, cg.a, cg.a));
    return half4(float4(col, cg.a));
}
"""

private object GlassFx {
    fun build(
        size: IntSize,
        blurPx: Float,
        saturation: Float,
        cornerPx: Float?,
        depthPx: Float,
        strengthPx: Float,
        zoom: Float,
        chromaPx: Float,
        shader: Any?,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < 31) return null
        if (size.width <= 0 || size.height <= 0) return null
        val base = Api31.blurSaturate(blurPx.coerceAtLeast(1f), saturation)
        val lensed = if (cornerPx != null && shader != null && Build.VERSION.SDK_INT >= 33) {
            Api33.lens(shader, size.width.toFloat(), size.height.toFloat(), cornerPx, depthPx, strengthPx, zoom, chromaPx, base)
        } else {
            null
        }
        return (lensed ?: base).asComposeRenderEffect()
    }
}

@RequiresApi(31)
private object Api31 {
    fun blurSaturate(blurPx: Float, saturation: Float): android.graphics.RenderEffect {
        val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        if (saturation == 1f) return blur
        val cm = ColorMatrix()
        cm.setSaturation(saturation)
        return android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm), blur)
    }
}

@RequiresApi(33)
private object Api33 {
    // One compiled shader for the whole app. Uniforms are copied into each RenderEffect
    // when it is created, so every glass element can safely reuse it.
    private var shared: RuntimeShader? = null
    private var failed = false

    fun shader(): Any? {
        if (failed) return null
        val s = shared
        if (s != null) return s
        val created: RuntimeShader? = try {
            RuntimeShader(LENS_SHADER)
        } catch (t: Throwable) {
            null
        }
        if (created == null) failed = true else shared = created
        return created
    }

    fun lens(
        shaderAny: Any,
        w: Float,
        h: Float,
        corner: Float,
        depth: Float,
        strength: Float,
        zoom: Float,
        chroma: Float,
        input: android.graphics.RenderEffect,
    ): android.graphics.RenderEffect? = try {
        val s = shaderAny as RuntimeShader
        s.setFloatUniform("size", w, h)
        s.setFloatUniform("radius", corner.coerceAtMost(minOf(w, h) / 2f))
        s.setFloatUniform("depth", depth.coerceAtLeast(1f))
        s.setFloatUniform("strength", strength)
        s.setFloatUniform("zoom", zoom)
        s.setFloatUniform("chroma", chroma)
        val lens = android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content")
        android.graphics.RenderEffect.createChainEffect(lens, input)
    } catch (t: Throwable) {
        null
    }
}

/** Draws the backdrop under this element, blurred (and lensed). Renders nothing below Android 12. */
@Composable
fun BackdropLayer(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    blur: Dp = 14.dp,
    saturation: Float = 1.6f,
    lensCorner: Dp? = null,
    lensDepth: Dp = 18.dp,
    lensStrength: Dp = 12.dp,
    lensZoom: Float = 1f,
    lensChroma: Dp = 0.dp,
) {
    if (!glassSupported) return
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val me = remember { BoundsHolder() }
    var placed by remember { mutableIntStateOf(0) }
    val wantsLens = lensCorner != null && Tezlik.daraja == 0
    val shader: Any? = remember(wantsLens) {
        if (wantsLens && Build.VERSION.SDK_INT >= 33) Api33.shader() else null
    }
    val effect = remember(size, blur, saturation, lensCorner, lensDepth, lensStrength, lensZoom, lensChroma, shader, density) {
        with(density) {
            GlassFx.build(
                size = size,
                blurPx = blur.toPx(),
                saturation = saturation,
                cornerPx = lensCorner?.toPx(),
                depthPx = lensDepth.toPx(),
                strengthPx = lensStrength.toPx(),
                zoom = lensZoom,
                chromaPx = lensChroma.toPx(),
                shader = shader,
            )
        }
    }
    Box(
        modifier
            .onSizeChanged { size = it }
            .onPlaced {
                me.coords = it
                placed += 1
            }
            .graphicsLayer {
                renderEffect = effect
                clip = true
            }
            .drawBehind {
                // subscribe to (re)placement of this node and of the source
                if (placed < 0 || backdrop.version < 0) return@drawBehind
                val src = backdrop.coords
                val mine = me.coords
                if (src != null && mine != null && src.isAttached && mine.isAttached) {
                    // relative offset in local space: stays correct while ancestors scale or move
                    val o = mine.localPositionOf(src, Offset.Zero)
                    translate(o.x, o.y) {
                        drawLayer(backdrop.layer)
                    }
                }
            },
    )
}

