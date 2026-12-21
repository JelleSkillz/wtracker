package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.map.MapLayers
import be.jellepauwels.wtracker.ui.theme.MapUiColors
import be.jellepauwels.wtracker.ui.theme.TrackColors

/**
 * Layers menu: relief and contour lines on/off, with a small legend.
 * A layer without an imported file is shown greyed out with a hint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(
    layers: MapLayers,
    hasRelief: Boolean,
    hasContours: Boolean,
    hasRoutes: Boolean,
    placeTags: List<String>,
    onChange: (MapLayers) -> Unit,
    onDismiss: () -> Unit,
) {
    // Fully open at once: no half-open state where a tap starts dragging the sheet.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.layers_title), style = MaterialTheme.typography.titleLarge)
            LayerRow(
                title = stringResource(R.string.layer_relief),
                missing = !hasRelief,
                checked = layers.relief && hasRelief,
                onCheckedChange = { onChange(layers.copy(relief = it)) },
            )
            LayerRow(
                title = stringResource(R.string.layer_contours),
                missing = !hasContours,
                checked = layers.contours && hasContours,
                onCheckedChange = { onChange(layers.copy(contours = it)) },
            )
            LayerRow(
                title = stringResource(R.string.layer_gr),
                missing = !hasRoutes,
                checked = layers.gr && hasRoutes,
                onCheckedChange = { onChange(layers.copy(gr = it)) },
            )
            LayerRow(
                title = stringResource(R.string.layer_nodes),
                missing = !hasRoutes,
                checked = layers.nodes && hasRoutes,
                onCheckedChange = { onChange(layers.copy(nodes = it)) },
            )
            LayerRow(
                title = stringResource(R.string.layer_mtb),
                missing = !hasRoutes,
                checked = layers.mtb && hasRoutes,
                onCheckedChange = { onChange(layers.copy(mtb = it)) },
            )
            LayerRow(
                title = stringResource(R.string.layer_places),
                missing = false,
                checked = layers.places,
                onCheckedChange = { onChange(layers.copy(places = it)) },
            )
            if (layers.places) {
                val filter by be.jellepauwels.wtracker.places.PlaceFilter.tag.collectAsState()
                be.jellepauwels.wtracker.ui.places.TagFilterRow(
                    tags = placeTags,
                    selected = filter?.takeIf { it in placeTags },
                    onSelect = be.jellepauwels.wtracker.places.PlaceFilter::set,
                )
            }
            HorizontalDivider()
            Text(stringResource(R.string.legend_title), style = MaterialTheme.typography.titleMedium)
            LegendRow(stringResource(R.string.legend_relief)) { reliefSample() }
            LegendRow(stringResource(R.string.legend_contour_minor)) {
                lineSample(MapUiColors.contour.copy(alpha = 0.55f), 1.5f)
            }
            LegendRow(stringResource(R.string.legend_contour_major)) {
                lineSample(MapUiColors.contour.copy(alpha = 0.75f), 3f)
            }
            LegendRow(stringResource(R.string.legend_peak)) { peakSample() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_heritage),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.width(40.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.legend_heritage), style = MaterialTheme.typography.bodyMedium)
            }
            LegendRow(stringResource(R.string.legend_gr)) { grSample() }
            LegendRow(stringResource(R.string.legend_nodes)) { nodeSample() }
            LegendRow(stringResource(R.string.legend_mtb)) { dashSample(MTB, 3f, 3f, 3.5f) }
            LegendRow(stringResource(R.string.legend_track)) { lineSample(TrackColors.recorded, 6f) }
        }
    }
}

@Composable
private fun LayerRow(title: String, missing: Boolean, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    // The whole row is the button, not only the small switch.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, enabled = !missing, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (missing) {
                Text(
                    stringResource(R.string.layer_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = !missing)
    }
}

@Composable
private fun LegendRow(text: String, sample: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            modifier = Modifier
                .size(width = 40.dp, height = 24.dp)
                .clip(RoundedCornerShape(4.dp)),
            onDraw = sample,
        )
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun DrawScope.lineSample(color: Color, width: Float) {
    drawLine(
        color = color,
        start = Offset(2f, size.height * 0.65f),
        end = Offset(size.width - 2f, size.height * 0.35f),
        strokeWidth = width * density,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.reliefSample() {
    drawRect(
        Brush.linearGradient(
            listOf(MapUiColors.reliefSampleLight, MapUiColors.reliefSampleDark),
            Offset.Zero,
            Offset(size.width, size.height),
        ),
    )
}

private fun DrawScope.peakSample() {
    val h = size.height * 0.6f
    val cx = size.width / 2
    val top = (size.height - h) / 2
    val path = Path().apply {
        moveTo(cx, top)
        lineTo(cx + h * 0.6f, top + h)
        lineTo(cx - h * 0.6f, top + h)
        close()
    }
    drawPath(path, MapUiColors.peak)
}

private fun DrawScope.dashSample(color: Color, width: Float, on: Float, off: Float) {
    drawLine(
        color = color,
        start = Offset(2f, size.height / 2),
        end = Offset(size.width - 2f, size.height / 2),
        strokeWidth = width * density,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(on * density, off * density)),
    )
}

private fun DrawScope.grSample() {
    drawLine(Color.White, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 4 * density)
    dashSample(GR, 2.5f, 5f, 5f)
}

private fun DrawScope.nodeSample() {
    val c = Offset(size.width / 2, size.height / 2)
    drawCircle(Color.White, radius = 9 * density, center = c)
    drawCircle(NODE, radius = 9 * density, center = c, style = Stroke(1.5f * density))
}

private val GR = Color(android.graphics.Color.parseColor(MapColors.GR_RED))
private val NODE = Color(android.graphics.Color.parseColor(MapColors.NODE))
private val MTB = Color(android.graphics.Color.parseColor(MapColors.MTB))
