package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.MapColors

/** A hiking route from routes.pmtiles: number (e.g. "GR 5"), name and network (iwn/nwn/rwn). */
data class RouteInfo(val ref: String?, val name: String?, val network: String?)

/** Small card with the routes under the finger. Tap to close. */
@Composable
fun RouteCard(routes: List<RouteInfo>, onClose: () -> Unit, modifier: Modifier = Modifier) {
    ElevatedCard(onClick = onClose, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            routes.forEachIndexed { i, r ->
                if (i > 0) androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
                Text(r.ref ?: r.name ?: "–", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = RED)
                if (r.name != null && r.name != r.ref) Text(r.name, style = MaterialTheme.typography.bodyMedium)
                networkLabel(r.network)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun networkLabel(network: String?): String? = when (network) {
    "iwn" -> stringResource(R.string.route_iwn)
    "nwn" -> stringResource(R.string.route_nwn)
    "rwn" -> stringResource(R.string.route_rwn)
    else -> null
}

private val RED = Color(android.graphics.Color.parseColor(MapColors.GR_RED))
