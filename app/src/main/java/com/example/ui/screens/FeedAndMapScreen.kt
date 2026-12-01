package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.CivicReport
import com.example.model.DistanceFilter
import com.example.model.ReportCategory
import com.example.model.ReportStatus
import com.example.model.UiState
import com.example.ui.components.CivicReportCard
import com.example.ui.components.OsmIssueMapView
import com.example.util.LocationHelper
import com.example.util.PrivacyRedactor
import com.example.viewmodel.FeedViewModel
import kotlinx.coroutines.launch

@Composable
fun FeedAndMapScreen(
    viewModel: FeedViewModel,
    onOpenReportDetail: (String) -> Unit,
    onOpenCreateReport: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val reportsState by viewModel.filteredReportsState.collectAsStateWithLifecycle()
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val userCoords by viewModel.userCoordinates.collectAsStateWithLifecycle()
    val pendingDrafts by viewModel.pendingDrafts.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncingDrafts.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                LocationHelper.fetchCurrentLocation(context)?.let { resolved ->
                    viewModel.updateUserCoordinates(resolved.latitude, resolved.longitude)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val hasLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasLocation && userCoords == null) {
            LocationHelper.fetchCurrentLocation(context)?.let { resolved ->
                viewModel.updateUserCoordinates(resolved.latitude, resolved.longitude)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Search + Toggle
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Neighborhood Civic Feed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = !filters.showMapView,
                            onClick = { viewModel.toggleMapView(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("toggle_feed_button"),
                            icon = { Icon(Icons.Default.List, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("Feed")
                        }
                        SegmentedButton(
                            selected = filters.showMapView,
                            onClick = { viewModel.toggleMapView(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("toggle_map_button"),
                            icon = { Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("Map")
                        }
                    }
                }

                OutlinedTextField(
                    value = filters.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search potholes, streetlights, streets...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        Row {
                            if (filters.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                            IconButton(
                                onClick = {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("refresh_feed_location_button")
                            ) {
                                Icon(
                                    Icons.Default.MyLocation,
                                    contentDescription = "Use my location for distance filter",
                                    tint = if (userCoords != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feed_search_input")
                )

                // Category, Status & Distance Filter Chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DistanceFilter.entries) { dist ->
                        FilterChip(
                            selected = filters.distanceFilter == dist,
                            onClick = {
                                if (dist != DistanceFilter.ALL && userCoords == null) {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        )
                                    )
                                }
                                viewModel.setDistanceFilter(dist)
                            },
                            label = { Text(dist.label) }
                        )
                    }
                    items(ReportStatus.entries) { st ->
                        FilterChip(
                            selected = filters.status == st,
                            onClick = { viewModel.setStatusFilter(st) },
                            label = { Text(st.label) }
                        )
                    }
                    items(ReportCategory.entries) { cat ->
                        FilterChip(
                            selected = filters.category == cat,
                            onClick = { viewModel.setCategoryFilter(cat) },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }
        }

        // Offline / Pending Drafts Sync Banner
        AnimatedVisibility(visible = !isOnline || pendingDrafts.isNotEmpty() || bannerMessage != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (!isOnline) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (!isOnline) Icons.Default.CloudOff else Icons.Default.CloudSync,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(10.dp))
                        val text = when {
                            bannerMessage != null -> bannerMessage!!
                            !isOnline && pendingDrafts.isNotEmpty() ->
                                "Offline • ${pendingDrafts.size} draft(s) queued safely"
                            !isOnline -> "Offline mode • Reports will queue locally"
                            else -> "${pendingDrafts.size} offline draft(s) ready to sync"
                        }
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (bannerMessage != null) {
                        TextButton(onClick = viewModel::clearBannerMessage) {
                            Text("Dismiss")
                        }
                    } else if (isOnline && pendingDrafts.isNotEmpty()) {
                        TextButton(
                            onClick = viewModel::syncPendingDrafts,
                            enabled = !isSyncing,
                            modifier = Modifier.testTag("sync_drafts_button")
                        ) {
                            Text(if (isSyncing) "Syncing..." else stringResource(R.string.sync_now))
                        }
                    }
                }
            }
        }

        // Main Content Area (Adaptive Phone vs Tablet Split View)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val state = reportsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Could not load civic feed",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val reports = state.data
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWide = maxWidth >= 840.dp
                        if (isWide) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    ReportFeedList(
                                        reports = reports,
                                        userCoords = userCoords,
                                        onOpenReportDetail = onOpenReportDetail,
                                        onOpenCreateReport = onOpenCreateReport
                                    )
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    OsmIssueMapView(
                                        reports = reports,
                                        userCoordinates = userCoords,
                                        onReportClick = onOpenReportDetail,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        } else if (filters.showMapView) {
                            OsmIssueMapView(
                                reports = reports,
                                userCoordinates = userCoords,
                                onReportClick = onOpenReportDetail,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            ReportFeedList(
                                reports = reports,
                                userCoords = userCoords,
                                onOpenReportDetail = onOpenReportDetail,
                                onOpenCreateReport = onOpenCreateReport
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportFeedList(
    reports: List<CivicReport>,
    userCoords: Pair<Double, Double>?,
    onOpenReportDetail: (String) -> Unit,
    onOpenCreateReport: () -> Unit
) {
    if (reports.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_feed),
                contentDescription = "No matching civic reports",
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(180.dp)
                    .clip(RoundedCornerShape(20.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Your block looks clear!",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Spot a pothole, illegal dumping, broken streetlight, or safety hazard? Capture and report it to rally your neighbors.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onOpenCreateReport,
                modifier = Modifier.testTag("empty_state_report_button")
            ) {
                Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Report an Issue")
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(reports, key = { it.id }) { report ->
                val distance = userCoords?.let { (uLat, uLon) ->
                    PrivacyRedactor.distanceMiles(uLat, uLon, report.latitude, report.longitude)
                }
                CivicReportCard(
                    report = report,
                    distanceMiles = distance,
                    onClick = { onOpenReportDetail(report.id) }
                )
            }
        }
    }
}
