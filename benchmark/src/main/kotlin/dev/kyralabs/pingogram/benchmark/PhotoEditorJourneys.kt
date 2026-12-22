package dev.kyralabs.pingogram.benchmark

import android.graphics.Point
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/*
 * The photo editor's journeys (PhotoEditorBenchmark, docs/PERFORMANCE.md §9 "The photo editor"). They stay in Saved
 * Messages and send nothing: the only buttons they tap are the share sheet's "Open chat", the attach preview's "Edit"
 * and "Remove", and the editor's "Draw" and "Discard". These controls have no test tags, so they are found by what
 * they say in English, as the media viewer's journeys find a photo (MediaJourneys.kt).
 */

/**
 * Brings the photo into Saved Messages' attach preview, with no other app's screen on the way: shared with the app
 * ([sharePhoto]), whose share sheet lists its chats, Saved Messages first. With exactly one chat picked the sheet
 * sends nothing: its button is "Open chat", which opens the chat with the photo in its attach preview. With several
 * picked it is "Send", which no journey taps.
 */
internal fun MacrobenchmarkScope.openPhotoPreview() {
    sharePhoto()
    val row = By.checkable(true).hasDescendant(By.text(SAVED_MESSAGES))
    settled(row, "Saved Messages in the share sheet").click()
    settled(By.text(OPEN_CHAT), "\"$OPEN_CHAT\" in the share sheet").click()
    // Shown once the photo is prepared.
    settled(By.desc(EDIT), "\"$EDIT\" in the attach preview")
}

/** Opens the photo editor from the attach preview and waits until it shows the photo, which enables "Done". */
internal fun MacrobenchmarkScope.openPhotoEditor() {
    settled(By.desc(EDIT), "\"$EDIT\" in the attach preview").click()
    device.wait(Until.findObject(By.clickable(true).enabled(true).hasDescendant(By.text(DONE), 1)), TIMEOUT_MS)
        ?: screenMissing("The photo editor showed no photo within $TIMEOUT_MS ms.")
}

/** Switches the open photo editor to drawing. */
internal fun MacrobenchmarkScope.startDrawing() {
    settled(By.text(DRAW), "\"$DRAW\" in the photo editor").click()
    settled(By.desc(drawing(0)), "The photo to draw on")
}

/**
 * Draws [STROKES] wavy lines across the photo, one below the other. The photo, 4 : 3, is centred in the canvas; the
 * lines keep to the middle of it, clear of the system's back gesture along the sides.
 */
internal fun MacrobenchmarkScope.drawStrokes(canvas: UiObject2) {
    val bounds = canvas.visibleBounds
    val width = (minOf(bounds.width(), bounds.height() * PHOTO_WIDTH / PHOTO_HEIGHT) * DRAWN_PART).toInt()
    val height = width * PHOTO_HEIGHT / PHOTO_WIDTH
    repeat(STROKES) { stroke ->
        val y = bounds.centerY() - height / 2 + height * stroke / (STROKES - 1)
        val points =
            Array(WAVES + 1) { wave ->
                val up = if (wave % 2 == 0) 1 else -1
                Point(bounds.centerX() - width / 2 + width * wave / WAVES, y + up * height / STROKES)
            }
        device.swipe(points, STEPS_PER_WAVE)
    }
}

/** The photo the open editor draws on, with [strokes] on it. */
internal fun MacrobenchmarkScope.drawingCanvas(strokes: Int): UiObject2 =
    device.wait(Until.findObject(By.desc(drawing(strokes))), TIMEOUT_MS)
        ?: screenMissing("The photo editor does not show $strokes strokes.")

/**
 * Leaves the photo editor, dropping what was drawn, and removes the photo from the attach preview, which closes with
 * its last photo and deletes the app's copy of it: nothing is sent, and nothing of the photo stays in the app.
 */
internal fun MacrobenchmarkScope.dropPhoto() {
    if (!device.hasObject(By.desc(REMOVE))) {
        device.pressBack()
        // Asked only once something was drawn.
        device.wait(Until.findObject(By.text(DISCARD)), DISCARD_WAIT_MS)?.click()
    }
    settled(By.desc(REMOVE), "\"$REMOVE\" in the attach preview").click()
    if (!device.wait(Until.gone(By.desc(REMOVE)), TIMEOUT_MS)) screenMissing("The attach preview did not close.")
    device.waitForIdle()
}

/** What [selector] finds once it has stopped moving ([settledObject]): the sheets and the dialog spring in. */
private fun MacrobenchmarkScope.settled(
    selector: BySelector,
    name: String,
): UiObject2 =
    settledObject { device.wait(Until.findObject(selector), TIMEOUT_MS) }
        ?: screenMissing("$name did not show within $TIMEOUT_MS ms.")

/** What the editor's canvas says with [strokes] lines on it (feature:media's `photo_editor_drawing`). */
private fun drawing(strokes: Int) = "Drawing, $strokes strokes"

// What the controls say: feature:chat's strings (the share sheet, the attach preview), then feature:media's.
private const val SAVED_MESSAGES = "Saved Messages"
private const val OPEN_CHAT = "Open chat"
private const val EDIT = "Edit Photo 1 of 1"
private const val REMOVE = "Remove Photo 1 of 1"
private const val DONE = "Done"
private const val DRAW = "Draw"
private const val DISCARD = "Discard"

/** The strokes `docs/adr/0054-photo-editor.md` §6 budgets. */
internal const val STROKES = 20

/** The photo's shape, 8160 × 6120. */
private const val PHOTO_WIDTH = 4
private const val PHOTO_HEIGHT = 3

/** How much of the photo's width and height the lines take. */
private const val DRAWN_PART = 0.6f

/** A line's zigzags, and the touch events of each, 5 ms apart: about a third of a second a line. */
private const val WAVES = 8
private const val STEPS_PER_WAVE = 8

/** How long the journeys wait for a screen, the 50-megapixel photo's preparation included. */
private const val TIMEOUT_MS = 20_000L

/** How long the question before leaving a drawing is waited for: an editor without changes just closes. */
private const val DISCARD_WAIT_MS = 2_000L
