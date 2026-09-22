package com.example.blindassist

import com.example.blindassist.audio.MenuOption
import com.example.blindassist.audio.VoiceRecognizer
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRecognizerTest {

    @Test
    fun parseCommand_homeScreen_returnsHome() {
        assertEquals(MenuOption.HOME, VoiceRecognizer.parseCommand("go back to homepage"))
        assertEquals(MenuOption.HOME, VoiceRecognizer.parseCommand("home"))
        assertEquals(MenuOption.HOME, VoiceRecognizer.parseCommand("go home"))
        assertEquals(MenuOption.HOME, VoiceRecognizer.parseCommand("main menu"))
        assertEquals(MenuOption.HOME, VoiceRecognizer.parseCommand("back to homepage"))
    }

    @Test
    fun parseCommand_navigation_returnsNavigate() {
        assertEquals(MenuOption.NAVIGATE, VoiceRecognizer.parseCommand("navigate"))
        assertEquals(MenuOption.NAVIGATE, VoiceRecognizer.parseCommand("go somewhere"))
        assertEquals(MenuOption.NAVIGATE, VoiceRecognizer.parseCommand("take me"))
    }

    @Test
    fun parseCommand_whatsAroundMe_returnsWhatsAroundMe() {
        assertEquals(MenuOption.WHATS_AROUND_ME, VoiceRecognizer.parseCommand("what's around me"))
        assertEquals(MenuOption.WHATS_AROUND_ME, VoiceRecognizer.parseCommand("surroundings"))
    }

    @Test
    fun parseCommand_askBlindAssist_returnsAskBlindAssist() {
        assertEquals(MenuOption.ASK_BLIND_ASSIST, VoiceRecognizer.parseCommand("ask blind assist"))
        assertEquals(MenuOption.ASK_BLIND_ASSIST, VoiceRecognizer.parseCommand("question"))
    }

    @Test
    fun parseCommand_settings_returnsSettings() {
        assertEquals(MenuOption.SETTINGS, VoiceRecognizer.parseCommand("settings"))
        assertEquals(MenuOption.SETTINGS, VoiceRecognizer.parseCommand("preference"))
    }
}
