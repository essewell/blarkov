package com.blarkov.game.ui

/**
 * What the player can set (docs/SCREENS.md 14). Slides have [NOTCHES] + 1 positions, 0 is off and [NOTCHES] is full.
 * Changes count at once; there is no Save. The save text is [encode], which [decode] reads back, ignoring what it does not know.
 */
data class Settings(
    val sound: Int = NOTCHES,
    val music: Int = 3,
    val vibration: Int = 3,
    val shake: Int = 3,
    val leftHanded: Boolean = false,
    val hints: Boolean = true,
    /** Index into [HUD_SCALES]. */
    val hudSize: Int = 1,
) {
    /** 0..1 for a slide. */
    fun level(notch: Int): Float = notch.coerceIn(0, NOTCHES) / NOTCHES.toFloat()

    val hudScale: Float get() = HUD_SCALES[hudSize.coerceIn(0, HUD_SCALES.lastIndex)]

    fun encode(): String = "sound=$sound;music=$music;vibration=$vibration;shake=$shake;left=${if (leftHanded) 1 else 0};hints=${if (hints) 1 else 0};hud=$hudSize"

    companion object {
        const val NOTCHES = 4
        val NOTCH_WORDS = listOf("Off", "Low", "Half", "High", "Full")
        val HUD_WORDS = listOf("Small", "Normal", "Large")
        /** Never under 48 dp: the raid's keys are drawn at 56 and scale from there. */
        val HUD_SCALES = floatArrayOf(0.9f, 1.0f, 1.15f)

        fun decode(text: String?): Settings {
            val kv = text.orEmpty().split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 } }.associate { it[0] to it[1] }
            val d = Settings()
            fun notch(k: String, def: Int) = (kv[k]?.toIntOrNull() ?: def).coerceIn(0, NOTCHES)
            fun flag(k: String, def: Boolean) = kv[k]?.let { it == "1" } ?: def
            return Settings(
                notch("sound", d.sound), notch("music", d.music), notch("vibration", d.vibration), notch("shake", d.shake),
                flag("left", d.leftHanded), flag("hints", d.hints), (kv["hud"]?.toIntOrNull() ?: d.hudSize).coerceIn(0, HUD_SCALES.lastIndex),
            )
        }
    }
}
