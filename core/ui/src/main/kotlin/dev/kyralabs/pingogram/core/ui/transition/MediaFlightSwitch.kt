package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.staticCompositionLocalOf
import dev.kyralabs.pingogram.core.ui.BuildConfig

/**
 * Whether this build opens and closes the media viewer as a flight, the default, or as 2.8 does
 * (`-Ppingogram.mediaFlight=old`; `docs/adr/0053-media-viewer-flight.md`, "Rollout"). Temporary: it goes with the
 * old path.
 */
const val MEDIA_FLIGHT_ENABLED: Boolean = BuildConfig.MEDIA_FLIGHT

/** The app's one [MediaFlight], which the overlay host owns; null in a build without it. */
val LocalMediaFlight = staticCompositionLocalOf<MediaFlight?> { null }
