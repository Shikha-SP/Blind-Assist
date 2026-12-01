package io.github.shikhasp.netra.feature.home

/** Which screen the app is showing. */
enum class MenuOption {
    NAVIGATE,
    WHATS_AROUND_ME,
    ASK_NETRA,
    SETTINGS,

    /** More tools: reading text, finding things, money, saved places. */
    EXPLORE,

    /** "I need help": the countdown and text to the emergency contact. */
    EMERGENCY,

    /** The user's saved places, opened from Explore. */
    SAVED_PLACES,

    /** Reading rupee notes with the camera, opened from Explore. */
    MONEY,

    /** Netra Plus, opened from Settings. */
    PLUS,
    REPEAT,
    HOME,
    UNKNOWN,
}
