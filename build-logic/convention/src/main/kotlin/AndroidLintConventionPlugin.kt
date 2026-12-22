import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.Lint
import dev.kyralabs.pingogram.buildlogic.registerPluralNumbersCheck
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure

/**
 * Android Lint for app, library and plain JVM modules: fatal rules from `REQUIREMENTS.md` §7 (`MissingTranslation`
 * and `UnusedTranslation` informational since translations ship at 80%, `docs/adr/0020-translations-on-weblate.md`),
 * and every other warning fails the build too (CLAUDE.md: no new lint warnings). No baseline.
 *
 * Android modules also get `checkPluralNumbers`: every form of an English plural has its number, which Lint asks of the
 * translations only (`docs/TRANSLATING.md`).
 */
class AndroidLintConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            when {
                pluginManager.hasPlugin("com.android.application") -> {
                    extensions.configure<ApplicationExtension> {
                        lint {
                            configure()
                            // Also analyze the library modules the app depends on, as one project.
                            checkDependencies = true
                        }
                    }
                    registerPluralNumbersCheck()
                }

                pluginManager.hasPlugin("com.android.library") -> {
                    extensions.configure<LibraryExtension> { lint(Lint::configure) }
                    registerPluralNumbersCheck()
                }

                else -> {
                    apply(plugin = "com.android.lint")
                    extensions.configure<Lint>(Lint::configure)
                }
            }
        }
    }
}

private fun Lint.configure() {
    abortOnError = true
    warningsAsErrors = true
    fatal += listOf("NewApi", "UnusedResources", "ExtraTranslation")
    // A language ships at 80% translated (docs/TRANSLATING.md): the strings it lacks show in English, so a missing
    // translation is reported, not fatal. Below 80% a language is not packaged and left out of the generated
    // locales_config on purpose, which is all UnusedTranslation can find, since that file comes from the same strings.
    informational += listOf("MissingTranslation", "UnusedTranslation")
    disable +=
        listOf(
            // Dependency and AGP updates go through Dependabot and `./gradlew dependencyUpdates`, so a new
            // release must not break the build.
            "AndroidGradlePluginVersion",
            "GradleDependency",
            "NewerVersionAvailable",
            // AGP 9.5's lint cannot load the lint checks some AndroidX libraries bundle, built against an older
            // lint API: androidx.lifecycle:lifecycle-runtime 2.11.0's LifecycleRuntimeIssueRegistry ("Library lint
            // checks reference invalid APIs; these checks will be skipped!"). It reports that as a warning about
            // the library, which nothing in Pingogram can fix, and skips those checks either way; 2.11.0 is
            // Lifecycle's newest stable release (2026-11-16). Remove once a stable Lifecycle ships checks AGP's lint
            // loads.
            "ObsoleteLintCustomCheck",
        )
}
