package be.jellepauwels.wtracker.ui.map

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.ui.platform.LocalContext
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

/** Small card with the routes under the finger, with links to more information. Tap to close. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteCard(routes: List<RouteInfo>, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    ElevatedCard(onClick = onClose, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            routes.forEachIndexed { i, r ->
                if (i > 0) androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
                Text(r.ref ?: r.name ?: "–", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = RED)
                if (r.name != null && r.name != r.ref) Text(r.name, style = MaterialTheme.typography.bodyMedium)
                networkLabel(r.network)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val links = r.links()
                if (links.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((kind, url) in links) {
                            AssistChip(
                                onClick = { openLink(context, url) },
                                label = {
                                    Text(
                                        when (kind) {
                                            LinkKind.Website -> stringResource(R.string.route_link_website)
                                            LinkKind.Wikipedia -> "Wikipedia"
                                            LinkKind.WaymarkedTrails -> stringResource(R.string.route_link_waymarked)
                                        },
                                    )
                                },
                            )
                        }
                    }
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

/** Opens a web page in the browser (the app itself has no internet access). */
private fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.route_link_no_browser, Toast.LENGTH_SHORT).show()
    }
}

private val RED = Color(android.graphics.Color.parseColor(MapColors.GR_RED))
