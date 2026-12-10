package io.github.shikhasp.netra.feature.settings

/** The pages Settings is split into, so no one has to scroll through everything. */
enum class SettingsPage(val title: String, val summary: String) {
    SEEING_HEARING("Seeing and hearing", "Colours, text size, camera picture, voice, speed, sounds"),
    NAVIGATION("Navigation and places", "Compass guidance, places you pass, saved places"),
    ASK("Ask Netra", "Answer length, online answers, background noise, your voice"),
    SAFETY("Safety", "Emergency contact"),
    PHONE("Phone setup", "Permissions, power-button assistant, setup again"),
}
