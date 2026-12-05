import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasHostTests
import com.android.build.api.variant.HostTestBuilder
import dev.kyralabs.pingogram.buildlogic.PingogramAndroid
import dev.kyralabs.pingogram.buildlogic.PruneStaleGoldens
import dev.kyralabs.pingogram.buildlogic.RobolectricConfigTask
import dev.kyralabs.pingogram.buildlogic.libs
import io.github.takahirom.roborazzi.RoborazziExtension
import io.github.takahirom.roborazzi.RoborazziPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Roborazzi screenshot tests of Compose UI on Robolectric (`docs/TESTING.md`). Apply after
 * `pingogram.android.compose`.
 *
 * Goldens live in `src/test/snapshots`. `check` compares against them through `verifyRoborazziDebug`
 * (`verifyRoborazzi<Flavor>Debug` for each flavor of `:app`); `recordRoborazziDebug` (`:app:recordRoborazziFossDebug`)
 * re-records them. Plain unit test runs skip the captures.
 */
class AndroidRoborazziConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            // A module without unit test sources is left alone until it gets some: Gradle fails a test
            // task whose only inputs are generated resources, and Roborazzi creates src/test/snapshots.
            if (listOf("src/test/kotlin", "src/test/java").none { file(it).exists() }) return

            apply(plugin = "io.github.takahirom.roborazzi")

            val goldens = extensions.getByType<RoborazziExtension>().outputDir
            goldens.set(layout.projectDirectory.dir("src/test/snapshots"))
            // Roborazzi's copy of the goldens (`build/intermediates/roborazzi`, one for all variants) may only hold
            // goldens that src/test/snapshots has, or it writes a deleted test's goldens back (see PruneStaleGoldens).
            val intermediates = layout.buildDirectory.dir("intermediates/roborazzi")
            tasks.withType<Test>().configureEach { doFirst(PruneStaleGoldens(intermediates, goldens)) }
            tasks.withType<RoborazziPlugin.RestoreOutputDirRoborazziTask>().configureEach {
                doFirst(PruneStaleGoldens(inputDir, outputDir))
            }

            // `-Ppingogram.jfr=<directory>` records every test JVM with Java Flight Recorder, sampling every
            // millisecond with deep stacks (`docs/PERFORMANCE.md` §9), for profiling frames on the JVM.
            val flightRecordings = providers.gradleProperty("pingogram.jfr").orNull
            // `-Ppingogram.scrollCost` runs the scroll cost measurements (`*ScrollCostTest`), which skip otherwise.
            val scrollCost = providers.gradleProperty("pingogram.scrollCost").isPresent
            extensions.getByType<CommonExtension>().testOptions.unitTests.apply {
                isIncludeAndroidResources = true
                all {
                    if (scrollCost) it.systemProperty("pingogram.scrollCost", "true")
                    if (flightRecordings != null) {
                        it.jvmArgs(
                            "-XX:FlightRecorderOptions:stackdepth=2048",
                            "-XX:StartFlightRecording:filename=$flightRecordings,settings=profile," +
                                "jdk.ExecutionSample#period=1ms",
                        )
                        it.outputs.upToDateWhen { false }
                    }
                    // Gradle gives test JVMs 512 MB. A tall golden (3200 dp at xxhdpi, about 47 MB a bitmap) is held
                    // several times over while Roborazzi compares it, which ran feature:profile out of memory on CI.
                    it.maxHeapSize = TEST_HEAP
                    // Roborazzi renders with Robolectric's native graphics (real Skia, fonts and shapes).
                    it.systemProperty("robolectric.graphicsMode", "NATIVE")
                    // Robolectric's Android 16 runtime sets FileDescriptor internals through jdk.internal.access.
                    it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
                }
            }

            // Default Robolectric SDK for every unit test of the variant (see PingogramAndroid.ROBOLECTRIC_SDK).
            extensions.getByType(AndroidComponentsExtension::class.java).onVariants { variant ->
                val unitTest =
                    (variant as? HasHostTests)?.hostTests?.get(HostTestBuilder.UNIT_TEST_TYPE) ?: return@onVariants
                val variantName = variant.name.replaceFirstChar(Char::uppercaseChar)
                // Every debug variant, i.e. both flavors of :app. `check` runs their unit tests anyway; verifying
                // only switches those runs to compare mode, it adds none.
                if (variant.buildType == "debug") {
                    tasks.named("check") { dependsOn("verifyRoborazzi$variantName") }
                }
                val robolectricConfig =
                    tasks.register<RobolectricConfigTask>("generate${variantName}RobolectricConfig") {
                        sdk.set(PingogramAndroid.ROBOLECTRIC_SDK)
                    }
                unitTest.sources.resources?.addGeneratedSourceDirectory(
                    robolectricConfig,
                    RobolectricConfigTask::outputDirectory,
                )
            }

            dependencies {
                "testImplementation"(libs.findLibrary("robolectric").get())
                "testImplementation"(libs.findLibrary("roborazzi").get())
                "testImplementation"(libs.findLibrary("roborazzi-compose").get())
                "testImplementation"(libs.findLibrary("androidx-compose-ui-test-junit4").get())
                "testImplementation"(libs.findLibrary("junit4").get())
                "testRuntimeOnly"(libs.findLibrary("junit-vintage-engine").get())
            }
        }
    }
}

/**
 * The heap of each test JVM: twice Gradle's default, room for the tallest goldens. Four such JVMs and the 4 GB Gradle
 * daemon still leave CI's 16 GB runners room; with 1.5 GB each, the build ran past its time limit.
 */
private const val TEST_HEAP = "1g"
