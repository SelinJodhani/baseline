package app.baseline.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.baseline.insight.Level

// Used when wallpaper colours are off (or before Android 12): quiet violet greys, so the health colours carry the page.
// In both, surfaceContainerLow is the card: white on a light page, one step above the page in the dark.
private val Light = lightColorScheme(
    primary = Color(0xFF67508F), onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DBF8), onPrimaryContainer = Color(0xFF22123C),
    secondary = Color(0xFF635B70), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6DBF8), onSecondaryContainer = Color(0xFF22123C),
    tertiary = Color(0xFF7E525F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E2), onTertiaryContainer = Color(0xFF31101C),
    background = Color(0xFFF8F7FB), onBackground = Color(0xFF1C1A20),
    surface = Color(0xFFF8F7FB), onSurface = Color(0xFF1C1A20),
    surfaceVariant = Color(0xFFE6E2EC), onSurfaceVariant = Color(0xFF4B4652),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEFECF4), surfaceContainerHigh = Color(0xFFEAE7F0),
    surfaceContainerHighest = Color(0xFFE6E2EC),
    outline = Color(0xFF6F6976), outlineVariant = Color(0xFFD3CDDB),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFD5BDF5), onPrimary = Color(0xFF3A2656),
    primaryContainer = Color(0xFF514069), onPrimaryContainer = Color(0xFFEADFF5),
    secondary = Color(0xFFCDC2DB), onSecondary = Color(0xFF342D40),
    secondaryContainer = Color(0xFF443A4E), onSecondaryContainer = Color(0xFFEADFF5),
    tertiary = Color(0xFFF0B8C7), onTertiary = Color(0xFF4A2531),
    tertiaryContainer = Color(0xFF643B47), onTertiaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF100E12), onBackground = Color(0xFFEBE4ED),
    surface = Color(0xFF100E12), onSurface = Color(0xFFEBE4ED),
    surfaceVariant = Color(0xFF3A343F), onSurfaceVariant = Color(0xFFCBC3CF),
    surfaceContainerLowest = Color(0xFF0B090D), surfaceContainerLow = Color(0xFF1B181E),
    surfaceContainer = Color(0xFF201C24), surfaceContainerHigh = Color(0xFF28232C),
    surfaceContainerHighest = Color(0xFF2F2A34),
    outline = Color(0xFF9D95A2), outlineVariant = Color(0xFF3A343F),
)

internal val ColorScheme.isLight: Boolean get() = surface.luminance() > .5f

/**
 * Semantic health colours (green good, amber caution, red rest, indigo sleep, …), each harmonised toward the
 * wallpaper's primary colour the way Material does it: the hue turns up to 15° toward the primary, lightness and
 * colourfulness stay. So they still read as green / amber / red, but belong to a brown or blue phone.
 */
@Immutable
data class HealthColors(
    val great: Color, val good: Color, val fair: Color, val low: Color, val neutral: Color,
    val deep: Color, val light: Color, val rem: Color, val awake: Color,
    val heart: Color, val hrv: Color, val steps: Color, val sleep: Color, val stress: Color, val oxygen: Color,
) {
    fun of(level: Level): Color = when (level) {
        Level.Great -> great; Level.Good -> good; Level.Fair -> fair; Level.Low -> low; Level.Unknown -> neutral
    }
}

private fun healthColors(scheme: ColorScheme, dark: Boolean): HealthColors {
    fun h(c: Color) = Harmonize.toward(c, scheme.primary)
    return if (dark) HealthColors(
        great = h(Color(0xFF5EE6B4)), good = h(Color(0xFF93E08C)), fair = h(Color(0xFFFFC46B)), low = h(Color(0xFFFF8A7A)),
        neutral = scheme.outline,
        deep = h(Color(0xFF7C8CFF)), light = h(Color(0xFF8FC7FF)), rem = h(Color(0xFFD59CFF)), awake = h(Color(0xFFFFB38A)),
        heart = h(Color(0xFFFF8F9A)), hrv = h(Color(0xFF6FE3C1)), steps = h(Color(0xFFFFC46B)), sleep = h(Color(0xFFA3ADFF)),
        stress = h(Color(0xFFFFA36C)), oxygen = h(Color(0xFF7FD4FF)),
    ) else HealthColors(
        // Dark enough to be read as text on a white card.
        great = h(Color(0xFF0B8266)), good = h(Color(0xFF2F7D32)), fair = h(Color(0xFFA86A00)), low = h(Color(0xFFC93A2E)),
        neutral = scheme.outline,
        deep = h(Color(0xFF4655D9)), light = h(Color(0xFF5B9EE8)), rem = h(Color(0xFFA35BD9)), awake = h(Color(0xFFE8834F)),
        heart = h(Color(0xFFCF3A4E)), hrv = h(Color(0xFF0B8266)), steps = h(Color(0xFFA86A00)), sleep = h(Color(0xFF5865D6)),
        stress = h(Color(0xFFB85416)), oxygen = h(Color(0xFF1878AE)),
    )
}

val LocalHealthColors = staticCompositionLocalOf { healthColors(Light, false) }

object Brand {
    val health: HealthColors @Composable get() = LocalHealthColors.current
}

private val BaselineShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun BaselineTheme(mode: String = "system", dynamic: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx)
            // The wallpaper's lightest tone for cards, so they lift off the page as they do in the built-in palette.
            else dynamicLightColorScheme(ctx).let { it.copy(surfaceContainerLow = it.surfaceContainerLowest) }
        dark -> Dark
        else -> Light
    }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val health = remember(scheme, dark) { healthColors(scheme, dark) }
    CompositionLocalProvider(LocalHealthColors provides health) {
        MaterialTheme(colorScheme = scheme, typography = BaselineTypography, shapes = BaselineShapes, content = content)
    }
}

/**
 * Material's colour harmonisation (as in material-color-utilities' Blend.harmonize), done in OKLCH: rotate the
 * hue toward [source] by half the difference, at most 15°, keeping lightness and chroma.
 */
internal object Harmonize {
    fun toward(design: Color, source: Color): Color {
        val (l, c, h) = toOklch(design)
        val (_, sc, sh) = toOklch(source)
        if (c < 0.02f || sc < 0.02f) return design // greys have no hue to move
        var diff = sh - h
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        val turn = kotlin.math.min(kotlin.math.abs(diff) * 0.5f, 15f) * kotlin.math.sign(diff)
        return fromOklch(l, c, (h + turn + 360f) % 360f, design.alpha)
    }

    private fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    private fun gam(v: Float) = (if (v <= 0.0031308f) 12.92f * v else (1.055f * Math.pow(v.toDouble(), 1 / 2.4) - 0.055f).toFloat()).coerceIn(0f, 1f)

    private fun toOklch(c: Color): Triple<Float, Float, Float> {
        val r = lin(c.red); val g = lin(c.green); val b = lin(c.blue)
        val l = Math.cbrt((0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b).toDouble()).toFloat()
        val m = Math.cbrt((0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b).toDouble()).toFloat()
        val s = Math.cbrt((0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b).toDouble()).toFloat()
        val L = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s
        val A = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
        val B = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
        val h = (Math.toDegrees(kotlin.math.atan2(B, A).toDouble()).toFloat() + 360f) % 360f
        return Triple(L, kotlin.math.sqrt(A * A + B * B), h)
    }

    private fun fromOklch(L: Float, C: Float, H: Float, alpha: Float): Color {
        val hr = Math.toRadians(H.toDouble())
        val A = (C * kotlin.math.cos(hr)).toFloat(); val B = (C * kotlin.math.sin(hr)).toFloat()
        val l = (L + 0.3963377774f * A + 0.2158037573f * B).let { it * it * it }
        val m = (L - 0.1055613458f * A - 0.0638541728f * B).let { it * it * it }
        val s = (L - 0.0894841775f * A - 1.2914855480f * B).let { it * it * it }
        val r = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s
        val g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s
        val b = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
        return Color(gam(r), gam(g), gam(b), alpha)
    }
}
