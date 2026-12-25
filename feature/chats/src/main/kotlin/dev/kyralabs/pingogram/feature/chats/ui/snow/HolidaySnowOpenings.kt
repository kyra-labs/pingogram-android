package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.annotation.MainThread
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The openings of the app, in each of which the holidays' snow falls once (`REQUIREMENTS.md` FR-X31): the app comes to
 * the foreground, started or back after it was out of sight ([app]'s lifecycle, the process's). A rotation, a change
 * of theme and the app's own second activity are none.
 *
 * In memory only, and one for the process: it goes on counting while the app is away, when nobody collects the
 * snow's rules, and is the same for each view model. It counts from the first time it is asked, so the app's start
 * and the rest of the year do nothing for it. For the main thread, as the lifecycle is.
 */
@Singleton
class HolidaySnowOpenings(
    private val app: Lifecycle,
) {
    @Inject
    constructor() : this(ProcessLifecycleOwner.get().lifecycle)

    private val current = MutableStateFlow(0)

    /** The last opening that had its snow. */
    private val spent = MutableStateFlow<Int?>(null)
    private var isCounting = false

    /** Whether this opening had its snow ([spend]): the next falls in the next one. */
    val isSpent: Flow<Boolean> =
        flow {
            count()
            emitAll(combine(current, spent) { opening, last -> opening == last }.distinctUntilChanged())
        }

    /** This opening has had its snow, whether it falls to its end or not. */
    @MainThread
    fun spend() {
        count()
        spent.value = current.value
    }

    private fun count() {
        if (isCounting) return
        isCounting = true
        // Told of the opening it is in at once, unless the app is out of sight.
        app.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) current.value++ })
    }
}
