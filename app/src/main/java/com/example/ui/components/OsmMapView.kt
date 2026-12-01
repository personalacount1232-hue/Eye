package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.CivicReport
import com.example.model.ReportStatus
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

@Composable
fun OsmIssueMapView(
    reports: List<CivicReport>,
    userCoordinates: Pair<Double, Double>?,
    onReportClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedReport by remember { mutableStateOf<CivicReport?>(null) }

    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(13.5)
            val startPoint = userCoordinates?.let { GeoPoint(it.first, it.second) }
                ?: reports.firstOrNull()?.let { GeoPoint(it.latitude, it.longitude) }
                ?: GeoPoint(37.7749, -122.4194)
            controller.setCenter(startPoint)
        }
    }

    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            update = { map ->
                map.overlays.clear()

                reports.forEach { report ->
                    val point = GeoPoint(report.latitude, report.longitude)

                    // For Crime / fuzzed reports, draw a 150m translucent privacy radius
                    if (report.locationFuzzed) {
                        val circle = Polygon(map).apply {
                            points = Polygon.pointsAsCircle(point, 150.0)
                            fillPaint.color = AndroidColor.argb(45, 220, 38, 38)
                            outlinePaint.color = AndroidColor.argb(140, 220, 38, 38)
                            outlinePaint.strokeWidth = 3f
                        }
                        map.overlays.add(circle)
                    }

                    val marker = Marker(map).apply {
                        position = point
                        title = report.headline
                        snippet = "${report.categoryEnum.label} • ${report.statusEnum.label}"
                        icon = createPinDrawable(context, report.statusEnum)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { _, _ ->
                            selectedReport = report
                            map.controller.animateTo(point)
                            true
                        }
                    }
                    map.overlays.add(marker)
                }

                if (reports.isNotEmpty() && userCoordinates == null && selectedReport == null) {
                    val first = reports.first()
                    map.controller.setCenter(GeoPoint(first.latitude, first.longitude))
                }
                map.invalidate()
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_map_view")
        )

        // Legend Pill
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot("Needs Action", MaterialTheme.colorScheme.error)
                LegendDot("In Progress", MaterialTheme.colorScheme.secondary)
                LegendDot("Resolved", MaterialTheme.colorScheme.tertiary)
            }
        }

        // Selected pin card
        AnimatedVisibility(
            visible = selectedReport != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(14.dp)
        ) {
            selectedReport?.let { report ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(status = report.statusEnum)
                            IconButton(
                                onClick = { selectedReport = null },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close map preview")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = report.headline,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${report.categoryEnum.label} • ${report.locationLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onReportClick(report.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("map_open_detail_button")
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Inspect & Take Action")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.size(10.dp),
            shape = RoundedCornerShape(50),
            color = color
        ) {}
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun createPinDrawable(context: Context, status: ReportStatus): Drawable {
    val size = 56
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when (status) {
            ReportStatus.OPEN -> AndroidColor.parseColor("#DC2626")
            ReportStatus.IN_PROGRESS -> AndroidColor.parseColor("#D97706")
            ReportStatus.RESOLVED -> AndroidColor.parseColor("#047857")
        }
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
    }
    val cx = size / 2f
    val cy = size / 2.4f
    val r = size / 3.2f
    canvas.drawCircle(cx, cy, r, fillPaint)
    canvas.drawCircle(cx, cy, r, strokePaint)
    canvas.drawCircle(cx, cy, r * 0.35f, innerPaint)
    return BitmapDrawable(context.resources, bmp)
}
