package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * The effects of the big emoji of private chat [chatId] (`REQUIREMENTS.md` FR-X32): asked for with [ask], one for each
 * tap, and [shown] over their emoji while those are on screen ([places]). The other person sees every effect asked for,
 * so a tap only asks where its effect can show: at most [AnimatedStickers.MAX_EFFECTS] are asked for or shown at once.
 *
 * Main thread only. [replay] plays an emoji's own sticker once more, and [watch] tells the other person that theirs
 * plays here.
 */
@Stable
internal class EmojiEffects(
    val chatId: Long,
    private val scope: CoroutineScope,
    private val ask: suspend (messageId: Long) -> Sticker?,
    private val replay: (BigEmoji) -> Unit,
    private val watch: (emoji: String) -> Unit,
) {
    val places = EmojiPlaces()

    private val playing = mutableStateListOf<EmojiEffect>()

    /** The effects to draw, the newest last, each until [end]. */
    val shown: List<EmojiEffect> get() = playing

    /** Whether the settings let effects play: no reduced motion, and stickers need not hold still. */
    var isEnabled by mutableStateOf(false)

    /** Whether the conversation is uncovered and has the focus, read whenever an effect would start. */
    var isInFront: () -> Boolean = { false }

    /** Messages are being selected: nothing plays. */
    var isSelecting = false
        set(value) {
            if (value && !field) playing.clear()
            field = value
        }

    /** The emoji of each message that had an effect: a 404 on it later only means that the taps came too fast. */
    private val withEffect = mutableMapOf<Long, BigEmoji>()
    private var waiting = 0
    private var lastId = 0

    val mayPlay: Boolean get() = isEnabled && !isSelecting && isInFront()

    private val hasRoom: Boolean get() = waiting + playing.size < AnimatedStickers.MAX_EFFECTS

    /**
     * The user tapped [emoji]: asks for its effect at once and shows it. The answer is whether the emoji has effects;
     * null where the tap does nothing, with no room for one more effect.
     */
    fun tap(emoji: BigEmoji): Deferred<Boolean>? {
        if (!mayPlay || !hasRoom) return null
        waiting++
        return scope.async(start = CoroutineStart.UNDISPATCHED) {
            val sticker =
                try {
                    ask(emoji.messageId)
                } finally {
                    waiting--
                }
            if (sticker != null) {
                show(emoji, sticker, isOwn = true)
            } else if (!hadEffect(emoji)) {
                replay(emoji)
            }
            hadEffect(emoji)
        }
    }

    /** Runs [action] once none of the quick [taps] turns out to be on an emoji with effects. */
    fun ifNone(
        vararg taps: Deferred<Boolean>,
        action: () -> Unit,
    ) {
        scope.launch { if (taps.none { it.await() }) action() }
    }

    /** The other person tapped a big emoji: its effect plays only while that emoji is on screen. */
    fun onTapByOther(tap: EmojiEffectTap) {
        val emoji = places.find(tap.messageId)
        if (emoji != null && mayPlay && hasRoom) show(emoji, tap.effect, isOwn = false)
    }

    /** The newest heart of the user's own that started: only it beats, however many are on screen. */
    var beating: EmojiEffect? = null
        private set

    /** The first frame of [effect] is on screen. */
    fun onStart(effect: EmojiEffect) {
        if (effect.isBeatingHeart) beating = effect
        if (!effect.isOwn) watch(effect.over.emoji)
    }

    /** [effect] is over, or could not play. */
    fun end(effect: EmojiEffect) {
        playing -= effect
    }

    /** An emoji or the bars moved: ends the effects of what is out of sight. */
    fun endOutOfSight() {
        if (playing.isNotEmpty()) playing.removeAll { !places.isOnScreen(it.over) }
    }

    /** [emoji] was deleted or edited, or its row left the list. */
    fun endOver(emoji: BigEmoji) {
        playing.removeAll { it.over == emoji }
    }

    private fun show(
        emoji: BigEmoji,
        sticker: Sticker,
        isOwn: Boolean,
    ) {
        withEffect[emoji.messageId] = emoji
        if (mayPlay && places.isOnScreen(emoji)) playing += EmojiEffect(++lastId, emoji, sticker, isOwn)
    }

    private fun hadEffect(emoji: BigEmoji): Boolean = withEffect[emoji.messageId] == emoji
}

/** The effects of the conversation's big emoji; null outside a private chat's conversation. */
internal val LocalEmojiEffects = staticCompositionLocalOf<EmojiEffects?> { null }
