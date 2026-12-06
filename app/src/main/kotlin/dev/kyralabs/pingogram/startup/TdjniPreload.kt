package dev.kyralabs.pingogram.startup

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loads TDLib's native library on a thread of its own as the process starts (`PingogramApplication.attachBaseContext`),
 * so the load overlaps the content providers and Hilt's injection instead of TDLib's start (`docs/PERFORMANCE.md` §2).
 * `org.drinkless.tdlib.Client` loads the same library in its static initializer: that load does nothing once this one
 * is done, and waits for it while it runs, as the runtime loads a library once. A library that fails to load is left to
 * `Client`, which then fails as it does without this. A plain [Thread]: that early there is no Hilt component, and so
 * no application scope or injected dispatcher.
 */
internal class TdjniPreload(
    private val loadLibrary: (String) -> Unit = System::loadLibrary,
    private val newThread: (Runnable) -> Thread = { Thread(it, THREAD_NAME) },
    private val traced: (String, () -> Unit) -> Unit = { name, block -> StartupTrace.section(name, block) },
) {
    private val started = AtomicBoolean(false)

    /** Starts the load, once per process: a later call does nothing. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        newThread(::load).start()
    }

    private fun load() {
        traced(StartupTrace.LOAD_TDJNI) {
            try {
                loadLibrary(LIBRARY)
            } catch (ignored: UnsatisfiedLinkError) {
                // Client's own load fails the same way, and TDLib's start reports it as before.
            } catch (ignored: SecurityException) {
                // As above.
            }
        }
    }

    internal companion object {
        /** The library `Client` loads (`System.loadLibrary("tdjni")` in its static initializer). */
        const val LIBRARY = "tdjni"
        const val THREAD_NAME = "tdjni-load"
    }
}
