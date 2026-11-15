package com.example.andromacs.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.andromacs.R

/**
 * The bundled monospace family — JetBrains Mono (S-034, ADR-0021, T-188).
 *
 * Every monospace surface (editor, outline raw line, agenda, help, KeyBar) used
 * the system monospace family, but OEM font themes replace that family on
 * some devices with a non-monospaced face: org tables, aligned character by
 * character by `OrgTable`, then render with uneven columns (§1 of S-034).
 *
 * Bundling the four static JetBrains Mono faces guarantees an equal glyph
 * advance on any device, independent of system font settings. All four
 * weight×style combinations are registered so bold/italic spans of the org
 * faces (S-030) never fall back to the system family.
 *
 * TTF files are vendored from JetBrains Mono v2.304, licensed under the SIL
 * Open Font License 1.1 — the licence text lives in
 * `third_party/JetBrainsMono-OFL.txt`.
 */
val AppMono: FontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.jetbrains_mono_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.jetbrains_mono_bold_italic, FontWeight.Bold, FontStyle.Italic),
)
