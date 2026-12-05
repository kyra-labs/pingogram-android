package dev.kyralabs.pingogram.buildlogic

import org.gradle.api.Action
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import java.io.File

/**
 * Keeps Roborazzi's copy of the goldens in `build/` from holding a golden that `src/test/snapshots` no longer has.
 *
 * Roborazzi copies the goldens into its intermediates directory after each test run, never deleting from it, and copies
 * them back into `src/test/snapshots` when the test task comes from the build cache or is up to date. So a deleted
 * screenshot test's goldens stay in that copy, reach the build cache with it, and are written back into a clean clone.
 * Run before the test task and Roborazzi's restore task, this deletes them from the copy first.
 */
class PruneStaleGoldens(
    private val intermediates: Provider<Directory>,
    private val goldens: Provider<Directory>,
) : Action<Task> {
    override fun execute(task: Task) {
        val copy = intermediates.orNull?.asFile ?: return
        val removed = StaleGoldens.prune(copy, goldens.get().asFile)
        if (removed.isNotEmpty()) {
            task.logger.lifecycle(
                "Removed ${removed.size} goldens no longer in source from $copy",
            )
        }
    }
}

object StaleGoldens {
    /** Deletes each file under [copy] with no file at the same relative path under [goldens]; returns those deleted. */
    fun prune(
        copy: File,
        goldens: File,
    ): List<File> {
        val stale =
            copy
                .walkTopDown()
                .filter { it.isFile && !goldens.resolve(it.relativeTo(copy)).isFile }
                .toList()
        stale.forEach(File::delete)
        return stale
    }
}
