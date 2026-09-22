package com.example.blindassist.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.blindassist.ui.theme.HighContrastBlack
import com.example.blindassist.ui.theme.HighContrastCyan
import com.example.blindassist.ui.theme.HighContrastWhite
import com.example.blindassist.ui.theme.HighContrastYellow

@Composable
fun PlaceholderScreen(
    title: String,
    message: String,
    onBack: () -> Unit,
    isListening: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HighContrastBlack)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 32.dp)
        ) {
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = HighContrastYellow,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (isListening)
                    "🎤 Listening… release to send"
                else
                    "Press and hold anywhere to speak",
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = if (isListening) HighContrastCyan else HighContrastWhite.copy(alpha = 0.65f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = message,
                fontSize = 22.sp,
                fontWeight = FontWeight.Medium,
                color = HighContrastWhite,
                textAlign = TextAlign.Center
            )
        }

        // Large Back Button
        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(bottom = 16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HighContrastYellow,
                contentColor = HighContrastBlack
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "◀ Back to Main Menu",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
