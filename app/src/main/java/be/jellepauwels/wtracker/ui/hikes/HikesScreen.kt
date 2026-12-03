package be.jellepauwels.wtracker.ui.hikes

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import java.util.Calendar
import kotlin.math.roundToInt

/** List of recorded hikes, newest first, grouped per month with totals per month and year. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HikesScreen(onBack: () -> Unit, onOpenHike: (Long) -> Unit) {
    val context = LocalContext.current
    val hikes by remember { WandelDatabase.get(context).hikeDao().finishedHikes() }.collectAsState(initial = null)

    Scaffold(
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hikes_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        val list = hikes ?: return@Scaffold
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.hikes_empty),
                modifier = Modifier.padding(padding).padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            return@Scaffold
        }
        val years = list.groupBy { year(it) }
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            for ((year, inYear) in years) {
                item(key = "y$year") {
                    Text(
                        stringResource(R.string.hikes_total, year.toString(), inYear.size, formatDistance(context, inYear.sumOf { it.distanceM ?: 0.0 })),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                for ((month, inMonth) in inYear.groupBy { month(it) }) {
                    item(key = "m$year-$month") {
                        Text(
                            stringResource(
                                R.string.hikes_total,
                                monthName(context, inMonth.first().startTime),
                                inMonth.size,
                                formatDistance(context, inMonth.sumOf { it.distanceM ?: 0.0 }),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(inMonth, key = { it.id }) { hike ->
                        HikeRow(hike, onClick = { onOpenHike(hike.id) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun HikeRow(hike: Hike, onClick: () -> Unit) {
    val context = LocalContext.current
    val date = hikeDate(context, hike.startTime)
    val details = buildList {
        hike.distanceM?.let { add(formatDistance(context, it)) }
        hike.totalMs?.let { add(formatDuration(it)) }
        hike.ascentM?.let { add("↑ ${it.roundToInt()} m") }
    }.joinToString(" · ")
    ListItem(
        headlineContent = { Text(hike.name ?: date) },
        supportingContent = { Text(if (hike.name != null) "$date · $details" else details) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** "wo 3 dec. 2026, 14:05" in the phone's language. */
fun hikeDate(context: Context, time: Long): String = DateUtils.formatDateTime(
    context, time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
)

private fun monthName(context: Context, time: Long): String =
    DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR)

private fun calendar(hike: Hike) = Calendar.getInstance().apply { timeInMillis = hike.startTime }
private fun year(hike: Hike) = calendar(hike).get(Calendar.YEAR)
private fun month(hike: Hike) = calendar(hike).get(Calendar.MONTH)
