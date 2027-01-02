package dev.kyralabs.pingogram.feature.calls

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.UserProfileRepository
import dev.kyralabs.pingogram.core.ui.component.CallStarter
import dev.kyralabs.pingogram.core.ui.component.VoiceChatSummary
import dev.kyralabs.pingogram.core.ui.component.VoiceChats
import dev.kyralabs.pingogram.feature.calls.service.CallNotifications
import dev.kyralabs.pingogram.feature.calls.service.isOver
import dev.kyralabs.pingogram.feature.calls.ui.CallActivity
import dev.kyralabs.pingogram.feature.calls.ui.CameraAccess
import dev.kyralabs.pingogram.feature.calls.ui.GroupCallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * What the rest of the app knows of calls (`docs/ARCHITECTURE.md`, Calls): `PingogramApplication` [start]s them with
 * the app, before TDLib, so incoming calls ring whenever TDLib announces one; the call buttons [call] someone, or
 * [videoCall] them where [canVideoCall] says so. It is the [CallStarter] `:app` hands to the features, and their
 * [VoiceChats]: a chat's voice chat, joined or started on the voice chat's screen
 * (`docs/adr/0023-group-voice-chats-and-live-streams.md`).
 */
@Singleton
class Calls
    @Inject
    // Injected: both managers, the notifications, profiles, the camera, group calls, the demo and its scope.
    @Suppress("LongParameterList")
    internal constructor(
        @param:ApplicationContext private val context: Context,
        private val manager: CallManager,
        private val notifications: CallNotifications,
        // The shown graph's, asked at each use: it changes with a switch of accounts and with the demo.
        private val profiles: Provider<UserProfileRepository>,
        private val camera: CameraAccess,
        groupCallAccounts: GroupCallAccounts,
        groupCallManager: GroupCallManager,
        private val demo: DemoRepository,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) : CallStarter,
        VoiceChats by GroupCallScreens(context, groupCallAccounts, groupCallManager) {
        fun start() {
            manager.start()
            notifications.start()
        }

        /** Opens the call screen, which asks for the microphone if needed, then calls user [userId]. */
        override fun call(userId: Long) = CallActivity.startCall(context, userId)

        /**
         * Opens the call screen and calls user [userId] with the camera on: a video call
         * (`docs/adr/0019-video-and-group-calls-scope.md`). Without the camera's permission yet, it calls and asks for
         * the camera, which turns on once allowed.
         */
        override fun videoCall(userId: Long) = CallActivity.startCall(context, userId, video = true)

        override fun canVideoCall(userId: Long): Flow<Boolean> = videoCallable(userId, profiles.get(), camera)

        /** Whether the user is in a call or a voice chat here, or one rings: what the updater must not end. */
        val isInCall: Flow<Boolean> = inCall(manager.call, groupCallManager.call)

        override val canReceiveDemoCall: Boolean get() = demo.isDemo.value

        /** In the demo, user [userId] calls a moment later (`docs/adr/0034-demo-mode-for-store-review.md`). */
        override fun receiveDemoCall(userId: Long) {
            scope.launch { demo.receiveCall(userId) }
        }
    }

/**
 * [voiceChatSummary] in the account the screens show as the chat's screen asks, not the one shown at the app's start;
 * none when that account just left the device.
 */
internal fun shownVoiceChat(
    chatId: Long,
    accounts: GroupCallAccounts,
    current: Flow<ActiveGroupCall?>,
): Flow<VoiceChatSummary?> = accounts.of(null)?.let { voiceChatSummary(chatId, it, current) } ?: flowOf(null)

/**
 * Chat [chatId]'s voice chat as the chat's screens show it (`Calls.voiceChat`), in [account], the one they show: its
 * group call's count and kind, and whether the user is in it here, from this account. Another account's TDLib
 * counts its group calls on its own, so its call with the same id is not this one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun voiceChatSummary(
    chatId: Long,
    account: GroupCallAccount,
    current: Flow<ActiveGroupCall?>,
): Flow<VoiceChatSummary?> {
    val groupCalls = account.groupCalls
    return groupCalls
        .videoChat(chatId)
        .map { it?.groupCallId }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(null)
            } else {
                combine(groupCalls.groupCall(id), current) { call, active ->
                    VoiceChatSummary(
                        participantCount = call?.participantCount,
                        isLiveStream = call?.isRtmpStream == true,
                        isJoined = active?.groupCallId == id && active.slot == account.slot && !active.isOver(),
                    )
                }
            }
        }.distinctUntilChanged()
}

/** Whether a [call] or a [groupCall] is under way, from its first ring or its joining to its end (`Calls.isInCall`). */
internal fun inCall(
    call: Flow<ActiveCall?>,
    groupCall: Flow<ActiveGroupCall?>,
): Flow<Boolean> =
    combine(call, groupCall) { active, activeGroup -> !active.isOver() || !activeGroup.isOver() }.distinctUntilChanged()

/**
 * Whether user [userId] can get a video call (`Calls.canVideoCall`): the device has a camera, and the user's full
 * info says they can be called and take video calls. A device without a camera asks TDLib nothing.
 */
internal fun videoCallable(
    userId: Long,
    profiles: UserProfileRepository,
    camera: CameraAccess,
): Flow<Boolean> =
    if (!camera.hasCamera()) {
        flowOf(false)
    } else {
        profiles
            .fullInfo(userId)
            .map { info -> info is Outcome.Success && info.value.canBeCalled && info.value.supportsVideoCalls }
            .distinctUntilChanged()
    }
