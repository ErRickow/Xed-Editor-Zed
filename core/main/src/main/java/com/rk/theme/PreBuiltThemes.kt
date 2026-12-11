package com.rk.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.rk.color.toHex
import com.rk.resources.getString
import com.rk.resources.strings
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import java.util.Properties

val blueberry =
    ThemeHolder(
        id = "blueberry-default",
        name = "BlueBerry",
        inheritBase = true,
        lightScheme =
            lightColorScheme(
                primary = Color(0xFF445E91),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD8E2FF),
                onPrimaryContainer = Color(0xFF001A41),
                secondary = Color(0xFF575E71),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFDBE2F9),
                onSecondaryContainer = Color(0xFF141B2C),
                tertiary = Color(0xFF715573),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFFBD7FC),
                onTertiaryContainer = Color(0xFF29132D),
                error = Color(0xFFBA1A1A),
                errorContainer = Color(0xFFFFDAD6),
                onError = Color(0xFFFFFFFF),
                onErrorContainer = Color(0xFF410002),
                background = Color(0xFFF9F9FF),
                onBackground = Color(0xFF1A1B20),
                surface = Color(0xFFF9F9FF),
                onSurface = Color(0xFF1A1B20),
                surfaceVariant = Color(0xFFE1E2EC),
                onSurfaceVariant = Color(0xFF44474F),
                outline = Color(0xFF74777F),
                inverseOnSurface = Color(0xFFF0F0F7),
                inverseSurface = Color(0xFF2F3036),
                inversePrimary = Color(0xFFADC6FF),
                surfaceTint = Color(0xFF445E91),
                outlineVariant = Color(0xFFC4C6D0),
                scrim = Color(0xFF000000),
            ),
        darkScheme =
            darkColorScheme(
                primary = Color(0xFFADC6FF),
                onPrimary = Color(0xFF102F60),
                primaryContainer = Color(0xFF2B4678),
                onPrimaryContainer = Color(0xFFD8E2FF),
                secondary = Color(0xFFBFC6DC),
                onSecondary = Color(0xFF293041),
                secondaryContainer = Color(0xFF3F4759),
                onSecondaryContainer = Color(0xFFDBE2F9),
                tertiary = Color(0xFFDEBCDF),
                onTertiary = Color(0xFF402843),
                tertiaryContainer = Color(0xFF583E5B),
                onTertiaryContainer = Color(0xFFFBD7FC),
                error = Color(0xFFFFB4AB),
                errorContainer = Color(0xFF93000A),
                onError = Color(0xFF690005),
                onErrorContainer = Color(0xFFFFDAD6),
                background = Color(0xFF111318),
                onBackground = Color(0xFFE2E2E9),
                surface = Color(0xFF111318),
                onSurface = Color(0xFFE2E2E9),
                surfaceVariant = Color(0xFF44474F),
                onSurfaceVariant = Color(0xFFC4C6D0),
                outline = Color(0xFF8E9099),
                inverseOnSurface = Color(0xFF2F3036),
                inverseSurface = Color(0xFFE2E2E9),
                inversePrimary = Color(0xFF445E91),
                surfaceTint = Color(0xFFD8E2FF),
                outlineVariant = Color(0xFF44474F),
                scrim = Color(0xFF000000),
            ),
        lightTokenColors = JsonArray(),
        darkTokenColors = JsonArray(),
        lightEditorColors = emptyList(),
        darkEditorColors = emptyList(),
        lightTerminalColors =
            Properties().also {
                it["foreground"] = Color(0xFF1A1B20).toHex()
                it["background"] = Color(0xFFF9F9FF).toHex()
                it["cursor"] = "#373b41"

                it["color0"] = "#1d1f21"
                it["color1"] = "#CC342B"
                it["color2"] = "#198844"
                it["color3"] = "#FBA922"
                it["color4"] = "#3971ED"
                it["color5"] = "#A36AC7"
                it["color6"] = "#3971ED"
                it["color7"] = "#c5c8c6"
                it["color8"] = "#969896"
                it["color9"] = "#CC342B"
                it["color10"] = "#198844"
                it["color11"] = "#FBA922"
                it["color12"] = "#3971ED"
                it["color13"] = "#A36AC7"
                it["color14"] = "#3971ED"
                it["color15"] = "#ffffff"

                it["color16"] = "#F96A38"
                it["color17"] = "#3971ED"
                it["color18"] = "#282a2e"
                it["color19"] = "#373b41"
                it["color20"] = "#b4b7b4"
                it["color21"] = "#e0e0e0"
            },
        darkTerminalColors =
            Properties().also {
                it["background"] = Color(0xFF111318).toHex()
                it["foreground"] = Color(0xFFE2E2E9).toHex()
                it["cursor"] = "#6e6a86"

                // black
                it["color0"] = "#393552"
                it["color8"] = "#6e6a86"

                // red
                it["color1"] = "#eb6f92"
                it["color9"] = "#eb6f92"

                // green
                it["color2"] = "#3e8fb0"
                it["color10"] = "#3e8fb0"

                // yellow
                it["color3"] = "#f6c177"
                it["color11"] = "#f6c177"

                // blue
                it["color4"] = "#9ccfd8"
                it["color12"] = "#9ccfd8"

                // magenta
                it["color5"] = "#c4a7e7"
                it["color13"] = "#c4a7e7"

                // cyan
                it["color6"] = "#ea9a97"
                it["color14"] = "#ea9a97"

                // white
                it["color7"] = "#e0def4"
                it["color15"] = "#e0def4"
            },
    )

val lime =
    ThemeHolder(
        id = "lime",
        name = "Lime",
        inheritBase = true,
        lightScheme =
            lightColorScheme(
                primary = Color(0xFF4C662B),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFCDEDA3),
                onPrimaryContainer = Color(0xFF354E16),
                secondary = Color(0xFF586249),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFDCE7C8),
                onSecondaryContainer = Color(0xFF404A33),
                tertiary = Color(0xFF386663),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFBCECE7),
                onTertiaryContainer = Color(0xFF1F4E4B),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF),
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF93000A),
                background = Color(0xFFF9FAEF),
                onBackground = Color(0xFF1A1C16),
                surface = Color(0xFFF9FAEF),
                onSurface = Color(0xFF1A1C16),
                surfaceVariant = Color(0xFFE1E4D5),
                onSurfaceVariant = Color(0xFF44483D),
                outline = Color(0xFF75796C),
                outlineVariant = Color(0xFFC5C8BA),
                scrim = Color(0xFF000000),
                inverseSurface = Color(0xFF2F312A),
                inverseOnSurface = Color(0xFFF1F2E6),
                inversePrimary = Color(0xFFB1D18A),
                surfaceTint = Color(0xFF4C662B),
                surfaceDim = Color(0xFFDADBD0),
                surfaceBright = Color(0xFFF9FAEF),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF3F4E9),
                surfaceContainer = Color(0xFFEEEFE3),
                surfaceContainerHigh = Color(0xFFE8E9DE),
                surfaceContainerHighest = Color(0xFFE2E3D8),
            ),
        darkScheme =
            darkColorScheme(
                primary = Color(0xFFB1D18A),
                onPrimary = Color(0xFF1F3701),
                primaryContainer = Color(0xFF354E16),
                onPrimaryContainer = Color(0xFFCDEDA3),
                secondary = Color(0xFFBFCBAD),
                onSecondary = Color(0xFF2A331E),
                secondaryContainer = Color(0xFF404A33),
                onSecondaryContainer = Color(0xFFDCE7C8),
                tertiary = Color(0xFFA0D0CB),
                onTertiary = Color(0xFF003735),
                tertiaryContainer = Color(0xFF1F4E4B),
                onTertiaryContainer = Color(0xFFBCECE7),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005),
                errorContainer = Color(0xFF93000A),
                onErrorContainer = Color(0xFFFFDAD6),
                background = Color(0xFF12140E),
                onBackground = Color(0xFFE2E3D8),
                surface = Color(0xFF12140E),
                onSurface = Color(0xFFE2E3D8),
                surfaceVariant = Color(0xFF44483D),
                onSurfaceVariant = Color(0xFFC5C8BA),
                outline = Color(0xFF8F9285),
                outlineVariant = Color(0xFF44483D),
                scrim = Color(0xFF000000),
                inverseSurface = Color(0xFFE2E3D8),
                inverseOnSurface = Color(0xFF2F312A),
                inversePrimary = Color(0xFF4C662B),
                surfaceTint = Color(0xFFB1D18A),
                surfaceDim = Color(0xFF12140E),
                surfaceBright = Color(0xFF383A32),
                surfaceContainerLowest = Color(0xFF0C0F09),
                surfaceContainerLow = Color(0xFF1A1C16),
                surfaceContainer = Color(0xFF1E201A),
                surfaceContainerHigh = Color(0xFF282B24),
                surfaceContainerHighest = Color(0xFF33362E),
            ),
        lightTokenColors = JsonArray(),
        darkTokenColors = JsonArray(),
        lightEditorColors = emptyList(),
        darkEditorColors = emptyList(),
        lightTerminalColors =
            Properties().also {
                it["foreground"] = Color(0xFF1A1C16).toHex()
                it["background"] = Color(0xFFF9FAEF).toHex()
                it["cursor"] = "#373b41"

                it["color0"] = "#1d1f21"
                it["color1"] = "#CC342B"
                it["color2"] = "#198844"
                it["color3"] = "#FBA922"
                it["color4"] = "#3971ED"
                it["color5"] = "#A36AC7"
                it["color6"] = "#3971ED"
                it["color7"] = "#c5c8c6"
                it["color8"] = "#969896"
                it["color9"] = "#CC342B"
                it["color10"] = "#198844"
                it["color11"] = "#FBA922"
                it["color12"] = "#3971ED"
                it["color13"] = "#A36AC7"
                it["color14"] = "#3971ED"
                it["color15"] = "#ffffff"

                it["color16"] = "#F96A38"
                it["color17"] = "#3971ED"
                it["color18"] = "#282a2e"
                it["color19"] = "#373b41"
                it["color20"] = "#b4b7b4"
                it["color21"] = "#e0e0e0"
            },
        darkTerminalColors =
            Properties().also {
                it["background"] = Color(0xFF12140E).toHex()
                it["foreground"] = Color(0xFFE2E3D8).toHex()
                it["cursor"] = "#6e6a86"

                // black
                it["color0"] = "#393552"
                it["color8"] = "#6e6a86"

                // red
                it["color1"] = "#eb6f92"
                it["color9"] = "#eb6f92"

                // green
                it["color2"] = "#3e8fb0"
                it["color10"] = "#3e8fb0"

                // yellow
                it["color3"] = "#f6c177"
                it["color11"] = "#f6c177"

                // blue
                it["color4"] = "#9ccfd8"
                it["color12"] = "#9ccfd8"

                // magenta
                it["color5"] = "#c4a7e7"
                it["color13"] = "#c4a7e7"

                // cyan
                it["color6"] = "#ea9a97"
                it["color14"] = "#ea9a97"

                // white
                it["color7"] = "#e0def4"
                it["color15"] = "#e0def4"
            },
    )

private fun buildTokenColors(rules: List<Pair<String, String>>): JsonArray =
    JsonArray().apply {
        rules.forEach { (scope, color) ->
            val settingsObj = JsonObject().apply { addProperty("foreground", color) }
            val ruleObj =
                JsonObject().apply {
                    addProperty("scope", scope)
                    add("settings", settingsObj)
                }
            add(ruleObj)
        }
    }

val zedOne =
    ThemeHolder(
        id = "zed-one",
        name = runCatching { "Zed One (${strings.default_option.getString()})" }.getOrDefault("Zed One (Default)"),
        inheritBase = true,
        lightScheme =
            lightColorScheme(
                primary = Color(0xFF5C78E2),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFDFE5FB),
                onPrimaryContainer = Color(0xFF1C2752),
                secondary = Color(0xFF3882B7),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFDCECF7),
                onSecondaryContainer = Color(0xFF103047),
                tertiary = Color(0xFFA449AB),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFF6DFF8),
                onTertiaryContainer = Color(0xFF3E1142),
                error = Color(0xFFD36151),
                onError = Color(0xFFFFFFFF),
                errorContainer = Color(0xFFFADAD5),
                onErrorContainer = Color(0xFF541B14),
                background = Color(0xFFFAFAFA),
                onBackground = Color(0xFF242529),
                surface = Color(0xFFEBEBEC),
                onSurface = Color(0xFF242529),
                surfaceVariant = Color(0xFFDFDFE0),
                onSurfaceVariant = Color(0xFF58585A),
                outline = Color(0xFFC9C9CA),
                outlineVariant = Color(0xFFDFDFE0),
                scrim = Color(0xFF000000),
                inverseSurface = Color(0xFF282C33),
                inverseOnSurface = Color(0xFFDCE0E5),
                inversePrimary = Color(0xFF74ADE8),
                surfaceTint = Color(0xFF5C78E2),
                surfaceDim = Color(0xFFFAFAFA),
                surfaceBright = Color(0xFFFFFFFF),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF4F4F5),
                surfaceContainer = Color(0xFFDCDCDD),
                surfaceContainerHigh = Color(0xFFDFDFE0),
                surfaceContainerHighest = Color(0xFFCACACA),
            ),
        darkScheme =
            darkColorScheme(
                primary = Color(0xFF74ADE8),
                onPrimary = Color(0xFF132235),
                primaryContainer = Color(0xFF293B5B),
                onPrimaryContainer = Color(0xFFDCE0E5),
                secondary = Color(0xFF6EB4BF),
                onSecondary = Color(0xFF102A2E),
                secondaryContainer = Color(0xFF294047),
                onSecondaryContainer = Color(0xFFDCE0E5),
                tertiary = Color(0xFFB477CF),
                onTertiary = Color(0xFF291435),
                tertiaryContainer = Color(0xFF422A50),
                onTertiaryContainer = Color(0xFFECDDF5),
                error = Color(0xFFD07277),
                onError = Color(0xFF2C1013),
                errorContainer = Color(0xFF4B2529),
                onErrorContainer = Color(0xFFF7D7D9),
                background = Color(0xFF282C33),
                onBackground = Color(0xFFDCE0E5),
                surface = Color(0xFF2F343E),
                onSurface = Color(0xFFDCE0E5),
                surfaceVariant = Color(0xFF363C46),
                onSurfaceVariant = Color(0xFFA9AFBC),
                outline = Color(0xFF464B57),
                outlineVariant = Color(0xFF363C46),
                scrim = Color(0xFF000000),
                inverseSurface = Color(0xFFEBEBEC),
                inverseOnSurface = Color(0xFF242529),
                inversePrimary = Color(0xFF5C78E2),
                surfaceTint = Color(0xFF74ADE8),
                surfaceDim = Color(0xFF282C33),
                surfaceBright = Color(0xFF3B414D),
                surfaceContainerLowest = Color(0xFF282C33),
                surfaceContainerLow = Color(0xFF2E343E),
                surfaceContainer = Color(0xFF3B414D),
                surfaceContainerHigh = Color(0xFF363C46),
                surfaceContainerHighest = Color(0xFF454A56),
            ),
        lightTokenColors =
            buildTokenColors(
                listOf(
                    "comment,punctuation.definition.comment" to "#A2A3A7",
                    "comment.block.documentation,comment.line.documentation" to "#7C7E86",
                    "constant,constant.language,support.constant" to "#C18401",
                    "constant.numeric,constant.language.boolean" to "#AD6E25",
                    "keyword,storage,storage.type,storage.modifier,keyword.control" to "#A449AB",
                    "entity.name.function,support.function,meta.function-call" to "#5B79E3",
                    "entity.name.tag,entity.other.attribute-name,entity.name.label" to "#5C78E2",
                    "entity.name.type,support.type,entity.name.class,support.class,keyword.operator" to "#3882B7",
                    "variable.parameter,variable.other.property,support.type.property-name,entity.name.tag.yaml" to
                        "#D3604F",
                    "string,string.quoted" to "#649F57",
                    "constant.character.escape,string.regexp" to "#7C7E86",
                    "variable,variable.other,identifier" to "#242529",
                    "punctuation,punctuation.separator,punctuation.terminator" to "#4D4F52",
                )
            ),
        darkTokenColors =
            buildTokenColors(
                listOf(
                    "comment,punctuation.definition.comment" to "#5D636F",
                    "comment.block.documentation,comment.line.documentation" to "#878E98",
                    "constant,constant.language,support.constant" to "#DFC184",
                    "constant.numeric,constant.language.boolean" to "#BF956A",
                    "keyword,storage,storage.type,storage.modifier,keyword.control" to "#B477CF",
                    "entity.name.function,support.function,meta.function-call" to "#73ADE9",
                    "entity.name.tag,entity.other.attribute-name,entity.name.label" to "#74ADE8",
                    "entity.name.type,support.type,entity.name.class,support.class,keyword.operator" to "#6EB4BF",
                    "variable.parameter,variable.other.property,support.type.property-name,entity.name.tag.yaml" to
                        "#D07277",
                    "string,string.quoted" to "#A1C181",
                    "constant.character.escape,string.regexp" to "#878E98",
                    "variable,variable.other,identifier" to "#ACB2BE",
                    "punctuation,punctuation.separator,punctuation.terminator" to "#B2B9C6",
                )
            ),
        lightEditorColors =
            listOf(
                EditorColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFFFAFAFA.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFFFAFAFA.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER, 0xFFB4B4BB.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFF44454B.toInt()),
                EditorColor(EditorColorScheme.CURRENT_LINE, 0xBFEBEBEC.toInt()),
                EditorColor(EditorColorScheme.TEXT_NORMAL, 0xFF242529.toInt()),
                EditorColor(EditorColorScheme.SELECTION_INSERT, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.SELECTION_HANDLE, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x3D5C78E2.toInt()),
                EditorColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, 0x665C79E2.toInt()),
                EditorColor(EditorColorScheme.LINE_DIVIDER, 0xFFDFDFE0.toInt()),
                EditorColor(EditorColorScheme.BLOCK_LINE, 0xFFDFDFE0.toInt()),
                EditorColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_TRACK, 0x00FAFAFA.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_THUMB, 0x4D7E8086.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, 0x265C78E2.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_UNDERLINE, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_ERROR, 0xFFD36151.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_WARNING, 0xFFA48819.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_TYPO, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFFEBEBEC.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFFC9C9CA.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFF242529.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFF58585A.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFFDFE5FB.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_MATCHED, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.COMMENT, 0xFFA2A3A7.toInt()),
                EditorColor(EditorColorScheme.KEYWORD, 0xFFA449AB.toInt()),
                EditorColor(EditorColorScheme.OPERATOR, 0xFF3882B7.toInt()),
                EditorColor(EditorColorScheme.LITERAL, 0xFF649F57.toInt()),
                EditorColor(EditorColorScheme.IDENTIFIER_NAME, 0xFF242529.toInt()),
                EditorColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFD3604F.toInt()),
                EditorColor(EditorColorScheme.FUNCTION_NAME, 0xFF5B79E3.toInt()),
                EditorColor(EditorColorScheme.ANNOTATION, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.HTML_TAG, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFF5C78E2.toInt()),
                EditorColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFF649F57.toInt()),
            ),
        darkEditorColors =
            listOf(
                EditorColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF282C33.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF282C33.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER, 0xFF4E5A5F.toInt()),
                EditorColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFFD0D4DA.toInt()),
                EditorColor(EditorColorScheme.CURRENT_LINE, 0xBF2F343E.toInt()),
                EditorColor(EditorColorScheme.TEXT_NORMAL, 0xFFACB2BE.toInt()),
                EditorColor(EditorColorScheme.SELECTION_INSERT, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.SELECTION_HANDLE, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x3D74ADE8.toInt()),
                EditorColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, 0x6674ADE8.toInt()),
                EditorColor(EditorColorScheme.LINE_DIVIDER, 0xFF363C46.toInt()),
                EditorColor(EditorColorScheme.BLOCK_LINE, 0xFF363C46.toInt()),
                EditorColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_TRACK, 0x00282C33.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_THUMB, 0x4D878A98.toInt()),
                EditorColor(EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, 0x2674ADE8.toInt()),
                EditorColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_UNDERLINE, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_ERROR, 0xFFD07277.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_WARNING, 0xFFDEC184.toInt()),
                EditorColor(EditorColorScheme.PROBLEM_TYPO, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFF2F343E.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFF464B57.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFFDCE0E5.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFFA9AFBC.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFF293B5B.toInt()),
                EditorColor(EditorColorScheme.COMPLETION_WND_TEXT_MATCHED, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.COMMENT, 0xFF5D636F.toInt()),
                EditorColor(EditorColorScheme.KEYWORD, 0xFFB477CF.toInt()),
                EditorColor(EditorColorScheme.OPERATOR, 0xFF6EB4BF.toInt()),
                EditorColor(EditorColorScheme.LITERAL, 0xFFA1C181.toInt()),
                EditorColor(EditorColorScheme.IDENTIFIER_NAME, 0xFFACB2BE.toInt()),
                EditorColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFD07277.toInt()),
                EditorColor(EditorColorScheme.FUNCTION_NAME, 0xFF73ADE9.toInt()),
                EditorColor(EditorColorScheme.ANNOTATION, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.HTML_TAG, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFF74ADE8.toInt()),
                EditorColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFFA1C181.toInt()),
            ),
        lightTerminalColors =
            Properties().also {
                it["background"] = "#fafafa"
                it["foreground"] = "#2a2c33"
                it["cursor"] = "#5c78e2"
                it["color0"] = "#000000"
                it["color1"] = "#de3e35"
                it["color2"] = "#3f953a"
                it["color3"] = "#d2b67c"
                it["color4"] = "#2f5af3"
                it["color5"] = "#950095"
                it["color6"] = "#0997b3"
                it["color7"] = "#bbbbbb"
                it["color8"] = "#555555"
                it["color9"] = "#de3e35"
                it["color10"] = "#3f953a"
                it["color11"] = "#d2b67c"
                it["color12"] = "#2f5af3"
                it["color13"] = "#a00095"
                it["color14"] = "#0bbcd6"
                it["color15"] = "#ffffff"
            },
        darkTerminalColors =
            Properties().also {
                it["background"] = "#282c34"
                it["foreground"] = "#abb2bf"
                it["cursor"] = "#74ade8"
                it["color0"] = "#282c34"
                it["color1"] = "#e06c75"
                it["color2"] = "#98c379"
                it["color3"] = "#e5c07b"
                it["color4"] = "#61afef"
                it["color5"] = "#c678dd"
                it["color6"] = "#56b6c2"
                it["color7"] = "#abb2bf"
                it["color8"] = "#636d83"
                it["color9"] = "#ea858b"
                it["color10"] = "#aad581"
                it["color11"] = "#ffd885"
                it["color12"] = "#85c1ff"
                it["color13"] = "#d398eb"
                it["color14"] = "#6ed5de"
                it["color15"] = "#fafafa"
            },
    )

val builtInThemes = listOf(zedOne)
