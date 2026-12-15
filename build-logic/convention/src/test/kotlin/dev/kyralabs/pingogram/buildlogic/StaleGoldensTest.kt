package dev.kyralabs.pingogram.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class StaleGoldensTest {
    @TempDir
    lateinit var root: File

    private val copy by lazy { root.resolve("build/intermediates/roborazzi") }
    private val goldens by lazy { root.resolve("src/test/snapshots") }

    private fun File.write(path: String) = resolve(path).apply { parentFile.mkdirs() }.writeText(path)

    private fun File.files() =
        walkTopDown()
            .filter(File::isFile)
            .map { it.relativeTo(this).path }
            .sorted()
            .toList()

    @Test
    fun `a golden deleted from source is deleted from the copy`() {
        goldens.write("ButtonTest.many.light.png")
        copy.write("ButtonTest.many.light.png")
        copy.write("BadgeTest.unread.light.png")
        copy.write("BadgeTest.unread.dark.png")

        val removed = StaleGoldens.prune(copy, goldens)

        assertEquals(
            listOf("BadgeTest.unread.dark.png", "BadgeTest.unread.light.png"),
            removed.map { it.name }.sorted(),
        )
        assertEquals(listOf("ButtonTest.many.light.png"), copy.files())
    }

    @Test
    fun `goldens still in source are kept, as are the source goldens themselves`() {
        listOf("a/One.png", "Two.png").forEach {
            goldens.write(it)
            copy.write(it)
        }

        assertEquals(emptyList<File>(), StaleGoldens.prune(copy, goldens))
        assertEquals(listOf("Two.png", "a/One.png"), copy.files())
        assertEquals(listOf("Two.png", "a/One.png"), goldens.files())
    }

    @Test
    fun `with no goldens in source the copy is emptied`() {
        copy.write("BadgeTest.unread.light.png")

        StaleGoldens.prune(copy, goldens)

        assertEquals(emptyList<String>(), copy.files())
    }

    @Test
    fun `a copy that does not exist yet is left alone`() {
        goldens.write("ButtonTest.many.light.png")

        assertEquals(emptyList<File>(), StaleGoldens.prune(copy, goldens))
        assertEquals(listOf("ButtonTest.many.light.png"), goldens.files())
    }
}
