package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.domain.model.ConferenceTarget
import dev.kyralabs.pingogram.core.domain.model.GroupCall
import dev.kyralabs.pingogram.core.domain.model.GroupCallParticipant
import dev.kyralabs.pingogram.core.domain.model.GroupCallParticipantVideo
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.NetworkStatus
import dev.kyralabs.pingogram.core.domain.repository.ConferenceCallRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupCallRepository
import dev.kyralabs.pingogram.feature.calls.engine.CallCamera
import dev.kyralabs.pingogram.feature.calls.engine.GroupCallSession
import dev.kyralabs.pingogram.feature.calls.engine.IncomingVideo
import dev.kyralabs.pingogram.feature.calls.engine.VideoFrameSink
import dev.kyralabs.pingogram.feature.calls.engine.VideoQuality
import dev.kyralabs.pingogram.feature.calls.system.SystemCall
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull

/** The voice chat the user is in, as the manager keeps it. */
internal class LiveGroupCall(
    /** The account it was joined from, which it asks until it ends: [tdlib], [conferences]. */
    val account: GroupCallAccount,
    /** The voice chat's chat; 0 for a conference call, which has none. */
    val chatId: Long,
    /** TDLib's id of the call; a conference call's once its join answered, 0 before. */
    var groupCallId: Int,
    /** Whom the user joins as: the chat's default (TDLib's choice for null). */
    val joinAs: MessageSender?,
    /** Everything of this voice chat runs in it; cancelled when it ends. */
    val scope: CoroutineScope,
    /** How a conference call is reached; null for a chat's voice chat and a call [startsConference]. */
    val conference: ConferenceTarget? = null,
    /** A new conference call, which the user starts (`createGroupCall`) as a one-to-one call becomes it. */
    val startsConference: Boolean = false,
    /** A chat's live story (board 12), joined with `joinLiveStory` to watch it. */
    val isLiveStory: Boolean = false,
) {
    val tdlib: GroupCallRepository get() = account.groupCalls
    val conferences: ConferenceCallRepository get() = account.conferences

    /** A conference call: end-to-end encrypted, outside any chat. */
    val isConference: Boolean get() = conference != null || startsConference

    /** A conference call's encryption, which needs the call's id once it is known. */
    var encryption: TdlibConferenceEncryption? = null

    var phase: GroupCallPhase = GroupCallPhase.Joining
    var leftHere = false
    var muted = true
    var microphoneStarted = false
    var audio = CallAudio()
    var connectedAt: Long? = null
    var streamed = false
    var info: GroupCall? = null
    var self: GroupCallParticipant? = null
    var system: SystemCall? = null
    var session: GroupCallSession? = null
    val sink = MutableStateFlow(SinkHolder(null))
    val selfSink = MutableStateFlow(SinkHolder(null))
    var onHold = false

    /** The user wants the camera on (it sends once the engine connects, and not while held). */
    var wantsCamera = false
    var facingFront = true
    var cameras: List<CallCamera> = emptyList()
    var camerasLoaded = false
    var network: NetworkStatus? = null
    var followsNetwork = false
    var reconnected = false
    val camera = MutableStateFlow<CameraSource?>(null)

    /** The user's screen goes out as the presentation. */
    var sharingScreen = false

    /** Everyone TDLib announced, in its order. */
    var participants: List<GroupCallParticipant> = emptyList()

    /** The participant the user pinned on this device. */
    var pinned: MessageSender? = null

    /** The others' videos received, in the order they show. */
    var shownVideos: List<ShownVideo> = emptyList()
    val incoming = MutableStateFlow<List<IncomingVideo>>(emptyList())
    val videoSinks = MutableStateFlow<Map<String, VideoFrameSink>>(emptyMap())

    val isStream: Boolean get() = streamed || info?.isRtmpStream == true

    fun canSendVideo(): Boolean = !isStream && info?.canEnableVideo == true

    fun videoQuality(): VideoQuality = VideoQuality.forNetwork(network, reconnected)

    fun sendingCamera(): CallCamera? =
        if (!wantsCamera || onHold) {
            null
        } else {
            cameras.firstOrNull { it.isFront == facingFront } ?: cameras.firstOrNull()
        }

    /** A conference call that is joined and not over: people can be invited into it. */
    fun canInvite(): Boolean = isConference && groupCallId != 0 && phase !is GroupCallPhase.Ended

    /** Not muted by an administrator, or allowed to unmute: a stream has nothing to unmute. */
    fun canUnmute(): Boolean {
        val self = self
        return when {
            isStream -> false
            self == null -> info?.muteNewParticipants != true
            else -> !self.isMutedForAllUsers || self.canUnmuteSelf
        }
    }

    fun toActiveGroupCall() =
        ActiveGroupCall(
            slot = account.slot,
            chatId = chatId,
            groupCallId = groupCallId,
            isConference = isConference,
            isLiveStory = isLiveStory,
            phase = phase,
            isStream = isStream,
            isMuted = muted,
            canUnmute = canUnmute(),
            isHandRaised = self?.isHandRaised == true,
            canEnd = info?.canBeManaged == true,
            canInvite = canInvite() && phase == GroupCallPhase.Connected,
            isLeftHere = leftHere,
            audio = audio,
            connectedAtMillis = connectedAt,
            video =
                GroupCallVideo(
                    canSend = canSendVideo(),
                    camera =
                        sendingCamera()?.let { if (it.isFront) CameraFacing.Front else CameraFacing.Back }
                            ?: if (wantsCamera && !camerasLoaded) CameraFacing.Front else null,
                    canSwitchCamera = cameras.any { it.isFront } && cameras.any { !it.isFront },
                    remote =
                        shownVideos
                            .map { (participant, video, isScreen) ->
                                RemoteParticipantVideo(
                                    participant.participant,
                                    video.endpointId,
                                    video.isPaused,
                                    isScreen,
                                )
                            }.toImmutableList(),
                    pinned = pinned,
                    canShareScreen = phase == GroupCallPhase.Connected && !isStream,
                    isSharingScreen = sharingScreen,
                ),
        )
}

/** A sink, or none: a state flow that may hold null and still tell each change apart. */
internal class SinkHolder(
    val sink: VideoFrameSink?,
)

/** A video a voice chat receives: [participant]'s camera or shared screen ([isScreen]). */
internal data class ShownVideo(
    val participant: GroupCallParticipant,
    val video: GroupCallParticipantVideo,
    val isScreen: Boolean,
)
