package com.example.blindassist.ui.screens

import android.Manifest
import android.content.Context
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.blindassist.location.LocationHelper
import com.example.blindassist.ui.theme.HighContrastBlack
import com.example.blindassist.ui.theme.HighContrastCyan
import com.example.blindassist.ui.theme.HighContrastWhite
import com.example.blindassist.ui.theme.HighContrastYellow
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

@Composable
fun NavigationScreen(
    onBack: () -> Unit,
    isListening: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentLocation by remember { mutableStateOf<Location?>(null) }
    var hasPermission by remember { mutableStateOf(LocationHelper.hasLocationPermission(context)) }

    val locationHelper = remember { LocationHelper(context) }

    // Launcher for location permission
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasPermission = granted
        if (granted) {
            locationHelper.getLastLocation { loc -> currentLocation = loc }
            locationHelper.startLocationUpdates { loc -> currentLocation = loc }
        }
    }

    // Launch permission request if missing
    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            locationHelper.getLastLocation { loc -> currentLocation = loc }
            locationHelper.startLocationUpdates { loc -> currentLocation = loc }
        }
    }

    // Create osmdroid MapView instance with compliant User-Agent header
    val mapView = remember {
        org.osmdroid.config.Configuration.getInstance().apply {
            userAgentValue = "Netra/1.0 (${context.packageName})"
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(16.5)
        }
    }

    // Handle location updates & MapView lifecycle cleanup
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    if (hasPermission) locationHelper.startLocationUpdates { loc -> currentLocation = loc }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    mapView.onPause()
                    locationHelper.stopLocationUpdates()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mapView.onPause()
            locationHelper.stopLocationUpdates()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Update map when location changes
    LaunchedEffect(currentLocation) {
        currentLocation?.let { loc ->
            val point = GeoPoint(loc.latitude, loc.longitude)
            mapView.controller.animateTo(point)

            // Clear old markers and draw current location marker
            mapView.overlays.removeAll { it is Marker }
            val marker = Marker(mapView).apply {
                position = point
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Your Current Location"
                snippet = "Lat: ${"%.4f".format(loc.latitude)}, Lon: ${"%.4f".format(loc.longitude)}"
            }
            mapView.overlays.add(marker)
            mapView.invalidate()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HighContrastBlack)
    ) {
        // OpenStreetMap full screen view
        AndroidView(
            factory = {
                // Attach MyLocationNewOverlay as well for standard GPS dot indicator
                val myLocationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(context), mapView)
                myLocationOverlay.enableMyLocation()
                mapView.overlays.add(myLocationOverlay)
                mapView
            },
            modifier = Modifier.fillMaxSize(),
            onReset = { it.onDetach() }
        )

        // Overlay UI Header & Footer for accessibility & contrast
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header banner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HighContrastBlack.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Navigation",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = HighContrastYellow,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isListening)
                        "🎤 Listening… release to send"
                    else
                        "Press and hold anywhere to speak",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (isListening) HighContrastCyan else HighContrastWhite.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                val locText = currentLocation?.let {
                    "Current Location:\nLat: ${"%.4f".format(it.latitude)}, Lon: ${"%.4f".format(it.longitude)}"
                } ?: if (hasPermission) "Acquiring location position..." else "Location permission required."

                Text(
                    text = locText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = HighContrastWhite,
                    textAlign = TextAlign.Center
                )
            }

            // Footer Back Button
            Button(
                onClick = onBack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HighContrastYellow,
                    contentColor = HighContrastBlack
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "◀ Back to Main Menu",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
