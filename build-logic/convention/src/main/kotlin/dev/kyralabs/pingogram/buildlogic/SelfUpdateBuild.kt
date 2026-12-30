package dev.kyralabs.pingogram.buildlogic

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import com.android.build.api.variant.BuildConfigField
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/**
 * Fails when the merged manifest of a variant that is packaged as a bundle requests [SelfUpdate.PERMISSION], whatever
 * brought it in. Every bundle of `:app` runs it before it is packaged ([configureSelfUpdate]).
 */
@CacheableTask
abstract class BundleUpdaterCheckTask : DefaultTask() {
    @get:Input
    abstract val variantName: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    /** Says that the manifest was checked, so the task has an output to be up to date with. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val manifest = mergedManifest.get().asFile.readText()
        SelfUpdate.manifestRefusal(variantName.get(), manifest)?.let { throw GradleException(it) }
        report.get().asFile.writeText("${variantName.get()}: no ${SelfUpdate.PERMISSION}\n")
    }
}

/**
 * Gives every variant of `:app` its `BuildConfig.SELF_UPDATE`, `UPDATE_FEED` and `SUPPORT_URL` (empty wherever
 * `SELF_UPDATE` is false, [SelfUpdate.supportUrl]), adds the updater's manifest
 * (`src/selfUpdate`) only where [selfUpdate] turns it on, and fails before anything runs when a build asks for what
 * [selfUpdate] refuses.
 */
internal fun Project.configureSelfUpdate(selfUpdate: SelfUpdate) {
    val refusals = mutableMapOf<String, String>()
    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants { variant ->
            val name = variant.name.replaceFirstChar(Char::uppercaseChar)
            val enabled = selfUpdate.isEnabled(variant.buildType)
            val feed = selfUpdate.feed.takeIf { enabled }
            variant.buildConfigFields?.put("SELF_UPDATE", BuildConfigField("boolean", enabled, null))
            variant.buildConfigFields?.put("UPDATE_FEED", BuildConfigField("String", "\"${feed.orEmpty()}\"", null))
            val support = selfUpdate.supportUrl(variant.buildType).orEmpty()
            variant.buildConfigFields?.put("SUPPORT_URL", BuildConfigField("String", "\"$support\"", null))
            if (enabled) variant.sources.manifests.addStaticManifestFile("src/selfUpdate/AndroidManifest.xml")
            // Cleartext to localhost, where a computer serves the feed through `adb reverse`.
            if (feed != null) variant.sources.res?.addStaticSourceDirectory("src/updateFeed/res")
            registerBundleUpdaterCheck(variant)

            selfUpdate.refusal(variant.name, variant.buildType)?.let { refusals["$path:pre${name}Build"] = it }
            selfUpdate.bundleRefusal(variant.name, variant.buildType)?.let {
                refusals["$path:package${name}Bundle"] = it
            }
        }
    }
    gradle.taskGraph.whenReady {
        refusals
            .filterKeys { hasTask(it) }
            .values
            .firstOrNull()
            ?.let { throw GradleException(it) }
    }
}

/** `check<Variant>BundleHasNoUpdater` ([BundleUpdaterCheckTask]) before [variant]'s bundle is packaged. */
private fun Project.registerBundleUpdaterCheck(variant: ApplicationVariant) {
    val name = variant.name.replaceFirstChar(Char::uppercaseChar)
    val task =
        tasks.register<BundleUpdaterCheckTask>("check${name}BundleHasNoUpdater") {
            group = "verification"
            description = "Checks that the bundle of ${variant.name} cannot update itself (docs/PLAY_STORE.md)."
            variantName.set(variant.name)
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            report.set(layout.buildDirectory.file("reports/bundle-updater/${variant.name}.txt"))
        }
    tasks.matching { it.name == "package${name}Bundle" }.configureEach { dependsOn(task) }
}
