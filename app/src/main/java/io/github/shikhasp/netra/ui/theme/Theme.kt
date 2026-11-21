package io.github.shikhasp.netra.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import io.github.shikhasp.netra.core.settings.NetraSettings
import io.github.shikhasp.netra.core.settings.ThemeChoice
import kotlin.math.min

val LocalNetraColors = staticCompositionLocalOf { LightColors }
val LocalNetraDimens = staticCompositionLocalOf { DefaultDimens }

/** Netra's own text scale is multiplied with the phone's, but capped so layouts still fit. */
private const val MAX_FONT_SCALE = 3f

@Composable
fun NetraTheme(settings: NetraSettings, content: @Composable () -> Unit) {
    NetraTheme(
        theme = settings.theme,
        textScale = settings.textSize.scale,
        boldText = settings.boldText,
        biggerTargets = settings.biggerTargets,
        content = content,
    )
}

@Composable
fun NetraTheme(
    theme: ThemeChoice = ThemeChoice.LIGHT,
    textScale: Float = 1f,
    boldText: Boolean = false,
    biggerTargets: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = when (theme) {
        ThemeChoice.LIGHT -> LightColors
        ThemeChoice.DARK -> DarkColors
        ThemeChoice.YELLOW_ON_BLACK -> YellowOnBlackColors
    }
    val dimens = if (biggerTargets) BiggerDimens else DefaultDimens
    val typography = remember(boldText) { netraTypography(boldText) }
    val scheme = remember(colors) { colors.toMaterial() }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !colors.isDark
                isAppearanceLightNavigationBars = !colors.isDark
            }
        }
    }

    val base = LocalDensity.current
    val density = Density(base.density, min(base.fontScale * textScale, MAX_FONT_SCALE))

    CompositionLocalProvider(
        LocalNetraColors provides colors,
        LocalNetraDimens provides dimens,
        LocalDensity provides density,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

/** Shortcut for reading the current theme: `NetraTheme.colors.primary`. */
object NetraTheme {
    val colors: NetraColors
        @Composable @ReadOnlyComposable
        get() = LocalNetraColors.current

    val dimens: NetraDimens
        @Composable @ReadOnlyComposable
        get() = LocalNetraDimens.current
}

/** Keeps Material components (text fields, sliders, dialogs) in step with Netra's palette. */
private fun NetraColors.toMaterial() = if (isDark) {
    darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = textSecondary,
        outline = outlineStrong,
        outlineVariant = outline,
        error = danger,
        onError = onDanger,
    )
} else {
    lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = textSecondary,
        outline = outlineStrong,
        outlineVariant = outline,
        error = danger,
        onError = onDanger,
    )
}
