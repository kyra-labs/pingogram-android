package dev.kyralabs.pingogram.feature.chat.ui.effect

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import kotlinx.coroutines.Deferred

/** A big [emoji] whose taps ask for its [effects]. */
@Immutable
internal data class EffectEmoji(
    val effects: EmojiEffects,
    val emoji: BigEmoji,
) {
    /** Whether a tap asks for an effect now; where it does not, taps work as on any other message. */
    val takesTaps: Boolean get() = effects.mayPlay

    fun tap(): Deferred<Boolean>? = effects.tap(emoji)
}

/** [bubble]'s big emoji where its taps play effects; null for other content and outside a private chat. */
@Composable
internal fun effectEmojiOf(bubble: ChatItem.Bubble): EffectEmoji? {
    val effects = LocalEmojiEffects.current ?: return null
    return bubble.bigEmoji(effects.chatId)?.let { EffectEmoji(effects, it) }
}

/**
 * Screen readers' click on the message of [target]: "Play effect", while the settings let effects play and no messages
 * are being selected. Goes outside a modifier that clears the semantics within.
 */
internal fun Modifier.playEffectOnClick(
    target: EffectEmoji?,
    resources: Resources,
    selecting: Boolean,
): Modifier =
    if (target == null || selecting) {
        this
    } else {
        semantics {
            if (target.effects.isEnabled) {
                onClick(label = resources.getString(R.string.message_action_play_effect)) { target.tap() != null }
            }
        }
    }

/** Tells the effects of [target] where its emoji is, from its first placement until it leaves; nothing without one. */
internal fun Modifier.effectPlace(target: EffectEmoji?): Modifier =
    if (target == null) this else this then EffectPlaceElement(target)

private data class EffectPlaceElement(
    val target: EffectEmoji,
) : ModifierNodeElement<EffectPlaceNode>() {
    override fun create() = EffectPlaceNode(target)

    override fun update(node: EffectPlaceNode) = node.update(target)

    override fun InspectorInfo.inspectableProperties() {
        name = "effectPlace"
    }
}

private class EffectPlaceNode(
    private var target: EffectEmoji,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    fun update(target: EffectEmoji) {
        if (target == this.target) return
        val placed = coordinates
        leave()
        this.target = target
        placed?.let(::onGloballyPositioned)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        target.effects.places.place(target.emoji, coordinates)
        target.effects.endOutOfSight()
    }

    override fun onDetach() = leave()

    private fun leave() {
        val placed = coordinates ?: return
        coordinates = null
        if (target.effects.places.remove(target.emoji, placed)) target.effects.endOver(target.emoji)
    }
}
