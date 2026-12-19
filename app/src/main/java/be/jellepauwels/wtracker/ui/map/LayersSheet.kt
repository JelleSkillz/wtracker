package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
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
    onChange: (MapLayers) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
            LegendRow(stringResource(R.string.legend_track)) { lineSample(TrackColors.recorded, 6f) }
        }
    }
}

@Composable
private fun LayerRow(title: String, missing: Boolean, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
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
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = !missing)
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
