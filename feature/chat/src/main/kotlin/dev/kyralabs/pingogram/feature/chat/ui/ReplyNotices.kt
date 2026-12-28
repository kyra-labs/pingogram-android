package dev.kyralabs.pingogram.feature.chat.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReplaceMedia

/**
 * What [effect] does on screen and the snackbar it leaves (empty for none): a message's link goes to the clipboard
 * through [copyText], with "Link copied" before Android 13, which confirms copies itself; the replacement's picker
 * opens through [pick], or the snackbar says no app can; a found date or address opens the calendar's new event or a
 * maps app, or the snackbar says there is none; a selection that is not the message's text says so.
 */
internal fun Context.replyNotice(
    effect: ReplyEffect,
    resources: Resources,
    copyText: Context.(text: String) -> Unit,
    pick: (ReplaceMedia) -> Boolean,
): String =
    when (effect) {
        is ReplyEffect.CopyLink -> {
            copyText(effect.link)
            if (confirmsCopies) "" else resources.getString(R.string.message_link_copied)
        }

        is ReplyEffect.CopyCode -> {
            copyText(effect.code)
            if (confirmsCopies) "" else resources.getString(R.string.message_code_copied)
        }

        is ReplyEffect.Pick -> {
            if (pick(effect.kind)) "" else resources.getString(R.string.attach_no_picker_app)
        }

        is ReplyEffect.AddToCalendar -> {
            if (opens(calendarIntent(effect))) "" else resources.getString(R.string.message_no_calendar_app)
        }

        is ReplyEffect.OpenInMaps -> {
            if (opens(mapsIntent(effect.address))) "" else resources.getString(R.string.message_no_maps_app)
        }

        ReplyEffect.QuoteUnavailable -> {
            resources.getString(R.string.quote_unavailable)
        }
    }

/** Starts [intent]'s activity; false where no app on the device handles it. */
private fun Context.opens(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/** Whether Android says itself that something was copied. */
private val confirmsCopies: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
