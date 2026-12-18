package app.khairiyat.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import app.khairiyat.R
import app.khairiyat.data.Accessibility

/** The colours from the design. */
@Immutable
data class KColors(
    val yellow: Color = Color(0xFFFFC629),
    val navy: Color = Color(0xFF1B2260),
    val navySoft: Color = Color(0xFF333C8F),
    val lilac: Color = Color(0xFFECEDF7),
    val muted: Color = Color(0xFF474D7A),
    val off: Color = Color(0xFF9EA3C6),
    val crimson: Color = Color(0xFFC9205A),
    val crimsonDeep: Color = Color(0xFF9E1745),
    val blue: Color = Color(0xFF2F6BFF),
    val radar1: Color = Color(0xFFD6DFFC),
    val radar2: Color = Color(0xFFE1E8FD),
    val radar3: Color = Color(0xFFEDF1FE),
    val paleYellow: Color = Color(0xFFFFE7A3),
    val white: Color = Color.White,
    val green: Color = Color(0xFF1E8E5A),
) {
    companion object {
        /** "High contrast: black and white, stronger lines". */
        val Contrast = KColors(
            yellow = Color.White, navy = Color.Black, navySoft = Color.Black, lilac = Color(0xFFF2F2F2),
            muted = Color.Black, off = Color(0xFF6B6B6B), crimson = Color(0xFFB00020), crimsonDeep = Color.Black,
            blue = Color.Black, radar1 = Color(0xFFDDDDDD), radar2 = Color(0xFFE9E9E9), radar3 = Color(0xFFF5F5F5),
            paleYellow = Color(0xFFEEEEEE),
        )
    }
}

val Baloo = FontFamily(Font(R.font.baloo_bold, FontWeight.Bold), Font(R.font.baloo_extrabold, FontWeight.ExtraBold))
val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal), Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold), Font(R.font.figtree_bold, FontWeight.Bold),
)

@Immutable
data class KType(val bold: Boolean) {
    private val body = if (bold) FontWeight.SemiBold else FontWeight.Medium
    val hero = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 44.sp)
    val h1 = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 36.sp)
    val h2 = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 28.sp)
    val title = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)
    val body1 = TextStyle(fontFamily = Figtree, fontWeight = body, fontSize = 18.sp, lineHeight = 25.sp)
    val small = TextStyle(fontFamily = Figtree, fontWeight = body, fontSize = 16.sp, lineHeight = 21.sp)
    val button = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 21.sp)
}

val LocalK = staticCompositionLocalOf { KColors() }
val LocalKType = staticCompositionLocalOf { KType(true) }
val LocalAccess = staticCompositionLocalOf { Accessibility() }

object K {
    val c: KColors @Composable get() = LocalK.current
    val t: KType @Composable get() = LocalKType.current
    val access: Accessibility @Composable get() = LocalAccess.current
}

@Composable
fun KhairiyatTheme(access: Accessibility, content: @Composable () -> Unit) {
    val colors = if (access.highContrast) KColors.Contrast else KColors()
    val d = LocalDensity.current
    // Small, medium, large: on top of the phone's own font size.
    val scale = listOf(0.9f, 1.0f, 1.15f)[access.textSize.coerceIn(0, 2)]
    CompositionLocalProvider(
        LocalK provides colors,
        LocalKType provides KType(access.bold),
        LocalAccess provides access,
        LocalDensity provides Density(d.density, d.fontScale * scale),
    ) {
        MaterialTheme(
            colorScheme = lightColorScheme(primary = colors.navy, onPrimary = Color.White, secondary = colors.yellow, background = colors.yellow),
            content = content,
        )
    }
}
