package dev.kyralabs.pingogram.core.testing

import android.graphics.RenderNode
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule

/**
 * Lets [millis] pass on a 60 Hz display, whose window draws only in the frames something in it asked for, as on a
 * device (Robolectric draws nothing by itself); how many it drew. For a rule whose clock does not advance by itself.
 */
fun AndroidComposeTestRule<*, out ComponentActivity>.windowFrames(millis: Long): Int {
    val end = mainClock.currentTime + millis
    var frames = 0
    while (mainClock.currentTime < end) {
        mainClock.advanceTimeByFrame()
        waitForIdle()
        if (activity.window.decorView.drawIfAsked()) frames++
    }
    return frames
}

private fun View.drawIfAsked(): Boolean {
    if (composeView()?.isDirty != true) return false
    val window = RenderNode("window").apply { setPosition(0, 0, width, height) }
    draw(window.beginRecording(width, height))
    window.endRecording()
    return true
}

/** The view Compose draws in, the first below this one. */
private fun View.composeView(): View? =
    when {
        javaClass.simpleName == "AndroidComposeView" -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).composeView() }
        else -> null
    }
