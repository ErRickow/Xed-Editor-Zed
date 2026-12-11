package com.rk.theme

import androidx.compose.ui.graphics.Color
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZedThemeTest {
    @Test
    fun `zedOne is sole built-in theme`() {
        assertEquals("zed-one", zedOne.id)
        assertEquals(listOf(zedOne), builtInThemes)
        assertTrue(zedOne.isLightSupported)
        assertTrue(zedOne.isDarkSupported)
    }

    @Test
    fun `zedOne dark and light color schemes match official Zed One palette`() {
        assertEquals(Color(0xFF282C33), zedOne.darkScheme.background)
        assertEquals(Color(0xFF2F343E), zedOne.darkScheme.surface)
        assertEquals(Color(0xFF3B414D), zedOne.darkScheme.surfaceContainer)
        assertEquals(Color(0xFF74ADE8), zedOne.darkScheme.primary)
        assertEquals(Color(0xFFD07277), zedOne.darkScheme.error)

        assertEquals(Color(0xFFFAFAFA), zedOne.lightScheme.background)
        assertEquals(Color(0xFFEBEBEC), zedOne.lightScheme.surface)
        assertEquals(Color(0xFFDCDCDD), zedOne.lightScheme.surfaceContainer)
        assertEquals(Color(0xFF5C78E2), zedOne.lightScheme.primary)
        assertEquals(Color(0xFFD36151), zedOne.lightScheme.error)
    }

    @Test
    fun `zedOne populates editor, token, and ANSI terminal colors for dark and light modes`() {
        assertTrue(zedOne.darkTokenColors.size() > 0)
        assertTrue(zedOne.lightTokenColors.size() > 0)

        val darkBackground = zedOne.darkEditorColors.firstOrNull { it.key == EditorColorScheme.WHOLE_BACKGROUND }
        val lightBackground = zedOne.lightEditorColors.firstOrNull { it.key == EditorColorScheme.WHOLE_BACKGROUND }
        assertEquals(0xFF282C33.toInt(), darkBackground?.color)
        assertEquals(0xFFFAFAFA.toInt(), lightBackground?.color)

        assertEquals("#282c34", zedOne.darkTerminalColors["background"])
        assertEquals("#abb2bf", zedOne.darkTerminalColors["foreground"])
        assertEquals("#74ade8", zedOne.darkTerminalColors["cursor"])

        assertEquals("#fafafa", zedOne.lightTerminalColors["background"])
        assertEquals("#2a2c33", zedOne.lightTerminalColors["foreground"])
        assertEquals("#5c78e2", zedOne.lightTerminalColors["cursor"])
    }
}
