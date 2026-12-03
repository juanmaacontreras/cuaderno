package com.cuaderno.app

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPopupMenu

/** The ⋮ menu says which version is installed, so he never has to guess whether he is up to date. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1152dp-h720dp-land-mdpi")
class MenuVersionTest {
    @Test fun theMenuSaysTheVersion() {
        WriteActivity.lowLatency = false
        val screen = Robolectric.buildActivity(WriteActivity::class.java).setup().get()
        find(screen.window.decorView, Strings.MORE)!!.performClick()
        val menu = ShadowPopupMenu.getLatestPopupMenu().menu
        val titles = (0 until menu.size()).map { menu.getItem(it).title.toString() }
        assertTrue(titles.toString(), titles.any { it.startsWith("Versión ") && it.endsWith("buscar actualización") })
    }

    private fun find(view: android.view.View, text: String): android.view.View? {
        if (view.contentDescription?.toString() == text) return view
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }
}
