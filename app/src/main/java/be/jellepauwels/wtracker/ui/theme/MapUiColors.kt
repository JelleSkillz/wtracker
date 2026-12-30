package be.jellepauwels.wtracker.ui.theme

import androidx.compose.ui.graphics.Color
import be.jellepauwels.wtracker.map.MapColors

/** Compose colours for map overlays, scale bar and legend, derived from [MapColors]. */
object MapUiColors {
    val badgeBackground = Color(0xB3FFFFFF)
    val badgeText = Color(0xFF333333)
    val badgeSubtleText = Color(0xFF444444)

    val pillBackground = Color(0xF5FCFCFA)
    val pillBorder = Color(0x1A000000)
    val pillDivider = Color(0x14000000)
    val pillFooter = Color(0x09000000)
    val pillText = Color(0xFF181818)
    val pillMutedText = Color(0xFF666666)
    val pillButtonBorder = Color(0x24000000)

    val contour = Color(android.graphics.Color.parseColor(MapColors.CONTOUR))
    val reliefSampleLight = Color(android.graphics.Color.parseColor(MapColors.RELIEF_SAMPLE_LIGHT))
    val reliefSampleDark = Color(android.graphics.Color.parseColor(MapColors.RELIEF_SAMPLE_DARK))
    val peak = Color(android.graphics.Color.parseColor(MapColors.PEAK))
}
