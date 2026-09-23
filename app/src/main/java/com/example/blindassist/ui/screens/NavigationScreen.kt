package com.example.blindassist.ui.screens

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.blindassist.audio.NavigationHelper
import com.example.blindassist.camera.CameraPreview
import com.example.blindassist.routing.NavigationState
import com.example.blindassist.ui.theme.DarkSurface
import com.example.blindassist.ui.theme.HighContrastBlack
import com.example.blindassist.ui.theme.HighContrastCyan
import com.example.blindassist.ui.theme.HighContrastWhite
import com.example.blindassist.ui.theme.HighContrastYellow

@Composable
fun NavigationScreen(
    navState: NavigationState,
    onStop: () -> Unit,
    isListening: Boolean = false,
    isThinking: Boolean = false,
    /** Spoken-aloud status shown while the route is still being worked out. */
    statusMessage: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HighContrastBlack),
        verticalArrangement = Arrangement.SpaceBetween
    ) {

        // ── TOP HUD STRIP with CAMERA ────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Color.DarkGray), // shows through if the camera fails
            contentAlignment = Alignment.CenterStart
        ) {
            var cameraError by remember { mutableStateOf<String?>(null) }

            // 1. Live camera feed — the obstacle detector will hang off this later.
            CameraPreview(
                modifier = Modifier.fillMaxSize(),
                onCameraError = { cameraError = it }
            )

            // 2. Translucent dark overlay for text readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            )

            // 3. HUD Text
            val hudText = when {
                statusMessage != null -> statusMessage
                navState.isRerouting -> "⟳  Recalculating your route..."
                navState.isArrived -> "✓  You have arrived!"
                navState.routeResult == null -> "Calculating route..."
                else -> {
                    val nextStep = navState.nextStep
                    val dist = navState.distanceToNextTurn.toDouble()
                    if (nextStep != null) {
                        "Next: ${nextStep.instruction} — in ${NavigationHelper.formatDistance(dist)}"
                    } else {
                        "Approaching destination — ${NavigationHelper.formatDistance(dist)} away"
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(
                    text = hudText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = HighContrastYellow,
                    textAlign = TextAlign.Start
                )
                cameraError?.let {
                    Text(
                        text = "Camera unavailable",
                        fontSize = 13.sp,
                        color = HighContrastWhite.copy(alpha = 0.6f)
                    )
                }
            }
        }

        // ── MAIN CONTENT ─────────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            if (navState.destinationName.isNotBlank()) {
                Text(
                    text = "Navigating to ${navState.destinationName}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    color = HighContrastWhite.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
            }

            val instruction = when {
                navState.isArrived -> "You have arrived!"
                navState.isRerouting -> "Recalculating..."
                navState.currentStep != null -> navState.currentStep!!.instruction
                statusMessage != null -> statusMessage
                navState.routeResult == null -> "Where would you like to go?"
                else -> "Continue..."
            }
            Text(
                text = instruction,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                color = HighContrastWhite,
                textAlign = TextAlign.Center,
                lineHeight = 44.sp
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (!navState.isArrived && !navState.isRerouting && navState.currentStep != null) {
                val dist = navState.distanceToNextTurn.toDouble()
                Text(
                    text = "In ${NavigationHelper.formatDistance(dist)}",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = HighContrastCyan,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                val remaining = navState.remainingMeters
                if (remaining > 20.0) {
                    Text(
                        text = "${NavigationHelper.formatDistance(remaining)} total remaining",
                        fontSize = 14.sp,
                        color = HighContrastWhite.copy(alpha = 0.45f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            StatusPill(isListening = isListening, isThinking = isThinking)
        }

        // ── STOP BUTTON ──────────────────────────────────────────────────────
        Button(
            onClick = onStop,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(64.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFCC2222),
                contentColor = HighContrastWhite
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "■  Stop Navigation",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Shared "listening / thinking" badge used by several screens. */
@Composable
fun StatusPill(isListening: Boolean, isThinking: Boolean) {
    val label = when {
        isListening -> "🎤  Listening…"
        isThinking -> "⋯  Thinking…"
        else -> null
    } ?: return

    Spacer(modifier = Modifier.height(32.dp))
    Box(
        modifier = Modifier
            .background(DarkSurface, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = HighContrastCyan,
            textAlign = TextAlign.Center
        )
    }
}
