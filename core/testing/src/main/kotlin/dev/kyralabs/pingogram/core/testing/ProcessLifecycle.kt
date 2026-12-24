package dev.kyralabs.pingogram.core.testing

import android.app.Application
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * A process lifecycle of the test's own: a new `ProcessLifecycleOwner`, which follows [application]'s activities from
 * now on. The app's is set up once per JVM, for the application of the first Robolectric test that runs there, so in
 * any later test no activity reports to it, and what waits for the app to come or go passes or hangs by the order the
 * tests run in. The module under test brings `lifecycle-process`.
 */
fun processLifecycleOf(application: Application): Lifecycle {
    val type = Class.forName("androidx.lifecycle.ProcessLifecycleOwner")
    val owner = type.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
    type.getMethod("attach\$lifecycle_process", Context::class.java).invoke(owner, application)
    return (owner as LifecycleOwner).lifecycle
}
