package dev.kyralabs.pingogram.feature.calls

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** What the user is to feel of a call that goes on without a touch of theirs. */
internal enum class CallMoment {
    /** The call, or the voice chat, connected for the first time. */
    Connected,

    /** It ended, and not by the user: the other person hung up, declined or is busy, or the connection was lost. */
    Ended,
}

/**
 * The moments of the user's calls from now on. An incoming call that nobody answered here ends without one, as does a
 * call that goes on as a conference call.
 */
@JvmName("callMoments")
internal fun Flow<ActiveCall?>.moments(): Flow<CallMoment> =
    map { call ->
        call?.let {
            val reason = (it.phase as? CallPhase.Ended)?.reason
            CallStand(
                isTaken = it.isOutgoing || it.phase !is CallPhase.Ringing,
                isConnected = it.connectedAtMillis != null,
                isEnded = reason != null,
                isNews = !it.isHungUpHere && reason != CallEndReason.UpgradedToGroupCall,
            )
        }
    }.moments()

/** The moments of the user's voice chats and conference calls from now on; a live story is watched, not a call. */
@JvmName("groupCallMoments")
internal fun Flow<ActiveGroupCall?>.moments(): Flow<CallMoment> =
    map { call ->
        call?.takeUnless { it.isLiveStory }?.let {
            CallStand(
                isTaken = true,
                isConnected = it.connectedAtMillis != null,
                isEnded = it.phase is GroupCallPhase.Ended,
                isNews = !it.isLeftHere,
            )
        }
    }.moments()

/** Where a call is, as far as its [CallMoment]s go. */
private data class CallStand(
    /** The user made the call, or answered it. */
    val isTaken: Boolean,
    val isConnected: Boolean,
    val isEnded: Boolean,
    /** The user has not ended it themselves. */
    val isNews: Boolean,
)

@JvmName("standMoments")
private fun Flow<CallStand?>.moments(): Flow<CallMoment> =
    flow {
        var last: CallStand? = null
        collect { now ->
            val before = last
            last = now
            if (before == null || now == null || before.isEnded) return@collect
            if (now.isEnded) {
                if (before.isTaken && now.isNews) emit(CallMoment.Ended)
            } else if (now.isConnected && !before.isConnected) {
                emit(CallMoment.Connected)
            }
        }
    }
