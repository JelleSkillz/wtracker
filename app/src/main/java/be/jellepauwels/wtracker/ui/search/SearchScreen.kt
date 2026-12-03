package be.jellepauwels.wtracker.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.search.SearchIndex
import be.jellepauwels.wtracker.search.SearchResult
import be.jellepauwels.wtracker.ui.formatDistance
import kotlinx.coroutines.delay

/** Search field with results while you type. [near] is my position, for sorting by distance. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(near: Pair<Double, Double>?, onBack: () -> Unit, onSelect: (SearchResult) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    val available = remember { SearchIndex.isAvailable(context) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        delay(120) // Wait for the next letter before searching.
        results = runCatching { SearchIndex.search(context, query, near) }.getOrDefault(emptyList())
    }

    Scaffold(
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                title = {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                },
            )
        },
    ) { padding ->
        if (!available) {
            Text(stringResource(R.string.search_missing), Modifier.padding(padding).padding(24.dp))
            return@Scaffold
        }
        if (query.isNotBlank() && results.isEmpty()) {
            Text(
                stringResource(R.string.search_nothing),
                Modifier.padding(padding).padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(results, key = { it.id }) { r ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(r) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(r.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        details(r),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun details(r: SearchResult): String {
    val context = LocalContext.current
    return buildList {
        add(kindLabel(r.kind))
        if (r.kind == "route" && r.ref != null && r.ref != r.name) add(r.ref)
        r.ele?.takeIf { r.kind == "peak" }?.let { add("$it m") }
        r.municipality?.let { add(it) } ?: r.near?.let { add(stringResource(R.string.search_near, it)) }
        r.province?.let { add(it) }
        r.distanceM?.let { add(formatDistance(context, it)) }
    }.joinToString(" · ")
}

@Composable
private fun kindLabel(kind: String): String = stringResource(
    when (kind) {
        "city" -> R.string.kind_city
        "municipality" -> R.string.kind_municipality
        "town" -> R.string.kind_town
        "village" -> R.string.kind_village
        "suburb", "quarter", "neighbourhood" -> R.string.kind_suburb
        "hamlet", "isolated_dwelling" -> R.string.kind_hamlet
        "locality" -> R.string.kind_locality
        "peak" -> R.string.kind_peak
        "viewpoint" -> R.string.kind_viewpoint
        "nature" -> R.string.kind_nature
        "route" -> R.string.kind_route
        else -> R.string.kind_place
    },
)
