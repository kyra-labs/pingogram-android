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
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Every icon is Material Symbols Rounded at weight 400, grade 0 and optical size 24 (`docs/DESIGN_SYSTEM.md` §8), so
 * every stroke has the same weight: 80 on the symbols' 960 grid. Two mistakes are caught from a drawable's text:
 *
 * - a comment that cites npm `@material-symbols/svg-*`, whose SVGs are the symbols at optical size 48, a quarter
 *   thinner at 24 dp (npm `material-symbols`, the variable fonts, is fine: a glyph taken at opsz 24 is right);
 * - a stroked path in a 24 dp vector whose stroke is not the symbols' 80 on 960 (scaled by its groups and viewport).
 *
 * An outline drawn too thin cannot be told from the path data alone without false alarms, so filled paths are not
 * measured (`docs/audit/icons-2026-12.md`).
 */
object IconSources {
    /** Material Symbols' stroke at weight 400 and optical size 24, on the 960 grid. */
    const val STROKE = 80.0

    private const val GRID = 960.0
    private const val TOLERANCE = 1.0
    private const val ANDROID = "http://schemas.android.com/apk/res/android"
    private val NPM = Regex("""material-symbols/svg-""")
    private val COMMENT = Regex("""<!--([\s\S]*?)-->""")

    /** What is wrong with the drawable [text] (its file's contents), or nothing. */
    fun violations(text: String): List<String> {
        if (!text.contains("<vector")) return emptyList()
        val found = mutableListOf<String>()
        if (COMMENT.findAll(text).any { NPM.containsMatchIn(it.groupValues[1]) }) {
            found +=
                "cites npm @material-symbols/svg-*, whose SVGs are Material Symbols at optical size 48 and draw " +
                "strokes a quarter thinner at 24 dp. Import the 24 px Rounded symbol (docs/DESIGN_SYSTEM.md §8)."
        }
        found += strokeViolations(text)
        return found
    }

    private fun strokeViolations(text: String): List<String> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(text.byteInputStream()).documentElement
        if (root.localName != "vector") return emptyList()
        if (root.attr("width") != "24dp" || root.attr("height") != "24dp") return emptyList()
        val viewport = root.attr("viewportWidth")?.toDoubleOrNull() ?: return emptyList()
        val found = mutableListOf<String>()

        fun walk(
            element: Element,
            scale: Double,
        ) {
            val children = element.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                when (child.localName) {
                    "group" -> {
                        val sx = child.attr("scaleX")?.toDoubleOrNull() ?: 1.0
                        val sy = child.attr("scaleY")?.toDoubleOrNull() ?: 1.0
                        walk(child, scale * sqrt(abs(sx * sy)))
                    }

                    "path" -> {
                        val width = child.attr("strokeWidth")?.toDoubleOrNull() ?: continue
                        if (child.attr("strokeColor") == null) continue
                        val onGrid = width * scale * GRID / viewport
                        if (abs(onGrid - STROKE) > TOLERANCE) {
                            found +=
                                "draws a stroke of ${format(onGrid)} on the 960 grid; Material Symbols' strokes are " +
                                "${format(STROKE)} at weight 400 and optical size 24 (docs/DESIGN_SYSTEM.md §8)."
                        }
                    }
                }
            }
        }
        walk(root, 1.0)
        return found
    }

    private fun Element.attr(name: String): String? = getAttributeNS(ANDROID, name).ifEmpty { null }

    private fun format(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.ROOT, "%.1f", value)
}

/**
 * Fails when a drawable of the module breaks [IconSources]; registered for every Android module by
 * `pingogram.android.library` and `pingogram.android.application`, run by `check`.
 */
@CacheableTask
abstract class IconSourcesCheckTask : DefaultTask() {
    /** The module's drawables, in every source set. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val drawables: ConfigurableFileCollection

    /** Lists the drawables checked, so the task has an output to be up to date with. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val files = drawables.files.sortedBy(File::getPath)
        val problems =
            files.flatMap { file ->
                IconSources.violations(file.readText()).map { "${file.path}: $it" }
            }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString(separator = "\n"))
        report.get().asFile.writeText(files.joinToString(separator = "\n", postfix = "\n") { it.path })
    }
}

/** `checkIconSources` ([IconSourcesCheckTask]) over the module's drawables, run by `check`. */
internal fun Project.registerIconSourcesCheck() {
    val task =
        tasks.register<IconSourcesCheckTask>("checkIconSources") {
            group = "verification"
            description = "Checks that the module's icons are Material Symbols at optical size 24."
            drawables.from(fileTree("src") { include("*/res/drawable*/*.xml") })
            report.set(layout.buildDirectory.file("reports/icon-sources.txt"))
        }
    tasks.named("check") { dependsOn(task) }
}
