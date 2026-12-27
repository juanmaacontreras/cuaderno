package com.juanma.kit

import org.junit.Assert.assertEquals
import org.junit.Test

/** Saved notes have these colours in them: a new look moves the others and never these. */
class SavedColoursTest {
    @Test
    fun theyStayPut() {
        val expected = mapOf(
            "RED" to 0xFFBF616A, "GREEN" to 0xFFA3BE8C, "YELLOW" to 0xFFEBCB8B, "ORANGE" to 0xFFD08770,
            "ACCENT" to 0xFF88C0D0, "ACCENT_DEEP" to 0xFF5E81AC, "GREEN_DEEP" to 0xFF7FA05F,
        )
        val actual = mapOf(
            "RED" to Ui.RED, "GREEN" to Ui.GREEN, "YELLOW" to Ui.YELLOW, "ORANGE" to Ui.ORANGE,
            "ACCENT" to Ui.ACCENT, "ACCENT_DEEP" to Ui.ACCENT_DEEP, "GREEN_DEEP" to Ui.GREEN_DEEP,
        )
        for ((name, value) in expected) assertEquals(name, value.toInt(), actual[name])
    }
}
