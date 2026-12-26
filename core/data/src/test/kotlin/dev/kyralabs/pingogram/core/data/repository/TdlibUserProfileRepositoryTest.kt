package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Birthdate
import dev.kyralabs.pingogram.core.domain.model.UserFullInfo
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.formattedText
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.photoSize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [TdlibUserProfileRepository] on a [FakeTdlibClient]: the full info and its changes, and the profile photos' pages.
 */
class TdlibUserProfileRepositoryTest {
    private val client = FakeTdlibClient()

    /** The repository under test: one per test, made in the test's scope. */
    private var made: TdlibUserProfileRepository? = null

    private fun TestScope.repository() = made ?: TdlibUserProfileRepository(client, backgroundScope).also { made = it }

    private fun fullInfo(
        bio: String? = "Mathematician",
        birthdate: TdApi.Birthdate? = null,
        blockList: TdApi.BlockList? = null,
        botInfo: TdApi.BotInfo? = null,
        groupsInCommon: Int = 0,
        note: String? = null,
    ) = TdApi.UserFullInfo().also {
        it.note = note?.let(::formattedText)
        it.bio = bio?.let(::formattedText)
        it.birthdate = birthdate
        it.blockList = blockList
        it.botInfo = botInfo
        it.groupInCommonCount = groupsInCommon
    }

    @Test
    fun `the full info holds the bio, the birthday, the block state and the groups in common`() =
        runTest {
            client.on(
                TdApi.GetUserFullInfo::class,
                TdResult.Success(
                    fullInfo(
                        birthdate = TdApi.Birthdate(10, 12, 1815),
                        blockList = TdApi.BlockListMain(),
                        groupsInCommon = 3,
                    ),
                ),
            )

            repository().fullInfo(42).test {
                val info = (awaitItem() as Outcome.Success).value
                assertEquals("Mathematician", info.bio.text)
                assertEquals(Birthdate(10, 12, 1815), info.birthdate)
                assertEquals(true, info.isBlocked)
                assertEquals(3, info.groupsInCommon)
                assertNull(info.botDescription)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(42L, client.sentOf<TdApi.GetUserFullInfo>().single().userId)
        }

    @Test
    fun `a birthday without a year and the stories block list read as such`() =
        runTest {
            client.on(
                TdApi.GetUserFullInfo::class,
                TdResult.Success(fullInfo(birthdate = TdApi.Birthdate(1, 4, 0), blockList = TdApi.BlockListStories())),
            )

            repository().fullInfo(42).test {
                val info = (awaitItem() as Outcome.Success).value
                assertEquals(Birthdate(1, 4, null), info.birthdate)
                assertEquals(false, info.isBlocked)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `whether the user can be called, and with video, comes from the full info`() =
        runTest {
            val info =
                fullInfo().also {
                    it.canBeCalled = true
                    it.supportsVideoCalls = true
                }
            client.on(TdApi.GetUserFullInfo::class, TdResult.Success(info))

            repository().fullInfo(42).test {
                val mapped = (awaitItem() as Outcome.Success).value
                assertEquals(true, mapped.canBeCalled)
                assertEquals(true, mapped.supportsVideoCalls)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a bot's description comes from its bot info`() =
        runTest {
            val bot = TdApi.BotInfo().also { it.description = "Finds stickers" }
            client.on(TdApi.GetUserFullInfo::class, TdResult.Success(fullInfo(bio = null, botInfo = bot)))

            repository().fullInfo(7).test {
                val info = (awaitItem() as Outcome.Success).value
                assertEquals("Finds stickers", info.botDescription)
                assertEquals("", info.bio.text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `changes of the user's full info follow, others' are left out`() =
        runTest {
            client.on(TdApi.GetUserFullInfo::class, TdResult.Success(fullInfo()))

            repository().fullInfo(42).test {
                awaitItem()
                client.emit(TdApi.UpdateUserFullInfo(43, fullInfo(bio = "Someone else")))
                client.emit(TdApi.UpdateUserFullInfo(42, fullInfo(bio = "Poet", blockList = TdApi.BlockListMain())))

                val changed = (awaitItem() as Outcome.Success<UserFullInfo>).value
                assertEquals("Poet", changed.bio.text)
                assertEquals(true, changed.isBlocked)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a failed request is the first value`() =
        runTest {
            client.on(TdApi.GetUserFullInfo::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 8")))

            repository().fullInfo(42).test {
                assertEquals(Outcome.Failure(DomainError.FloodWait(8)), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the note about a contact comes from the full info, empty without one`() =
        runTest {
            client.on(TdApi.GetUserFullInfo::class, TdResult.Success(fullInfo(note = "Owes me a chai")))

            repository().fullInfo(42).test {
                assertEquals("Owes me a chai", (awaitItem() as Outcome.Success).value.note.text)
                client.emit(TdApi.UpdateUserFullInfo(42, fullInfo(note = null)))
                assertEquals("", (awaitItem() as Outcome.Success).value.note.text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `setting the note sends it as plain text, trimmed`() =
        runTest {
            client.on(TdApi.SetUserNote::class, TdResult.Success(TdApi.Ok()))

            assertEquals(Outcome.Success(Unit), repository().setNote(42, "  Met at DroidCon  "))

            val request = client.sentOf<TdApi.SetUserNote>().single()
            assertEquals(42L, request.userId)
            assertEquals("Met at DroidCon", request.note.text)
            assertEquals(0, request.note.entities.size)
        }

    @Test
    fun `a refused note is the request's error`() =
        runTest {
            client.on(TdApi.SetUserNote::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 5")))

            assertEquals(Outcome.Failure(DomainError.FloodWait(5)), repository().setNote(42, "Note"))
        }

    @Test
    fun `suggesting a birthday sends it, its year 0 when left out`() =
        runTest {
            client.on(TdApi.SuggestUserBirthdate::class, TdResult.Success(TdApi.Ok()))

            assertEquals(Outcome.Success(Unit), repository().suggestBirthdate(42, Birthdate(10, 12, 1815)))
            assertEquals(Outcome.Success(Unit), repository().suggestBirthdate(42, Birthdate(29, 2, null)))

            val (full, noYear) = client.sentOf<TdApi.SuggestUserBirthdate>()
            assertEquals(42L, full.userId)
            assertEquals(listOf(10, 12, 1815), with(full.birthdate) { listOf(day, month, year) })
            assertEquals(listOf(29, 2, 0), with(noYear.birthdate) { listOf(day, month, year) })
        }

    @Test
    fun `a refused suggestion is the request's error`() =
        runTest {
            client.on(TdApi.SuggestUserBirthdate::class, TdResult.Failure(TdError(400, "BIRTHDAY_INVALID")))

            assertTrue(repository().suggestBirthdate(42, Birthdate(31, 2, null)) is Outcome.Failure)
        }

    @Test
    fun `a photo set for a contact is the profile's and not among their photos`() =
        runTest {
            assertEquals(PERSONAL, unlistedPhotoOf(personal = PERSONAL, own = OWN, public = PUBLIC))
            assertEquals(PERSONAL, unlistedPhotoOf(personal = PERSONAL))
        }

    @Test
    fun `a public photo is the profile's only in place of a hidden one`() =
        runTest {
            assertEquals(PUBLIC, unlistedPhotoOf(public = PUBLIC))
            assertNull(unlistedPhotoOf(own = OWN, public = PUBLIC))
        }

    @Test
    fun `a profile whose photo is among the user's photos, or that has none, has no unlisted one`() =
        runTest {
            assertNull(unlistedPhotoOf(own = OWN))
            assertNull(unlistedPhotoOf())
        }

    /** The id of the unlisted photo of a user with these photos, by their ids. */
    private suspend fun TestScope.unlistedPhotoOf(
        personal: Long? = null,
        own: Long? = null,
        public: Long? = null,
    ): Long? {
        val info =
            fullInfo().also {
                it.personalPhoto = personal?.let(::chatPhoto)
                it.photo = own?.let(::chatPhoto)
                it.publicPhoto = public?.let(::chatPhoto)
            }
        client.on(TdApi.GetUserFullInfo::class, TdResult.Success(info))
        return (repository().fullInfo(42).first() as Outcome.Success).value.unlistedPhoto?.id
    }

    private fun chatPhoto(id: Long) =
        TdApi.ChatPhoto(id, 1_700_000_000, null, arrayOf(photoSize("a", 160, 160)), null, null, null)

    @Test
    fun `profile photos come a page at a time, newest first, with the total count`() =
        runTest {
            client.on(TdApi.GetUserProfilePhotos::class, TdResult.Success(TdApi.ChatPhotos(12, arrayOf(chatPhoto(5)))))

            val page = (repository().profilePhotos(42, offset = 20, limit = 10) as Outcome.Success).value

            assertEquals(12, page.totalCount)
            assertEquals(5L, page.photos.single().id)
            assertEquals(1_700_000_000L, page.photos.single().addedDate)
            assertEquals(
                160,
                page.photos
                    .single()
                    .photo.sizes
                    .single()
                    .width,
            )
            val request = client.sentOf<TdApi.GetUserProfilePhotos>().single()
            assertEquals(42L, request.userId)
            assertEquals(20, request.offset)
            assertEquals(10, request.limit)
        }

    private companion object {
        const val PERSONAL = 1L
        const val OWN = 2L
        const val PUBLIC = 3L
    }
}
