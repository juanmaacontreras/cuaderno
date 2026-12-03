package com.juanma.kit

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Saved notes use these colours (dark paper, ink, highlighters), so a new look
 * adds tones and never moves these.
 */
class NordTest {
    @Test
    fun nordStaysPut() {
        val expected = mapOf(
            "BG" to 0xFF2E3440, "SURFACE" to 0xFF3B4252, "RAISED" to 0xFF434C5E,
            "MUTED" to 0xFF4C566A, "DIM" to 0xFF8792A8, "TEXT" to 0xFFD8DEE9,
            "BRIGHT" to 0xFFECEFF4, "ACCENT" to 0xFF88C0D0, "RED" to 0xFFBF616A,
            "GREEN" to 0xFFA3BE8C, "YELLOW" to 0xFFEBCB8B, "ACCENT_DEEP" to 0xFF5E81AC,
            "GREEN_DEEP" to 0xFF7FA05F, "ORANGE" to 0xFFD08770,
        )
        val actual = mapOf(
            "BG" to Ui.BG, "SURFACE" to Ui.SURFACE, "RAISED" to Ui.RAISED,
            "MUTED" to Ui.MUTED, "DIM" to Ui.DIM, "TEXT" to Ui.TEXT,
            "BRIGHT" to Ui.BRIGHT, "ACCENT" to Ui.ACCENT, "RED" to Ui.RED,
            "GREEN" to Ui.GREEN, "YELLOW" to Ui.YELLOW, "ACCENT_DEEP" to Ui.ACCENT_DEEP,
            "GREEN_DEEP" to Ui.GREEN_DEEP, "ORANGE" to Ui.ORANGE,
        )
        for ((name, value) in expected) assertEquals(name, value.toInt(), actual[name])
    }
}
