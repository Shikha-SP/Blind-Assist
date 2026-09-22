package com.example.blindassist.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.blindassist.audio.MenuOption
import com.example.blindassist.ui.theme.DarkCardSurface
import com.example.blindassist.ui.theme.HighContrastBlack
import com.example.blindassist.ui.theme.HighContrastCyan
import com.example.blindassist.ui.theme.HighContrastWhite
import com.example.blindassist.ui.theme.HighContrastYellow

@Composable
fun HomeScreen(
    isListening: Boolean,
    onOptionSelected: (MenuOption) -> Unit,
    onVoiceInputRequested: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HighContrastBlack)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // App Title
        Text(
            text = "Blind Assist",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = HighContrastYellow,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )

        // Subtitle / Greeting Text
        Text(
            text = "Welcome to Blind Assist.\nWhat would you like to do today?",
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = HighContrastWhite,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Hardware Shortcut Tip
        Text(
            text = "🔊 Tip: Press Volume Up to listen | Volume Down to stop",
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            color = HighContrastCyan,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // Voice Input Trigger Button
        Button(
            onClick = onVoiceInputRequested,
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isListening) HighContrastCyan else HighContrastYellow,
                contentColor = HighContrastBlack
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = if (isListening) "🎤 Listening... (Say 1, 2, 3, 4, or Repeat)" else "🎤 Tap or Press Vol Up for Voice Input",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Option 1: Navigate
        MenuOptionButton(
            optionNumber = 1,
            title = "Navigate",
            subtitle = "Help me get somewhere.",
            onClick = { onOptionSelected(MenuOption.NAVIGATE) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Option 2: What's Around Me?
        MenuOptionButton(
            optionNumber = 2,
            title = "What's Around Me?",
            subtitle = "Tell me what is around me.",
            onClick = { onOptionSelected(MenuOption.WHATS_AROUND_ME) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Option 3: Ask Blind Assist
        MenuOptionButton(
            optionNumber = 3,
            title = "Ask Blind Assist",
            subtitle = "Ask me a question.",
            onClick = { onOptionSelected(MenuOption.ASK_BLIND_ASSIST) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Option 4: Settings
        MenuOptionButton(
            optionNumber = 4,
            title = "Settings",
            subtitle = "App options & preferences.",
            onClick = { onOptionSelected(MenuOption.SETTINGS) }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun MenuOptionButton(
    optionNumber: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        colors = CardDefaults.cardColors(
            containerColor = DarkCardSurface
        ),
        border = BorderStroke(2.dp, HighContrastWhite),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "$optionNumber. $title",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = HighContrastYellow
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = HighContrastWhite
            )
        }
    }
}
