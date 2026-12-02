package be.jellepauwels.wtracker.ui.theme

import androidx.compose.ui.graphics.Color
import be.jellepauwels.wtracker.map.MapColors

/** The route colours of [MapColors], for buttons and other UI. */
object TrackColors {
    val recorded = Color(android.graphics.Color.parseColor(MapColors.RECORDED_TRACK))
    val imported = Color(android.graphics.Color.parseColor(MapColors.IMPORTED_ROUTE))
}
