package eu.vespy.weather.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.vespy.weather.R
import eu.vespy.weather.data.WeatherApi
import eu.vespy.weather.data.WeatherLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.util.Locale

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun LocationControls(
    locations: List<WeatherLocation>,
    selectedLocation: WeatherLocation,
    onSelectLocation: (WeatherLocation) -> Unit,
    onSearchResult: (WeatherLocation) -> Unit,
    modifier: Modifier = Modifier,
    onShareLocation: ((WeatherLocation) -> Unit)? = null,
    onRemoveLocation: ((WeatherLocation) -> Unit)? = null,
    enabled: Boolean = true,
    initiallyExpanded: Boolean = false,
) {
    var locationMenuExpanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<WeatherLocation>()) }
    var hasMoreResults by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var searchComplete by remember { mutableStateOf(false) }
    var searchFailed by remember { mutableStateOf(false) }
    var resultsExpanded by remember { mutableStateOf(false) }
    var retryKey by remember { mutableStateOf(0) }
    val api = remember { WeatherApi() }
    val availableLocations = (locations + selectedLocation).distinctBy { "${it.latitude},${it.longitude}" }

    LaunchedEffect(query, enabled, retryKey) {
        val normalizedQuery = query.trim()
        if (!enabled || normalizedQuery.length < 3) {
            results = emptyList()
            hasMoreResults = false
            searching = false
            searchComplete = false
            searchFailed = false
            resultsExpanded = false
            return@LaunchedEffect
        }
        searchComplete = false
        searchFailed = false
        delay(350)
        searching = true
        val response = try {
            api.locations(normalizedQuery, Locale.getDefault().language)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            if (query.trim() != normalizedQuery) return@LaunchedEffect
            results = emptyList()
            hasMoreResults = false
            resultsExpanded = false
            searchFailed = true
            searchComplete = true
            searching = false
            return@LaunchedEffect
        }
        currentCoroutineContext().ensureActive()
        if (query.trim() != normalizedQuery) return@LaunchedEffect
        results = response.locations
        hasMoreResults = response.hasMore
        resultsExpanded = response.locations.isNotEmpty()
        searchComplete = true
        searching = false
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdownMenuBox(
            expanded = locationMenuExpanded && enabled,
            onExpandedChange = { if (enabled) locationMenuExpanded = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = { locationMenuExpanded = true },
                enabled = enabled,
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                shape = WeatherFieldShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .28f)),
            ) {
                LocationLabel(selectedLocation, Modifier.weight(1f))
                Text("▾", fontSize = 15.sp)
            }
            ExposedDropdownMenu(
                expanded = locationMenuExpanded && enabled,
                onDismissRequest = { locationMenuExpanded = false },
                modifier = Modifier.exposedDropdownSize(matchAnchorWidth = true),
            ) {
                availableLocations.forEach { location ->
                    val selected = location.samePlaceAs(selectedLocation)
                    val saved = locations.any { it.samePlaceAs(location) }
                    DropdownMenuItem(
                        text = { LocationLabel(location, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = if (onShareLocation != null || (onRemoveLocation != null && saved)) {{
                            Row {
                                onShareLocation?.let { share ->
                                    LocationActionButton(
                                        label = stringResource(R.string.share_location),
                                        symbol = "↗",
                                        onClick = { share(location) },
                                    )
                                }
                                if (onRemoveLocation != null && saved) {
                                    LocationActionButton(
                                        label = stringResource(R.string.remove_location),
                                        symbol = "×",
                                        enabled = locations.size > 1,
                                        onClick = {
                                            onRemoveLocation(location)
                                            if (selected) locationMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }} else null,
                        onClick = {
                            locationMenuExpanded = false
                            onSelectLocation(location)
                        },
                    )
                }
            }
        }
        ExposedDropdownMenuBox(
            expanded = enabled && resultsExpanded && !searching && results.isNotEmpty(),
            onExpandedChange = { if (results.isNotEmpty()) resultsExpanded = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    results = emptyList()
                    hasMoreResults = false
                    resultsExpanded = false
                    searchComplete = false
                    searchFailed = false
                    searching = false
                },
                enabled = enabled,
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable).fillMaxWidth(),
                singleLine = true,
                shape = WeatherFieldShape,
                label = { Text(stringResource(R.string.search_location), fontSize = 14.sp) },
                trailingIcon = if (searching) {{ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }} else null,
            )
            ExposedDropdownMenu(
                expanded = enabled && resultsExpanded && !searching && results.isNotEmpty(),
                onDismissRequest = { resultsExpanded = false },
                modifier = Modifier.exposedDropdownSize(matchAnchorWidth = true),
            ) {
                results.forEach { location ->
                    DropdownMenuItem(
                        text = { LocationLabel(location) },
                        onClick = {
                            onSearchResult(location)
                            query = ""
                            results = emptyList()
                            hasMoreResults = false
                            resultsExpanded = false
                            searchComplete = false
                        },
                    )
                }
                if (hasMoreResults) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.more_locations_available), fontSize = 12.sp) },
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        }
        if (enabled && query.trim().length >= 3 && searchComplete && results.isEmpty()) {
            if (searchFailed) {
                Row {
                    Text(
                        stringResource(R.string.search_location_error),
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { retryKey += 1 }) { Text(stringResource(R.string.retry)) }
                }
            } else {
                Text(stringResource(R.string.no_locations), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LocationActionButton(
    label: String,
    symbol: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Text(symbol, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LocationLabel(location: WeatherLocation, modifier: Modifier = Modifier, fontWeight: FontWeight = FontWeight.Normal) {
    Column(modifier) {
        Text(location.name, fontSize = 15.sp, fontWeight = fontWeight, maxLines = 1, overflow = TextOverflow.Ellipsis)
        location.details()?.let { details ->
            Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun WeatherLocation.details(): String? {
    val seen = mutableSetOf(name.lowercase(Locale.ROOT))
    return listOf(postalCode, admin3, admin2, admin1, country)
        .mapNotNull { value -> value?.trim()?.takeIf(String::isNotEmpty) }
        .filter { seen.add(it.lowercase(Locale.ROOT)) }
        .joinToString(", ")
        .takeIf(String::isNotEmpty)
}

private fun WeatherLocation.samePlaceAs(other: WeatherLocation): Boolean =
    latitude == other.latitude && longitude == other.longitude
