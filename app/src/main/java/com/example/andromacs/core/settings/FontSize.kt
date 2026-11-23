package com.example.andromacs.core.settings

/**
 * UI font size setting (S-043 FR-1, T-251): scales the Material 3 typography
 * of every screen by [scale]. [M] is the current look 1:1 (scale 1.0) and the
 * default; the value persists in DataStore under `font_size` ([storageName]).
 *
 * The scale factors are the accepted default of OQ-S043-9 (0.8/0.9/1.0/1.2);
 * calibration happens during dogfood, not here.
 */
enum class FontSize(val storageName: String, val scale: Float) {
    XS("xs", 0.8f),
    S("s", 0.9f),
    M("m", 1.0f),
    L("l", 1.2f),
    ;

    companion object {
        /**
         * Parses the stored `font_size` value; a missing or unknown name falls
         * back to [M] (the default look), never crashes on foreign data.
         */
        fun fromStorageName(name: String?): FontSize =
            entries.firstOrNull { it.storageName == name } ?: M
    }
}