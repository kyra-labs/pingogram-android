package dev.kyralabs.pingogram.feature.calls.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.CallClock
import dev.kyralabs.pingogram.feature.calls.CallEndReason
import dev.kyralabs.pingogram.feature.calls.CallManager
import dev.kyralabs.pingogram.feature.calls.CallMoment
import dev.kyralabs.pingogram.feature.calls.CallPhase
import dev.kyralabs.pingogram.feature.calls.CallRatingRequest
import dev.kyralabs.pingogram.feature.calls.CallUsers
import dev.kyralabs.pingogram.feature.calls.GroupCallManager
import dev.kyralabs.pingogram.feature.calls.GroupCallPhase
import dev.kyralabs.pingogram.feature.calls.engine.VideoFrameSink
import dev.kyralabs.pingogram.feature.calls.moments
import dev.kyralabs.pingogram.feature.calls.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The call screen (`REQUIREMENTS.md` FR-V1): the user's call from [CallManager], the other person from
 * [UserRepository], and the call's timer. Opened to call someone ([CallActivity.ACTION_START] with a user), to answer
 * ([CallActivity.ACTION_ANSWER]) or to show the call ([CallActivity.ACTION_SHOW]); both of the first need the
 * microphone, which the screen asks for first when it is missing ([MicrophoneAccess]).
 *
 * Video (`docs/adr/0019-video-and-group-calls-scope.md`): the camera is asked for when the user turns it on
 * ([CameraAccess], [CallEffect]), and a video call is answered with the camera on where it is allowed already.
 *
 * The action is taken once per screen: [SavedStateHandle] remembers it was, so a rotation or a recreated process does
 * not call again.
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions") // The screen's events, its two permission steps and the video sinks.
class CallViewModel
    @Inject
    // Injected: the call, the conference call it may become, users, microphone, camera, clock.
    @Suppress("LongParameterList")
    internal constructor(
        private val savedStateHandle: SavedStateHandle,
        private val callManager: CallManager,
        // The conference call a call becomes (docs/adr/0025-conference-calls.md).
        private val groupCalls: GroupCallManager,
        // The call's account's users (`docs/adr/0031-multiple-accounts.md`).
        private val users: CallUsers,
        private val microphone: MicrophoneAccess,
        private val camera: CameraAccess,
        private val clock: CallClock,
    ) : ViewModel() {
        private val action: String = savedStateHandle[CallActivity.EXTRA_ACTION] ?: CallActivity.ACTION_SHOW
        private val startUserId: Long? = savedStateHandle.get<Long>(CallActivity.EXTRA_USER_ID)?.takeIf { it != 0L }
        private val startWithVideo: Boolean = savedStateHandle.get<Boolean>(CallActivity.EXTRA_VIDEO) == true

        /** The permission step: the user to call or answer, and whether Android would still ask. */
        private val permissionStep = MutableStateFlow<PermissionStep?>(null)

        /** True once a call was shown here: its end closes the screen, while before it "Loading" waits for it. */
        private var sawCall = false

        private val effectChannel = Channel<CallEffect>(Channel.BUFFERED)

        /** The camera's permission request and the app's settings, each once. */
        val effects: Flow<CallEffect> = effectChannel.receiveAsFlow()

        /** What the hand feels of the call as it goes on. */
        internal val moments: Flow<CallMoment> = callManager.call.moments()

        private val hasCamera = camera.hasCamera()

        /** The ended call as last shown with "Rate this call": it stays on screen while the question does. */
        private var ratedCall: CallUiState.InCall? = null

        val uiState: StateFlow<CallUiState> =
            combine(
                callManager.call,
                permissionStep,
                person(),
                duration(),
                combine(callManager.rating, savedStateHandle.getStateFlow(KEY_ADDING_PEOPLE, false), ::Pair),
            ) { call, step, person, duration, (rating, adding) ->
                // The ended call that asks for a rating, once the call manager let it go.
                val asking = ratedCall?.takeIf { rating != null && it.rating != null }
                when {
                    step != null -> {
                        CallUiState.NeedsMicrophone(
                            person ?: CallPerson(step.userId, "", null),
                            step.isAnswering,
                            step.canAsk,
                        )
                    }

                    call != null -> {
                        sawCall = true
                        call
                            .toUiState(person ?: CallPerson(call.userId, "", null), duration, hasCamera)
                            .withRating(rating, call.callId)
                            .let { it.copy(isAddingPeople = adding && it.canAddPeople) }
                    }

                    asking != null -> {
                        asking
                    }

                    sawCall || savedStateHandle.get<Boolean>(
                        KEY_DONE,
                    ) == true || action == CallActivity.ACTION_SHOW -> {
                        CallUiState.Closed
                    }

                    else -> {
                        CallUiState.Loading
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CallUiState.Loading)

        init {
            // After the first frame (docs/PERFORMANCE.md §4): calling loads the engine.
            viewModelScope.launch { takeAction() }
            viewModelScope.launch {
                // The call became a conference call: once the user is in it, its screen takes over.
                combine(callManager.call, groupCalls.call) { call, group ->
                    call?.phase == CallPhase.Ended(CallEndReason.UpgradedToGroupCall) &&
                        group?.isConference == true &&
                        group.phase !is GroupCallPhase.Ended
                }.first { it }
                effectChannel.send(CallEffect.OpenGroupCall)
            }
        }

        @Suppress("ReturnCount") // An event without a call or a permission step does nothing.
        fun onEvent(event: CallEvent) {
            when (event) {
                CallEvent.Answer -> {
                    if (microphone.isGranted()) {
                        viewModelScope.launch { answer() }
                    } else {
                        callManager.call.value?.let { askForMicrophone(it.userId, isAnswering = true) }
                    }
                }

                CallEvent.OpenAddPeople, CallEvent.CloseAddPeople, is CallEvent.AddPeople -> {
                    onAddPeople(event)
                }

                CallEvent.HangUp -> {
                    viewModelScope.launch { callManager.hangUp() }
                }

                CallEvent.ToggleMute -> {
                    val call = callManager.call.value ?: return
                    viewModelScope.launch { callManager.setMuted(!call.isMuted) }
                }

                CallEvent.ToggleHold -> {
                    val call = callManager.call.value ?: return
                    viewModelScope.launch { callManager.setOnHold(!call.isOnHold) }
                }

                is CallEvent.SelectRoute -> {
                    callManager.selectRoute(event.route)
                }

                is CallEvent.MicrophoneResult -> {
                    onMicrophoneResult(event)
                }

                CallEvent.ToggleCamera -> {
                    toggleCamera()
                }

                CallEvent.SwitchCamera -> {
                    viewModelScope.launch { callManager.switchCamera() }
                }

                CallEvent.ToggleScreenSharing, is CallEvent.ScreenSharingResult -> {
                    onScreenSharing(event)
                }

                is CallEvent.CameraResult -> {
                    if (event.granted) {
                        viewModelScope.launch { callManager.setCameraOn(true) }
                    } else if (!event.canAskAgain) {
                        savedStateHandle[KEY_CAMERA_REFUSED] = true
                    }
                }

                is CallEvent.Rate -> {
                    callManager.rate(event.stars, event.problems)
                }

                CallEvent.DismissRating -> {
                    callManager.dismissRating()
                }

                CallEvent.DismissMicrophone -> {
                    val step = permissionStep.value ?: return
                    permissionStep.value = null
                    savedStateHandle[KEY_DONE] = true
                    if (step.isAnswering) viewModelScope.launch { callManager.hangUp() }
                }
            }
        }

        /** An ended call that Telegram asks to have rated shows the question, and is kept to stay on screen. */
        private fun CallUiState.InCall.withRating(
            rating: CallRatingRequest?,
            callId: Int?,
        ): CallUiState.InCall {
            if (stage !is CallStage.Ended || rating == null || rating.callId != callId) return this
            return copy(rating = CallRatingPrompt(rating.isVideo)).also { ratedCall = it }
        }

        private var localSink: VideoFrameSink? = null
        private var remoteSink: VideoFrameSink? = null

        /**
         * Where [slot]'s frames go while the screen draws them ([CallManager.setVideoSinks]), or null once it no
         * longer does.
         */
        fun setVideoSink(
            slot: CallVideoSlot,
            sink: VideoFrameSink?,
        ) {
            if (slot == CallVideoSlot.Self) localSink = sink else remoteSink = sink
            callManager.setVideoSinks(localSink, remoteSink)
        }

        override fun onCleared() {
            callManager.setVideoSinks(null, null)
        }

        /** "Share screen" asks Android first; its answer starts sharing; while sharing, the button stops it. */
        private fun onScreenSharing(event: CallEvent) {
            val call = callManager.call.value ?: return
            when {
                event is CallEvent.ScreenSharingResult -> {
                    if (event.granted) viewModelScope.launch { callManager.startScreenSharing() }
                }

                call.video.isSharingScreen -> {
                    viewModelScope.launch { callManager.stopScreenSharing() }
                }

                else -> {
                    effectChannel.trySend(CallEffect.RequestScreenCapture)
                }
            }
        }

        private fun toggleCamera() {
            val call = callManager.call.value ?: return
            when {
                call.video.camera != null -> viewModelScope.launch { callManager.setCameraOn(false) }

                camera.isGranted() -> viewModelScope.launch { callManager.setCameraOn(true) }

                savedStateHandle.get<Boolean>(
                    KEY_CAMERA_REFUSED,
                ) == true -> effectChannel.trySend(CallEffect.OpenSettings)

                else -> effectChannel.trySend(CallEffect.RequestCamera)
            }
        }

        @Suppress("ReturnCount") // Taken already, or nothing to call or answer.
        private suspend fun takeAction() {
            if (savedStateHandle.get<Boolean>(KEY_DONE) == true) return
            when (action) {
                CallActivity.ACTION_START -> {
                    val userId = startUserId ?: return
                    if (microphone.isGranted()) call(userId) else askForMicrophone(userId, isAnswering = false)
                }

                CallActivity.ACTION_ANSWER -> {
                    val call = callManager.call.value ?: return
                    if (microphone.isGranted()) answer() else askForMicrophone(call.userId, isAnswering = true)
                }
            }
        }

        private fun askForMicrophone(
            userId: Long,
            isAnswering: Boolean,
        ) {
            permissionStep.value =
                PermissionStep(userId, isAnswering, canAsk = savedStateHandle.get<Boolean>(KEY_REFUSED) != true)
        }

        private fun onMicrophoneResult(result: CallEvent.MicrophoneResult) {
            val step = permissionStep.value ?: return
            if (result.granted) {
                permissionStep.value = null
                viewModelScope.launch { if (step.isAnswering) answer() else call(step.userId) }
            } else if (!result.canAskAgain) {
                savedStateHandle[KEY_REFUSED] = true
                permissionStep.value = step.copy(canAsk = false)
            }
        }

        /**
         * Calls [userId]; a video call with the camera on where it is allowed, otherwise calling first and asking for
         * the camera, which [CallEvent.CameraResult] then turns on.
         */
        private suspend fun call(userId: Long) {
            savedStateHandle[KEY_DONE] = true
            val video = startWithVideo && hasCamera
            val cameraAllowed = camera.isGranted()
            if (video && !cameraAllowed && savedStateHandle.get<Boolean>(KEY_CAMERA_REFUSED) != true) {
                effectChannel.trySend(CallEffect.RequestCamera)
            }
            callManager.startCall(userId, withVideo = video && cameraAllowed)
        }

        /** The slot of the account the call came to or goes out from; the first account's before Telegram made it. */
        val callSlot: Int get() = callManager.call.value?.slot ?: 0

        /** "Add people": its picker opens and closes; "Add" turns the call into a conference call. */
        private fun onAddPeople(event: CallEvent) {
            savedStateHandle[KEY_ADDING_PEOPLE] = event == CallEvent.OpenAddPeople
            if (event is CallEvent.AddPeople) viewModelScope.launch { callManager.upgradeToConference(event.userIds) }
        }

        /** Answers, a video call with the camera on where it is allowed already (otherwise the user turns it on). */
        private suspend fun answer() {
            savedStateHandle[KEY_DONE] = true
            val video = callManager.call.value?.videoOffered == true && hasCamera && camera.isGranted()
            callManager.answer(withVideo = video)
        }

        /** The other person of the call (or of the permission step), as their account's TDLib knows them. */
        private fun person(): Flow<CallPerson?> =
            combine(callManager.call, permissionStep) { call, step ->
                call?.slot to (call?.userId ?: step?.userId ?: startUserId)
            }.distinctUntilChanged()
                .flatMapLatest { (slot, userId) ->
                    if (userId == null) {
                        flowOf(null)
                    } else {
                        users.of(slot).user(userId).map { it.toPerson(userId) }
                    }
                }

        /** The call's length, once a second while connected. */
        private fun duration(): Flow<String?> =
            callManager.call
                .map { call -> call?.connectedAtMillis?.takeIf { call.phase !is CallPhase.Ended } }
                .distinctUntilChanged()
                .flatMapLatest { connectedAt ->
                    if (connectedAt == null) {
                        flowOf<String?>(null)
                    } else {
                        flow {
                            while (true) {
                                val elapsed = clock.elapsedRealtimeMillis() - connectedAt
                                emit(formatDuration(elapsed / MILLIS_PER_SECOND))
                                delay(MILLIS_PER_SECOND - elapsed % MILLIS_PER_SECOND)
                            }
                        }
                    }
                }.distinctUntilChanged()

        private data class PermissionStep(
            val userId: Long,
            val isAnswering: Boolean,
            val canAsk: Boolean,
        )

        private companion object {
            const val KEY_DONE = "call_action_done"
            const val KEY_ADDING_PEOPLE = "adding_people"
            const val KEY_REFUSED = "microphone_refused"
            const val KEY_CAMERA_REFUSED = "camera_refused"
            const val STOP_TIMEOUT_MS = 5_000L
            const val MILLIS_PER_SECOND = 1_000L
        }
    }

private fun User?.toPerson(userId: Long): CallPerson =
    CallPerson(userId, this?.let(::displayName).orEmpty(), this?.profilePhoto)

/** First and last name, as TDLib has them; the screen resolves an empty one to "Someone". */
private fun displayName(user: User): String =
    listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" ")

private fun ActiveCall.toUiState(
    person: CallPerson,
    duration: String?,
    hasCamera: Boolean,
): CallUiState.InCall =
    CallUiState.InCall(
        person = person,
        isOutgoing = isOutgoing,
        stage =
            when (val phase = phase) {
                CallPhase.Requesting -> {
                    CallStage.Requesting
                }

                is CallPhase.Ringing -> {
                    if (isOutgoing &&
                        phase.reachedDevice
                    ) {
                        CallStage.RingingThere
                    } else {
                        CallStage.Ringing
                    }
                }

                CallPhase.Connecting -> {
                    CallStage.Connecting
                }

                CallPhase.Connected -> {
                    CallStage.Connected
                }

                CallPhase.Reconnecting -> {
                    CallStage.Reconnecting
                }

                is CallPhase.Ended -> {
                    CallStage.Ended(phase.reason)
                }
            },
        duration = duration,
        emojis = emojis,
        isMuted = isMuted,
        isOnHold = isOnHold,
        route = audio.route,
        routes = audio.available,
        isVideoCall = videoOffered,
        video =
            CallVideoUi(
                camera = video.camera,
                canSwitchCamera = video.canSwitchCamera,
                remote = video.remote,
                hasCamera = hasCamera,
                canShareScreen = true,
                isSharingScreen = video.isSharingScreen,
                remoteIsScreen = video.remoteIsScreen,
            ),
        canAddPeople = canUpgrade && !isOnHold,
    )

/** "0:07", "12:34", "1:02:03". */
internal fun formatDuration(seconds: Long): String {
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%d:%02d".format(minutes, rest)
}

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3_600
