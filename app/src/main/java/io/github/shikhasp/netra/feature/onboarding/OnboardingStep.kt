package io.github.shikhasp.netra.feature.onboarding

/** The first-run setup, in order. Steps that don't apply are skipped. */
enum class OnboardingStep {
    WELCOME,

    /** Visual, audio, or both. */
    INTERACTION,

    /** Text size, colours, bold, bigger buttons. Skipped for audio only. */
    VISUAL,

    /** Voice and speaking speed. Skipped when audio is off. */
    AUDIO,
    PERMISSIONS,
    READY,
}
