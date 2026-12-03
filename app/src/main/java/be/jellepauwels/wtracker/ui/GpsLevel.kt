package be.jellepauwels.wtracker.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import be.jellepauwels.wtracker.R

/** GPS quality from the accuracy of the last position: one colour, red (weak) to green (good). */
enum class GpsLevel(val color: Color, @StringRes val label: Int) {
    Searching(Color(0xFF9E9E9E), R.string.gps_quality_searching),
    Weak(Color(0xFFC62828), R.string.gps_quality_weak),
    Fair(Color(0xFFEF6C00), R.string.gps_quality_fair),
    Good(Color(0xFF2E7D32), R.string.gps_quality_good);

    companion object {
        const val GOOD_M = 10f
        const val FAIR_M = 25f

        fun of(accuracyM: Float?): GpsLevel = when {
            accuracyM == null -> Searching
            accuracyM <= GOOD_M -> Good
            accuracyM <= FAIR_M -> Fair
            else -> Weak
        }
    }
}
