package dev.kyralabs.pingogram.feature.chat.ui.kept

import android.os.Bundle

/**
 * The conversation at [place] after it left the screen, as it may come back: the account it was of (its slot, and
 * [userId] where TDLib had said it), whether its chat was in a chat list ([wasListed]), and its [state].
 */
internal class LeftConversation(
    val place: ConversationPlace,
    val account: Int,
    val userId: Long?,
    val wasListed: Boolean,
    private val saved: Bundle?,
    /** The conversation while its view models live on, which may still change what they hold; asked, not [saved]. */
    private val alive: KeptConversation? = null,
) {
    val isAlive get() = alive != null

    val state: Bundle get() = alive?.save() ?: saved ?: Bundle.EMPTY

    fun toBundle() =
        Bundle().apply {
            putLong(KEY_CHAT, place.chatId)
            putString(KEY_SPOT, place.spot)
            putInt(KEY_ACCOUNT, account)
            userId?.let { putLong(KEY_USER, it) }
            putBoolean(KEY_LISTED, wasListed)
            putBundle(KEY_STATE, state)
        }

    companion object {
        /** The conversation [toBundle] saved as [bundle]; null for an empty one. */
        fun of(bundle: Bundle): LeftConversation? {
            val spot = bundle.getString(KEY_SPOT) ?: return null
            return LeftConversation(
                place = ConversationPlace(bundle.getLong(KEY_CHAT), spot),
                account = bundle.getInt(KEY_ACCOUNT),
                userId = if (bundle.containsKey(KEY_USER)) bundle.getLong(KEY_USER) else null,
                wasListed = bundle.getBoolean(KEY_LISTED),
                saved = bundle.getBundle(KEY_STATE),
            )
        }

        private const val KEY_CHAT = "chat"
        private const val KEY_SPOT = "spot"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_USER = "user"
        private const val KEY_LISTED = "listed"
        private const val KEY_STATE = "state"
    }
}
