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
import com.example.blindassist.camera.CameraPreview
import com.example.blindassist.ui.theme.HighContrastBlack
import com.example.blindassist.ui.theme.HighContrastWhite
import com.example.blindassist.ui.theme.HighContrastYellow

/**
 * Full-screen live camera. Object detection is not wired up yet — the feed is
 * bound now so the detector can be added as a [com.example.blindassist.camera.FrameAnalyzer]
 * without touching this screen.
 */
@Composable
fun CameraScreen(
    onBack: () -> Unit,
    isListening: Boolean = false,
    isThinking: Boolean = false,
    /** Whatever the assistant last said about the surroundings. */
    statusMessage: String? = null,
    modifier: Modifier = Modifier
) {
    var cameraError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HighContrastBlack)
    ) {
        CameraPreview(
            modifier = Modifier.fillMaxSize(),
            onCameraError = { cameraError = it }
        )

        // Dim the feed so the overlay text stays legible.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "What's Around Me",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = HighContrastYellow,
                textAlign = TextAlign.Center
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = cameraError?.let { "Camera unavailable. $it" }
                        ?: statusMessage
                        ?: "Camera is on. Obstacle detection is coming soon.",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = HighContrastWhite,
                    textAlign = TextAlign.Center
                )
                StatusPill(isListening = isListening, isThinking = isThinking)
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF333333),
                        contentColor = HighContrastWhite
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "←  Back to Main Menu",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
