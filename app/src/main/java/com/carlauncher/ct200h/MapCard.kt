package com.carlauncher.ct200h

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.roundToInt

@Composable
fun MapCard(a: MainActivity, modifier: Modifier) = Box(modifier.fillMaxWidth().clip(CardShape).background(Color(0xFF383838))) {
    val context = LocalContext.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var follow by remember { mutableStateOf(true) }
    val view = remember {
        MapLibre.getInstance(context)
        // Keep plenty of map on disk: head units are often offline between hotspots.
        OfflineManager.getInstance(context).setMaximumAmbientCacheSize(400L * 1024 * 1024, null)
        // TextureView, so the card's rounded corners clip it.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(false).foregroundLoadColor(0xFF383838.toInt())
            .camera(CameraPosition.Builder().target(LatLng(20.0, 0.0)).zoom(1.0).build())).apply {
            onCreate(null)
            setMaximumFps(20)
            getMapAsync { m ->
                m.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) follow = false }
                m.setStyle(Style.Builder().fromUri("asset://map_style.json")) { s ->
                    s.addSource(GeoJsonSource("route"))
                    s.addLayer(LineLayer("route-glow", "route").withProperties(lineColor("#C6E51F"), lineOpacity(.25f), lineWidth(10f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                    s.addLayer(LineLayer("route", "route").withProperties(lineColor("#C6E51F"), lineWidth(3.5f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                    s.addImage("arrow", arrow(resources.displayMetrics.heightPixels / 16))
                    s.addSource(GeoJsonSource("me"))
                    s.addLayer(SymbolLayer("me", "me").withProperties(iconImage("arrow"), iconAllowOverlap(true), iconIgnorePlacement(true), iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP)))
                    style = s
                }
                map = m
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                Lifecycle.Event.ON_DESTROY -> view.onDestroy()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    AndroidView({ view }, Modifier.fillMaxSize())

    val loc = a.drive.location; val heading = a.drive.heading
    LaunchedEffect(style, loc, follow) {
        val s = style ?: return@LaunchedEffect; val l = loc ?: return@LaunchedEffect; val m = map ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>("me")?.setGeoJson(Point.fromLngLat(l.longitude, l.latitude))
        s.getLayer("me")?.setProperties(iconRotate(heading))
        if (follow) {
            val far = m.cameraPosition.zoom < 10
            val target = CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(l.latitude, l.longitude)).zoom(if (far) 15.0 else m.cameraPosition.zoom)
                .bearing(heading.toDouble()).padding(0.0, view.height * .4, 0.0, 0.0).build())
            if (far) m.moveCamera(target) else m.easeCamera(target, 900, false)
        }
    }
    LaunchedEffect(style, a.route) {
        val s = style ?: return@LaunchedEffect
        val r = a.route
        s.getSourceAs<GeoJsonSource>("route")?.setGeoJson(LineString.fromLngLats(r?.points.orEmpty().map { Point.fromLngLat(it[0], it[1]) }))
        if (r != null && r.points.size > 1) {
            follow = false
            val b = LatLngBounds.Builder().apply { r.points.forEach { include(LatLng(it[1], it[0])) } }.build()
            val pad = view.width / 8
            map?.easeCamera(CameraUpdateFactory.newLatLngBounds(b, 0.0, 0.0, pad, view.height / 5, pad, view.height / 4), 800)
        } else follow = true
    }

    Row(
        Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth().height(42.dp).background(Color(0xE6595959), CircleShape).tap { a.openSearch() }.padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.NearMe, null, Modifier.size(20.dp), White); Spacer(Modifier.width(10.dp))
        Label(a.route?.place?.name ?: "Search destination", 13, Modifier.weight(1f), if (a.route == null) Color(0xFFD6D6D6) else White)
        IconBtn(Icons.Rounded.Mic, "Say a destination", target = 42.dp, tint = Lime) { a.startListening() }
    }
    val scope = rememberCoroutineScope()
    if (a.route == null) LazyRow(Modifier.align(Alignment.TopCenter).padding(top = 60.dp).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(a.bookmarks.all, key = { it.id }) { b ->
            Row(Modifier.height(38.dp).background(Color(0xF0262626), CircleShape).tap(onLong = { a.edit(b) }) { scope.launch { a.openBookmark(b) } }.padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                val set = b.place != null
                Icon(b.mark.icon, null, Modifier.size(17.dp), if (set) Lime else Muted)
                Label(b.name, 13, Modifier.widthIn(max = 110.dp), if (set) White else Muted)
            }
        }
        item { Box(Modifier.size(38.dp).background(Color(0xF0262626), CircleShape).tap { a.edit(a.bookmarks.blank()) }, Alignment.Center) { Icon(Icons.Rounded.Add, "Add a saved place", Modifier.size(20.dp), Muted) } }
    }
    if (!a.links.online) Label("Offline: showing saved map only", 11, Modifier.align(Alignment.TopCenter).padding(top = 104.dp).background(Color(0xCC1B1B1B), CircleShape).padding(10.dp, 5.dp))

    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp), Arrangement.spacedBy(8.dp)) {
        if (!follow && loc != null) IconBtn(Icons.Rounded.MyLocation, "Centre on car", Modifier.align(Alignment.End).background(Color(0xF02A2A2A), CircleShape), tint = Lime) {
            map?.let { m -> m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).zoom(15.0).build())) }
            follow = true
        }
        a.route?.let { r ->
            Row(Modifier.fillMaxWidth().background(Color(0xF0222222), CircleShape).padding(start = 18.dp, end = 5.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val min = (r.seconds / 60).roundToInt()
                    Label(if (r.points.isEmpty()) "Destination set" else if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min", 15, weight = FontWeight.Medium)
                    Label(distance(r.meters.toFloat(), a.prefs.mph) + if (r.points.isEmpty()) " in a straight line" else "", 11, color = Muted)
                }
                IconBtn(Icons.Rounded.Close, "Clear route", tint = Muted) { a.route = null }
                Box(Modifier.height(42.dp).background(Lime, CircleShape).tap { a.navigate(r.place) }.padding(horizontal = 20.dp), Alignment.Center) { Label("Start", 14, color = Ink, weight = FontWeight.SemiBold) }
            }
        }
        Label("© OpenStreetMap, OpenFreeMap", 8, Modifier.align(Alignment.End).padding(end = 8.dp), Color(0xFF9A9A9A))
    }
}

fun MainActivity.openSearch(text: String = "", forBookmark: Boolean = false) { searchText = text; pickingPlace = forBookmark; overlay = Overlay.SEARCH }
fun MainActivity.edit(b: Bookmark) { editing = b; overlay = Overlay.BOOKMARK }

/** Hands turn-by-turn guidance to the installed navigation app. */
fun MainActivity.navigate(p: Place) = open(
    Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${p.lat},${p.lon}")),
    Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(p.name)})")),
)

private fun arrow(px: Int): Bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
    val s = px.toFloat()
    val path = Path().apply { moveTo(s * .5f, s * .12f); lineTo(s * .84f, s * .86f); lineTo(s * .5f, s * .68f); lineTo(s * .16f, s * .86f); close() }
    Canvas(b).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; setShadowLayer(s * .08f, 0f, s * .02f, 0xAA000000.toInt()) })
}
