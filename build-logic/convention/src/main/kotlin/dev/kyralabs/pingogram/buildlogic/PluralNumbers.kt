package dev.kyralabs.pingogram.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.w3c.dom.Element
import java.io.File

/**
 * Every form of an English plural has a placeholder for its number (`docs/TRANSLATING.md`). A translation follows the
 * English forms, and other languages use "one" for more than 1 (0 in Portuguese, 21 and 31 in Russian), where a form
 * without the number is wrong and Android Lint's `ImpliedQuantity` fails the build.
 *
 * The number may be a `%d` or, formatted before ("1.2K"), a `%s`. What a `%s` holds is not in the resources, so a form
 * whose only placeholder is something else, a size or a name, passes.
 */
object PluralNumbers {
    /** The plurals of the `strings.xml` text [xml] with a form that has no number, each with those forms. */
    fun violations(xml: String): Map<String, List<String>> =
        Translations
            .resources(xml)
            .filter { it.tagName == "plurals" }
            .associate { plural -> plural.getAttribute("name") to formsWithoutNumber(plural) }
            .filterValues { it.isNotEmpty() }

    fun message(violations: List<String>): String =
        "A form of these plurals has no number (docs/TRANSLATING.md):\n" +
            violations.joinToString(separator = "\n") { "  $it" } +
            "\nPut the number in every form (\"%1\$d chat\"). A text that leaves it out for one thing is a string of " +
            "its own, shown when the count is exactly 1 (countStringResource in core:ui)."

    private fun formsWithoutNumber(plural: Element): List<String> {
        val items = plural.getElementsByTagName("item")
        return (0 until items.length)
            .map { items.item(it) as Element }
            .filterNot { NUMBER.containsMatchIn(it.textContent.replace("%%", "")) }
            .map { it.getAttribute("quantity") }
    }

    // %d, %1$d, %,d, %s, %1$s; "%%", a percent sign, is taken out before.
    private val NUMBER = Regex("""%(\d+\$)?[-+0,(]*\d*[ds]""")
}

/**
 * Fails when a plural in the module's `res/values` breaks [PluralNumbers], naming it; registered for every Android
 * module by `pingogram.android.lint`, run by `check`.
 */
@CacheableTask
abstract class PluralNumbersCheckTask : DefaultTask() {
    /** The files of the module's `res/values` directories, in every source set. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val valueFiles: ConfigurableFileCollection

    /** Lists the files checked, so the task has an output to be up to date with. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val files = valueFiles.files.sortedBy(File::getPath)
        val violations =
            files.flatMap { file ->
                PluralNumbers.violations(file.readText()).map { (name, forms) ->
                    "$name (${forms.joinToString()}) in ${file.path}"
                }
            }
        if (violations.isNotEmpty()) throw GradleException(PluralNumbers.message(violations))
        report.get().asFile.writeText(files.joinToString(separator = "\n", postfix = "\n") { it.name })
    }
}

/** `checkPluralNumbers` ([PluralNumbersCheckTask]) over the module's `res/values`, run by `check`. */
internal fun Project.registerPluralNumbersCheck() {
    val task =
        tasks.register<PluralNumbersCheckTask>("checkPluralNumbers") {
            group = "verification"
            description = "Checks that every form of the module's English plurals has its number."
            valueFiles.from(fileTree("src") { include("*/res/values/*.xml") })
            report.set(layout.buildDirectory.file("reports/plural-numbers.txt"))
        }
    tasks.named("check") { dependsOn(task) }
}
