package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.ui.sticker.CustomEmojiRenderer
import kotlinx.collections.immutable.toImmutableMap

/**
 * Emoji statuses for tests and goldens: still custom emoji drawn on the test's canvas, with no TDLib file behind them,
 * a two-color star and a single-color heart that takes the name's color.
 */
internal object EmojiStatusFakes {
    const val STAR = 1L

    const val HEART = 2L

    val all: Map<Long, CustomEmoji> =
        listOf(STAR to "⭐", HEART to "❤️").associate { (id, emoji) ->
            id to
                CustomEmoji(
                    id = id,
                    sticker =
                        Sticker(
                            setId = 1,
                            width = 100,
                            height = 100,
                            emoji = emoji,
                            format = StickerFormat.Webp,
                            thumbnail = null,
                            file = FileRef(id.toInt(), size = 1_000),
                        ),
                    needsRepainting = id == HEART,
                )
        }

    /** A renderer of these pictures, with no animated stickers, knowing them all. */
    fun renderer(): CustomEmojiRenderer =
        CustomEmojiRenderer(stickers = null, stills = { fileId, size -> picture(fileId, size) }).apply {
            emoji = all.toImmutableMap()
        }

    private fun picture(
        fileId: Int,
        size: Int,
    ): ImageBitmap {
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val half = size / 2f
        if (fileId.toLong() == STAR) {
            paint.color = PINK
            canvas.drawCircle(half, half, half, paint)
            paint.color = VIOLET
            canvas.drawCircle(half, half, half / 2, paint)
        } else {
            // Black: the name's color replaces it.
            paint.color = BLACK
            canvas.drawCircle(half * 0.6f, half * 0.7f, half * 0.45f, paint)
            canvas.drawCircle(half * 1.4f, half * 0.7f, half * 0.45f, paint)
            canvas.drawRect(half * 0.4f, half * 0.8f, half * 1.6f, half * 1.1f, paint)
            canvas.drawCircle(half, half * 1.5f, half * 0.35f, paint)
        }
        return bitmap.asImageBitmap()
    }

    // Test artwork, not theme colors.
    private const val PINK = 0xFFE91E63.toInt()
    private const val VIOLET = 0xFF7C4DFF.toInt()
    private const val BLACK = 0xFF000000.toInt()
}
