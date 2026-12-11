package com.rk.theme

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.material.color.MaterialColors
import com.rk.App.Companion.themeManager
import com.rk.settings.Settings
import com.rk.settings.editor.rememberAppTypography
import com.rk.utils.isDarkTheme

val LocalThemeHolder = staticCompositionLocalOf<ThemeHolder> { error("No ThemeHolder state provided") }

@Composable
fun XedTheme(
    darkTheme: Boolean = isDarkTheme(LocalContext.current),
    highContrastDarkTheme: Boolean = Settings.amoled,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    var themeHolder: ThemeHolder
    val colorScheme =
        if (dynamicColor && supportsDynamicTheming()) {
            val context = LocalContext.current
            val baseColorScheme =
                when {
                    darkTheme && highContrastDarkTheme ->
                        dynamicDarkColorScheme(context)
                            .copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black)

                    darkTheme -> dynamicDarkColorScheme(context)
                    else -> dynamicLightColorScheme(context)
                }

            // Use default theme
            themeHolder = zedOne

            baseColorScheme
        } else {
            themeHolder = themeManager.currentTheme

            if (darkTheme) {
                if (highContrastDarkTheme) {
                    themeHolder.darkScheme.copy(
                        background = Color.Black,
                        surface = Color.Black,
                        surfaceDim = Color.Black,
                    )
                } else {
                    themeHolder.darkScheme
                }
            } else {
                themeHolder.lightScheme
            }
        }

    CompositionLocalProvider(LocalThemeHolder provides themeHolder) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = rememberAppTypography(LocalContext.current),
            shapes =
                MaterialTheme.shapes.copy(
                    extraSmall = RoundedCornerShape(6.dp),
                    small = RoundedCornerShape(8.dp),
                    medium = RoundedCornerShape(10.dp),
                ),
        ) {
            Surface(color = MaterialTheme.colorScheme.background) { content() }
        }
    }
}

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun supportsDynamicTheming() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun harmonize(color: Long): Int {
    val context = LocalContext.current
    return MaterialColors.harmonizeWithPrimary(context, color.toInt())
}

// Custom warning colors
val ColorScheme.warningSurface: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(harmonize(0xFF4B3B1E)) else Color(harmonize(0xFFFFEFC7))

val ColorScheme.onWarningSurface: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(harmonize(0xFFDEC184)) else Color(harmonize(0xFF6B5300))

// Status colors
val ColorScheme.greenStatus: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA1C181) else Color(0xFF669F59)

val ColorScheme.yellowStatus: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFDEC184) else Color(0xFFA48819)

// Git change colors
val ColorScheme.gitAdded: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF27A657) else Color(0xFF669F59)

val ColorScheme.gitModified: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFD3B020) else Color(0xFFA48819)

val ColorScheme.gitDeleted: Color
    get() = this.onSurface.copy(alpha = 0.6f)

val ColorScheme.gitConflicted: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFD07277) else Color(0xFFD36151)

data class GitColorScheme(
    val added: Color,
    val modified: Color,
    val deleted: Color,
    val conflicted: Color,
) {
    companion object {
        @Composable
        fun create(): GitColorScheme {
            return GitColorScheme(
                added = MaterialTheme.colorScheme.gitAdded,
                modified = MaterialTheme.colorScheme.gitModified,
                deleted = MaterialTheme.colorScheme.gitDeleted,
                conflicted = MaterialTheme.colorScheme.gitConflicted,
            )
        }
    }
}
