package be.jellepauwels.wtracker.ui.hikes

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.ui.theme.TrackColors
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
fun HikesScreen(onBack: () -> Unit, onOpenHike: (Long) -> Unit, onShowRoute: () -> Unit, onShowPlace: () -> Unit = onShowRoute) {
    val context = LocalContext.current
    val hikes by remember { WandelDatabase.get(context).hikeDao().finishedHikes() }.collectAsState(initial = null)
    var tab by rememberSaveable { mutableIntStateOf(0) }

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
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_hikes)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_routes)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.tab_places)) })
            }
            when (tab) {
                0 -> HikesList(hikes, onOpenHike)
                1 -> RoutesList(onShowRoute)
                else -> be.jellepauwels.wtracker.ui.places.PlacesList(onShowPlace)
            }
        }
    }
}

@Composable
private fun HikesList(hikes: List<Hike>?, onOpenHike: (Long) -> Unit) {
    val context = LocalContext.current
    run {
        val list = hikes ?: return
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.hikes_empty),
                modifier = Modifier.padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            return
        }
        val years = list.groupBy { year(it) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((year, inYear) in years) {
                item(key = "y$year") { YearCard(year, inYear) }
                for ((month, inMonth) in inYear.groupBy { month(it) }) {
                    item(key = "m$year-$month") {
                        Text(
                            stringResource(
                                R.string.hikes_month,
                                monthName(context, inMonth.first().startTime),
                                pluralStringResource(R.plurals.hikes_count, inMonth.size, inMonth.size),
                                formatDistance(context, inMonth.sumOf { it.distanceM ?: 0.0 }),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
                        )
                    }
                    items(inMonth, key = { it.id }) { hike -> HikeCard(hike, onClick = { onOpenHike(hike.id) }) }
                }
            }
        }
    }
}

/** Year with its totals, big. */
@Composable
private fun YearCard(year: Int, hikes: List<Hike>) {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(year.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Total(hikes.size.toString(), stringResource(R.string.hikes_label), Modifier.weight(1f))
                Total(formatDistance(context, hikes.sumOf { it.distanceM ?: 0.0 }), stringResource(R.string.stat_distance), Modifier.weight(1f))
                Total("${hikes.sumOf { it.ascentM ?: 0.0 }.roundToInt()} m", stringResource(R.string.stat_ascent), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Total(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = TrackColors.recorded, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** One hike: a date badge on the left, name and numbers on the right. */
@Composable
private fun HikeCard(hike: Hike, onClick: () -> Unit) {
    val context = LocalContext.current
    val cal = Calendar.getInstance().apply { timeInMillis = hike.startTime }
    var place by remember(hike.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(hike.id) { place = HikePlaceRepository.place(context, hike.id) }
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .size(52.dp)
                    .background(TrackColors.recorded.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(cal.get(Calendar.DAY_OF_MONTH).toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TrackColors.recorded)
                Text(weekday(context, hike.startTime), style = MaterialTheme.typography.labelSmall, color = TrackColors.recorded)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                place?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    hikeTitle(context, hike),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    hike.distanceM?.let { Text(formatDistance(context, it), fontWeight = FontWeight.SemiBold) }
                    hike.totalMs?.let { Text(formatDuration(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    hike.ascentM?.let { Text("↑ ${it.roundToInt()} m", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

private fun weekday(context: Context, time: Long): String =
    java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(java.util.Date(time)).trimEnd('.')

private fun timeOfDay(context: Context, time: Long): String =
    DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_TIME)

/** The name Jelle gave the hike, else "Wandeling om 14:27". */
fun hikeTitle(context: Context, hike: Hike): String =
    hike.name ?: context.getString(R.string.hikes_default_name, timeOfDay(context, hike.startTime))

/** "wo 3 dec. 2026, 14:05" in the phone's language. */
fun hikeDate(context: Context, time: Long): String = DateUtils.formatDateTime(
    context, time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
)

private fun monthName(context: Context, time: Long): String =
    DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_NO_YEAR)
        .replaceFirstChar { it.titlecase() }

private fun calendar(hike: Hike) = Calendar.getInstance().apply { timeInMillis = hike.startTime }
private fun year(hike: Hike) = calendar(hike).get(Calendar.YEAR)
private fun month(hike: Hike) = calendar(hike).get(Calendar.MONTH)
