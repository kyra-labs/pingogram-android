package dev.kyralabs.pingogram.feature.calls.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.notifications.CallNotificationBuilder
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.ActiveGroupCall
import dev.kyralabs.pingogram.feature.calls.CallManager
import dev.kyralabs.pingogram.feature.calls.CallPhase
import dev.kyralabs.pingogram.feature.calls.GroupCallManager
import dev.kyralabs.pingogram.feature.calls.GroupCallPhase
import dev.kyralabs.pingogram.feature.calls.R
import dev.kyralabs.pingogram.feature.calls.engine.RemoteVideo
import dev.kyralabs.pingogram.feature.calls.slot
import dev.kyralabs.pingogram.feature.calls.ui.CallActivity
import dev.kyralabs.pingogram.feature.calls.ui.GroupCallActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts the notification of the user's call (`core:notifications`' [CallNotificationBuilder]) as [CallManager.call]
 * changes: ringing while an incoming call rings, then the ongoing call, and none once it ended; and the voice chat's as
 * [GroupCallManager.call] changes (one call at a time, so one notification). It is also the
 * notification of [CallService], which uses the same id, so posting here updates the service's. Android takes a
 * call-style notification only from a foreground service or with a full-screen intent, so it posts through
 * [CallNotificationPoster], which waits for the service where it must ([CallServiceForeground]). Nothing it posts can
 * end the app: a failure is logged by its kind and the next change shows.
 */
@Singleton
class CallNotifications
    @Inject
    internal constructor(
        @param:ApplicationContext private val context: Context,
        private val callManager: CallManager,
        private val groupCallManager: GroupCallManager,
        private val builder: CallNotificationBuilder,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) {
        private val poster = CallNotificationPoster(SystemCallNotifier(context))

        fun start() {
            poster.clearLeftover(
                callGoingOn = !callManager.call.value.isOver() || !groupCallManager.call.value.isOver(),
            )
            scope.launch {
                callManager.call
                    .map { it?.let { call -> Shown(call) } }
                    .distinctUntilChanged()
                    .combine(CallServiceForeground.running) { shown, foreground -> shown to foreground }
                    .distinctUntilChanged()
                    .collect { (shown, foreground) ->
                        guarded {
                            if (shown == null || shown.ended) {
                                // A voice chat may have taken the line (and the notification) meanwhile.
                                if (groupCallManager.call.value.isOver()) poster.cancel()
                            } else {
                                poster.show(build(shown.call), foreground, headsUp(shown.call))
                            }
                        }
                    }
            }
            scope.launch {
                groupCallManager.call
                    .map { it?.let { call -> GroupShown(call) } }
                    .distinctUntilChanged()
                    .combine(CallServiceForeground.running) { shown, foreground -> shown to foreground }
                    .distinctUntilChanged()
                    .collect { (shown, foreground) ->
                        guarded {
                            if (shown == null || shown.ended) {
                                if (callManager.call.value.isOver()) poster.cancel()
                            } else {
                                poster.show(build(shown.call), foreground, headsUp = null)
                            }
                        }
                    }
            }
        }

        /** Shows one change; a failure to build or post it is logged by its kind only, and the next change shows. */
        private suspend fun guarded(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Whatever building or posting a notification throws must not end the app, and the call with it.
                @Suppress("TooGenericExceptionCaught") e: RuntimeException,
            ) {
                Log.w(TAG, "Could not show the call's notification: ${e.javaClass.simpleName}")
            }
        }

        /**
         * The ringing call's notification where Android takes no call style from the app: a plain heads-up notification
         * with "Answer" and "Decline" ([CallNotificationPoster]); null for any other call.
         */
        private fun headsUp(call: ActiveCall): (suspend () -> Notification)? =
            if (!call.isOutgoing && call.phase is CallPhase.Ringing) {
                {
                    builder.incomingHeadsUp(
                        userId = call.userId,
                        content = CallActivity.pendingIntent(context, CallActivity.ACTION_SHOW),
                        answer =
                            action(
                                R.string.call_answer,
                                CallActivity.pendingIntent(context, CallActivity.ACTION_ANSWER),
                            ),
                        decline =
                            action(
                                R.string.call_decline,
                                CallActionReceiver.pendingIntent(context, CallActionReceiver.ACTION_DECLINE),
                            ),
                        isVideo = call.isVideoNotification,
                        slot = call.slot,
                    )
                }
            } else {
                null
            }

        private fun action(
            @StringRes label: Int,
            intent: PendingIntent,
        ) = NotificationCompat.Action.Builder(null, context.getString(label), intent).build()

        /** The notification of voice chat [call] now: where it is, the timer once connected, and "Leave". */
        suspend fun build(call: ActiveGroupCall): Notification =
            builder.voiceChat(
                chatId = call.chatId,
                status = context.getString(call.statusText()),
                connectedAtWallMillis = call.connectedAtMillis?.toWallClock(),
                content = GroupCallActivity.pendingIntent(context, GroupCallActivity.ACTION_SHOW),
                leave = CallActionReceiver.pendingIntent(context, CallActionReceiver.ACTION_LEAVE),
                slot = call.slot,
            )

        /**
         * A notification [CallService] can enter the foreground with at once, without looking anything up: the call's
         * own if it shows already (so a ringing call keeps ringing), else a silent one saying where the call or voice
         * chat going on is. [build] replaces it.
         */
        fun immediate(): Notification {
            val shown =
                context
                    .getSystemService(NotificationManager::class.java)
                    .activeNotifications
                    .firstOrNull { it.id == ID }
                    ?.notification
            if (shown != null) return shown
            val call = callManager.call.value?.takeIf { it.phase !is CallPhase.Ended }
            val group = groupCallManager.call.value?.takeIf { !it.isOver() }
            val status = call?.statusText() ?: group?.statusText()
            val content =
                if (call == null && group != null) {
                    GroupCallActivity.pendingIntent(context, GroupCallActivity.ACTION_SHOW)
                } else {
                    CallActivity.pendingIntent(context, CallActivity.ACTION_SHOW)
                }
            return builder.placeholder(status?.let { context.getString(it) }, content)
        }

        /** The notification [call] shows now; [CallService] replaces its first one ([immediate]) with it. */
        suspend fun build(call: ActiveCall): Notification {
            val content = CallActivity.pendingIntent(context, CallActivity.ACTION_SHOW)
            return if (!call.isOutgoing && call.phase is CallPhase.Ringing) {
                builder.incoming(
                    userId = call.userId,
                    content = content,
                    answer = CallActivity.pendingIntent(context, CallActivity.ACTION_ANSWER),
                    decline = CallActionReceiver.pendingIntent(context, CallActionReceiver.ACTION_DECLINE),
                    fullScreen = canUseFullScreenIntent(),
                    isVideo = call.isVideoNotification,
                    slot = call.slot,
                )
            } else {
                builder.ongoing(
                    userId = call.userId,
                    status = context.getString(call.statusText()),
                    connectedAtWallMillis = call.connectedAtMillis?.toWallClock(),
                    content = content,
                    hangUp = CallActionReceiver.pendingIntent(context, CallActionReceiver.ACTION_HANG_UP),
                    stopSharing =
                        CallActionReceiver
                            .pendingIntent(context, CallActionReceiver.ACTION_STOP_SHARING)
                            .takeIf { call.video.isSharingScreen },
                    isVideo = call.isVideoNotification,
                    slot = call.slot,
                )
            }
        }

        /**
         * Android 14+ lets apps use full-screen intents only with the user's consent (`USE_FULL_SCREEN_INTENT`, which
         * calling apps get by default); without it the incoming call shows as a heads-up notification.
         */
        private fun canUseFullScreenIntent(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

        /** What the notification depends on; the call's other changes (the audio route, the emojis) leave it be. */
        private data class Shown(
            val userId: Long,
            val isOutgoing: Boolean,
            val phase: Any,
            val isOnHold: Boolean,
            val connectedAtMillis: Long?,
            val isSharingScreen: Boolean,
            val isVideo: Boolean,
        ) {
            /** The call it shows, as last seen: what [build] reads. */
            lateinit var call: ActiveCall

            val ended get() = phase == CallPhase.Ended::class

            companion object {
                operator fun invoke(call: ActiveCall) =
                    Shown(
                        call.userId,
                        call.isOutgoing,
                        // Ringing with whether it reached the device; other phases by kind (an end's reason aside).
                        if (call.phase is CallPhase.Ringing) call.phase else call.phase::class,
                        call.isOnHold,
                        call.connectedAtMillis,
                        call.video.isSharingScreen,
                        call.isVideoNotification,
                    ).also { it.call = call }
            }
        }

        /** What a voice chat's notification depends on: its phase by kind, its start and whether it streams. */
        private data class GroupShown(
            val chatId: Long,
            val phase: Any,
            val connectedAtMillis: Long?,
            val isStream: Boolean,
        ) {
            lateinit var call: ActiveGroupCall

            val ended get() = phase == GroupCallPhase.Ended::class

            companion object {
                operator fun invoke(call: ActiveGroupCall) =
                    GroupShown(call.chatId, call.phase::class, call.connectedAtMillis, call.isStream).also {
                        it.call = call
                    }
            }
        }

        internal companion object {
            /** The notification id of the call, the foreground service's too. */
            const val ID = 0x5ca11

            private const val TAG = "CallNotifications"
        }
    }

private val ActiveCall.isVideoNotification: Boolean
    get() = videoOffered || video.camera != null || video.remote != RemoteVideo.Off || video.isSharingScreen

/** The call's state in a few words, for the ongoing notification. */
internal fun ActiveCall.statusText(): Int =
    when (val phase = phase) {
        CallPhase.Requesting -> {
            R.string.call_status_requesting
        }

        is CallPhase.Ringing -> {
            if (isOutgoing &&
                phase.reachedDevice
            ) {
                R.string.call_status_ringing
            } else {
                R.string.call_status_calling
            }
        }

        CallPhase.Connecting -> {
            R.string.call_status_connecting
        }

        CallPhase.Connected -> {
            if (isOnHold) R.string.call_status_on_hold else R.string.call_status_connected
        }

        CallPhase.Reconnecting -> {
            R.string.call_status_reconnecting
        }

        is CallPhase.Ended -> {
            R.string.call_status_ended
        }
    }

/** A voice chat's state in a few words, for its notification. */
internal fun ActiveGroupCall.statusText(): Int =
    when (phase) {
        GroupCallPhase.Joining -> R.string.group_call_joining
        GroupCallPhase.Connected -> if (isStream) R.string.group_call_status_stream else R.string.voice_chat
        GroupCallPhase.Reconnecting -> R.string.call_status_reconnecting
        is GroupCallPhase.Ended -> R.string.call_status_ended
    }

/** Whether no call is under way: none, or one that ended. */
internal fun ActiveCall?.isOver(): Boolean = this == null || phase is CallPhase.Ended

/** Whether no voice chat is under way: none, or one that ended. */
internal fun ActiveGroupCall?.isOver(): Boolean = this == null || phase is GroupCallPhase.Ended

/** A time on the elapsed-realtime clock as the wall-clock time it was, for the notification's chronometer. */
private fun Long.toWallClock(): Long = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - this)
