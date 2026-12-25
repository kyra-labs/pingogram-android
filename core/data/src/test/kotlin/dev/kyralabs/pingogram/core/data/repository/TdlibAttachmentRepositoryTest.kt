package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.ImageInfo
import dev.kyralabs.pingogram.core.data.attachment.Orientation
import dev.kyralabs.pingogram.core.data.attachment.PhoneContact
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import dev.kyralabs.pingogram.core.domain.model.Contact
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Location
import dev.kyralabs.pingogram.core.domain.model.NewChecklist
import dev.kyralabs.pingogram.core.domain.model.NewPoll
import dev.kyralabs.pingogram.core.domain.model.NewPollOption
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.domain.model.TextQuote
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeComposerSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** What [TdlibAttachmentRepository] sends for the attach menu: the exact contents, albums, replies and options. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibAttachmentRepositoryTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()
    private val content = FakeContentSource()
    private val media = FakeMediaProcessor()
    private val files by lazy { UploadFiles { cacheDir } }

    private fun TestScope.repository(sendsSilently: Boolean = false) =
        TdlibAttachmentRepository(
            client = client,
            files = files,
            content = content,
            media = media,
            io = StandardTestDispatcher(testScheduler),
            scope = backgroundScope,
            sendDefaults = SendDefaults(FakeComposerSettingsRepository(silently = sendsSilently)),
        )

    private fun answerSends() {
        client.on(TdApi.SendMessage::class, TdResult.Success(message(id = -1)))
        client.on(TdApi.SendMessageAlbum::class) { album ->
            TdResult.Success(messages(*Array(album.inputMessageContents.size) { message(id = -1L - it) }))
        }
    }

    /** A copy in a directory of its own, as the preparer leaves it. */
    private fun copy(name: String): String = File(files.newUploadDirectory(), name).apply { writeText("data") }.path

    private fun photo(name: String = "photo.jpg") = Attachment.Photo(copy(name), 4, width = 1280, height = 960)

    private fun video() =
        Attachment.Video(
            path = copy("clip.mp4"),
            size = 4,
            width = 1080,
            height = 1920,
            duration = 12,
            thumbnail = AttachmentThumbnail("/cache/uploads/x/thumbnail.jpg", 180, 320),
        )

    private fun document(name: String = "report.pdf") = Attachment.Document(copy(name), 4, name, "application/pdf")

    private fun text(text: String) = FormattedText(text, persistentListOf())

    /** Each sent message as the kinds of its contents, and the index of the content with the caption. */
    private fun sentShape(): List<String> =
        client.sent.mapNotNull { function ->
            val contents =
                when (function) {
                    is TdApi.SendMessage -> listOf(function.inputMessageContent)
                    is TdApi.SendMessageAlbum -> function.inputMessageContents.toList()
                    else -> return@mapNotNull null
                }
            val kinds = contents.joinToString(",") { it.javaClass.simpleName.removePrefix("InputMessage") }
            val captioned = contents.indexOfFirst { it.caption?.text?.isNotEmpty() == true }
            "${function.javaClass.simpleName}($kinds; caption $captioned)"
        }

    private val TdApi.InputMessageContent.caption: TdApi.FormattedText?
        get() =
            when (this) {
                is TdApi.InputMessagePhoto -> caption
                is TdApi.InputMessageVideo -> caption
                is TdApi.InputMessageDocument -> caption
                else -> null
            }

    @Test
    fun `a photo goes as an inputMessagePhoto of its copy, with its size and caption`() =
        runTest {
            answerSends()
            val photo = photo()
            val caption = FormattedText("Look", persistentListOf(TextEntity(0, 4, TextEntityType.Bold)))

            val result = repository().send(CHAT, listOf(photo), caption)

            val request = client.sentOf<TdApi.SendMessage>().single()
            val content = request.inputMessageContent as TdApi.InputMessagePhoto
            val input = content.photo
            assertEquals(Outcome.Success(Unit), result)
            assertEquals(
                listOf<Any?>(CHAT, null, null, null),
                listOf(request.chatId, request.topicId, request.replyTo, request.replyMarkup),
            )
            assertEquals(photo.path, (input.photo as TdApi.InputFileLocal).path)
            assertEquals(
                listOf<Any?>(null, null, 0, 1280, 960),
                listOf(input.thumbnail, input.video, input.addedStickerFileIds.size, input.width, input.height),
            )
            assertEquals(
                listOf<Any?>("Look", 1, false, null, false),
                listOf(
                    content.caption.text,
                    content.caption.entities.size,
                    content.showCaptionAboveMedia,
                    content.selfDestructType,
                    content.hasSpoiler,
                ),
            )
        }

    @Test
    fun `a video goes streamable with its thumbnail, length and size as it plays`() =
        runTest {
            answerSends()
            val video = video()

            repository().send(CHAT, listOf(video), text(""))

            val content = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessageVideo
            val input = content.video
            assertEquals(video.path, (input.video as TdApi.InputFileLocal).path)
            val thumbnail = input.thumbnail
            assertEquals(
                listOf<Any?>("/cache/uploads/x/thumbnail.jpg", 180, 320),
                listOf((thumbnail.thumbnail as TdApi.InputFileLocal).path, thumbnail.width, thumbnail.height),
            )
            assertEquals(
                listOf<Any?>(null, 0, 0, 12, 1080, 1920, true),
                listOf(
                    input.cover,
                    input.startTimestamp,
                    input.addedStickerFileIds.size,
                    input.duration,
                    input.width,
                    input.height,
                    input.supportsStreaming,
                ),
            )
            assertNull(content.caption)
        }

    @Test
    fun `a file goes as a document with content type detection`() =
        runTest {
            answerSends()
            val picked = document()

            repository().send(CHAT, listOf(picked), text("Q3"))

            val content = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessageDocument
            assertEquals(picked.path, (content.document.document as TdApi.InputFileLocal).path)
            val document = content.document
            assertEquals(
                listOf<Any?>(null, false, "Q3"),
                listOf(document.thumbnail, document.disableContentTypeDetection, content.caption.text),
            )
        }

    @Test
    fun `photos and videos go as one album, the caption with the first one`() =
        runTest {
            answerSends()

            repository().send(CHAT, listOf(photo(), video(), photo()), text("Trip"))

            assertEquals(listOf("SendMessageAlbum(Photo,Video,Photo; caption 0)"), sentShape())
        }

    @Test
    fun `more than ten go as albums of ten`() =
        runTest {
            answerSends()

            repository().send(CHAT, List(12) { photo() }, text(""))

            val albums = client.sentOf<TdApi.SendMessageAlbum>().map { it.inputMessageContents.size }
            assertEquals(listOf(10, 2), albums)
        }

    @Test
    fun `one left over after an album of ten goes as a message of its own`() =
        runTest {
            answerSends()

            repository().send(CHAT, List(11) { photo() }, text("Caption"))

            assertEquals(
                listOf(
                    "SendMessageAlbum(Photo,Photo,Photo,Photo,Photo,Photo,Photo,Photo,Photo,Photo; caption 0)",
                    "SendMessage(Photo; caption -1)",
                ),
                sentShape(),
            )
        }

    @Test
    fun `documents go as an album of documents, the caption with the last one`() =
        runTest {
            answerSends()

            val documents = listOf(document("a.pdf"), document("b.pdf"), document("c.pdf"))

            repository().send(CHAT, documents, text("All three"))

            assertEquals(listOf("SendMessageAlbum(Document,Document,Document; caption 2)"), sentShape())
        }

    @Test
    fun `documents never share an album with photos`() =
        runTest {
            answerSends()

            repository().send(CHAT, listOf(photo(), photo(), document()), text("Mixed"))

            assertEquals(
                listOf("SendMessageAlbum(Photo,Photo; caption 0)", "SendMessage(Document; caption -1)"),
                sentShape(),
            )
        }

    @Test
    fun `the reply goes with the first message only, and the options with every one`() =
        runTest {
            answerSends()
            val options = SendOptions(silent = true, scheduledAt = 1_800_000_000)

            repository().send(CHAT, List(11) { photo() }, text(""), options, replyTo = ReplyTarget(42))

            val album = client.sentOf<TdApi.SendMessageAlbum>().single()
            val single = client.sentOf<TdApi.SendMessage>().single()
            assertEquals(42L, (album.replyTo as TdApi.InputMessageReplyToMessage).messageId)
            assertNull(single.replyTo)
            for (sent in listOf(album.options, single.options)) {
                assertTrue(sent.disableNotification)
                assertEquals(1_800_000_000, (sent.schedulingState as TdApi.MessageSchedulingStateSendAtDate).sendDate)
            }
        }

    @Test
    fun `with send silently by default on, every message of the attachments goes without a notification`() =
        runTest {
            answerSends()

            repository(sendsSilently = true).send(CHAT, List(11) { photo() }, text(""), SendOptions(), replyTo = null)

            val album = client.sentOf<TdApi.SendMessageAlbum>().single()
            val single = client.sentOf<TdApi.SendMessage>().single()
            assertTrue(album.options.disableNotification && single.options.disableNotification)
        }

    @Test
    fun `an attachment takes a quote and a reply in another chat along`() =
        runTest {
            answerSends()
            val quote = TextQuote(text("on tonight"), position = 18)

            repository().send(CHAT, listOf(photo()), text(""), replyTo = ReplyTarget(42, quote, chatId = 300))

            val replyTo =
                client.sentOf<TdApi.SendMessage>().single().replyTo as TdApi.InputMessageReplyToExternalMessage
            assertEquals(
                listOf<Any?>(300L, 42L, "on tonight", 18),
                listOf(replyTo.chatId, replyTo.messageId, replyTo.quote.text.text, replyTo.quote.position),
            )
        }

    @Test
    fun `editMedia sends the new photo with the caption and deletes the copy once TDLib answered`() =
        runTest {
            client.on(TdApi.EditMessageMedia::class, TdResult.Success(message(id = 9, chatId = CHAT)))
            val photo = photo()

            val result = repository().editMedia(CHAT, 9, photo, text("New view"), showCaptionAboveMedia = true)
            runCurrent()

            val request = client.sentOf<TdApi.EditMessageMedia>().single()
            val content = request.inputMessageContent as TdApi.InputMessagePhoto
            assertEquals(Outcome.Success(Unit), result)
            assertEquals(listOf<Any?>(CHAT, 9L, null), listOf(request.chatId, request.messageId, request.replyMarkup))
            assertEquals(
                listOf<Any?>(photo.path, "New view", true),
                listOf(
                    (content.photo.photo as TdApi.InputFileLocal).path,
                    content.caption.text,
                    content.showCaptionAboveMedia,
                ),
            )
            assertFalse(File(photo.path).exists())
        }

    @Test
    fun `a refused media edit fails, its copy deleted too, and an empty caption is none`() =
        runTest {
            client.on(TdApi.EditMessageMedia::class, TdResult.Failure(TdError(400, "MESSAGE_NOT_MODIFIED")))
            val file = document()

            val result = repository().editMedia(CHAT, 9, file, text(""))
            runCurrent()

            val content =
                client.sentOf<TdApi.EditMessageMedia>().single().inputMessageContent as TdApi.InputMessageDocument
            assertTrue(result is Outcome.Failure)
            assertNull(content.caption)
            assertFalse(File(file.path).exists())
        }

    @Test
    fun `a refused send fails and deletes the copies of what was not sent`() =
        runTest {
            val refusal = TdError(400, "Not enough rights to send photos to the chat")
            client.on(TdApi.SendMessageAlbum::class, TdResult.Failure(refusal))
            val photos = listOf(photo(), photo())

            val result = repository().send(CHAT, photos, text(""))
            runCurrent()

            assertEquals(Outcome.Failure(DomainError.SendingNotAllowed), result)
            assertTrue(photos.none { File(it.path).exists() })
        }

    @Test
    fun `a contact goes as an inputMessageContact without vCard`() =
        runTest {
            answerSends()

            repository().sendContact(CHAT, Contact("+15551234567", "Ada Lovelace", "", 0), replyTo = ReplyTarget(7))

            val request = client.sentOf<TdApi.SendMessage>().single()
            val contact = (request.inputMessageContent as TdApi.InputMessageContact).contact
            assertEquals(
                listOf<Any?>("+15551234567", "Ada Lovelace", "", "", 0L),
                listOf(contact.phoneNumber, contact.firstName, contact.lastName, contact.vcard, contact.userId),
            )
            assertEquals(7L, (request.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        }

    @Test
    fun `a location goes as an inputMessageLocation with its accuracy, replying and silent as asked`() =
        runTest {
            answerSends()
            val here = DeviceLocation(Location(48.858370, 2.294481), accuracyMeters = 12.5f)

            repository().sendLocation(CHAT, here, SendOptions(silent = true), replyTo = ReplyTarget(7))

            val request = client.sentOf<TdApi.SendMessage>().single()
            val location = (request.inputMessageContent as TdApi.InputMessageLocation).location
            assertEquals(
                listOf(48.858370, 2.294481, 12.5),
                listOf(location.latitude, location.longitude, location.horizontalAccuracy),
            )
            assertEquals(7L, (request.replyTo as TdApi.InputMessageReplyToMessage).messageId)
            assertTrue(request.options.disableNotification)
        }

    @Test
    fun `a greeting sticker is one Telegram offers, sent in reply to the join message`() =
        runTest {
            answerSends()
            client.on(TdApi.GetGreetingStickers::class) {
                TdResult.Success(TdApi.Stickers(arrayOf(TdApiFixtures.sticker(emoji = "👋"))))
            }

            val result = repository().sendGreetingSticker(CHAT, ReplyTarget(9))

            assertEquals(Outcome.Success(Unit), result)
            val request = client.sentOf<TdApi.SendMessage>().single()
            assertEquals("👋", (request.inputMessageContent as TdApi.InputMessageSticker).emoji)
            assertEquals(9L, (request.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        }

    @Test
    fun `without greeting stickers nothing is sent`() =
        runTest {
            answerSends()
            client.on(TdApi.GetGreetingStickers::class) { TdResult.Success(TdApi.Stickers(emptyArray())) }

            val result = repository().sendGreetingSticker(CHAT, ReplyTarget(9))

            assertEquals(Outcome.Failure(DomainError.NotFound), result)
            assertEquals(emptyList<TdApi.SendMessage>(), client.sentOf<TdApi.SendMessage>())
        }

    @Test
    fun `a sticker goes as an inputMessageSticker of its file, size and emoji, with the reply`() =
        runTest {
            answerSends()
            val duck =
                Sticker(
                    setId = 7,
                    width = 512,
                    height = 480,
                    emoji = "🦆",
                    format = StickerFormat.Tgs,
                    thumbnail = null,
                    file = FileRef(70, 30_000),
                )

            repository().sendSticker(CHAT, duck, replyTo = ReplyTarget(7))

            val request = client.sentOf<TdApi.SendMessage>().single()
            val content = request.inputMessageContent as TdApi.InputMessageSticker
            assertEquals(70, (content.sticker.sticker as TdApi.InputFileId).id)
            assertEquals(listOf(512, 480), listOf(content.sticker.width, content.sticker.height))
            assertEquals("🦆", content.emoji)
            assertEquals(7L, (request.replyTo as TdApi.InputMessageReplyToMessage).messageId)
        }

    @Test
    fun `a GIF goes with its caption above or below it, and without one when it is blank`() =
        runTest {
            answerSends()
            val cat =
                Animation(2, 320, 240, "video/mp4", minithumbnail = null, thumbnail = null, file = FileRef(10, 100))

            repository().sendAnimation(
                CHAT,
                cat,
                caption = FormattedText("Monday mood", persistentListOf()),
                captionAbove = true,
            )
            repository().sendAnimation(CHAT, cat, caption = FormattedText(" ", persistentListOf()), captionAbove = true)

            val (captioned, blank) =
                client.sentOf<TdApi.SendMessage>().map {
                    it.inputMessageContent as TdApi.InputMessageAnimation
                }
            assertEquals(10, (captioned.animation.animation as TdApi.InputFileId).id)
            assertEquals("Monday mood", captioned.caption.text)
            assertEquals(true, captioned.showCaptionAboveMedia)
            assertEquals("", blank.caption.text)
            assertEquals(false, blank.showCaptionAboveMedia)
        }

    @Test
    fun `a location's accuracy stays within what Telegram takes, 0 when unknown`() =
        runTest {
            answerSends()

            repository().sendLocation(CHAT, DeviceLocation(Location(1.0, 2.0), accuracyMeters = 2_400f))
            repository().sendLocation(CHAT, DeviceLocation(Location(1.0, 2.0), accuracyMeters = null))

            val accuracies =
                client.sentOf<TdApi.SendMessage>().map {
                    (it.inputMessageContent as TdApi.InputMessageLocation).location.horizontalAccuracy
                }
            assertEquals(listOf(1_500.0, 0.0), accuracies)
        }

    @Test
    fun `a checklist goes out with its tasks numbered and who may change it`() =
        runTest {
            answerSends()
            val checklist =
                NewChecklist(
                    "Release",
                    persistentListOf("Tag", "Post"),
                    othersCanAddTasks = true,
                    othersCanMarkTasksAsDone = false,
                )

            repository().sendChecklist(CHAT, checklist)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessageChecklist
            assertEquals("Release", sent.checklist.title.text)
            assertEquals(listOf(1 to "Tag", 2 to "Post"), sent.checklist.tasks.map { it.id to it.text.text })
            assertEquals(
                listOf(true, false),
                listOf(sent.checklist.othersCanAddTasks, sent.checklist.othersCanMarkTasksAsDone),
            )
        }

    @Test
    fun `a regular poll lets voters change their vote`() =
        runTest {
            answerSends()
            val poll =
                NewPoll(
                    "Lunch?",
                    persistentListOf(NewPollOption("Pizza"), NewPollOption("Sushi")),
                    isAnonymous = false,
                    allowsMultipleAnswers = true,
                )

            repository().sendPoll(CHAT, poll)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            assertEquals("Lunch?", sent.question.text)
            assertEquals(listOf("Pizza", "Sushi"), sent.options.map { it.text.text })
            assertTrue(sent.options.all { it.media == null })
            assertEquals(
                listOf<Any?>(null, null, false, true, true, false, 0, false, false, 0, 0, false),
                listOf(
                    sent.description,
                    sent.media,
                    sent.isAnonymous,
                    sent.allowsMultipleAnswers,
                    sent.allowsRevoting,
                    sent.membersOnly,
                    sent.countryCodes.size,
                    sent.shuffleOptions,
                    sent.hideResultsUntilCloses,
                    sent.openPeriod,
                    sent.closeDate,
                    sent.isClosed,
                ),
            )
            assertFalse((sent.type as TdApi.InputPollTypeRegular).allowAddingOptions)
        }

    @Test
    fun `a poll sends its description, photo, links, closing time and settings`() =
        runTest {
            answerSends()
            val poll =
                NewPoll(
                    "Which book?",
                    persistentListOf(NewPollOption("Piranesi"), NewPollOption("Klara", link = "https://example.org")),
                    isAnonymous = false,
                    allowsMultipleAnswers = false,
                    description = "We meet on Dec 14",
                    photo = Attachment.Photo("/uploads/1/poll.jpg", size = 1_200_000, width = 1280, height = 960),
                    allowsRevoting = false,
                    hidesResults = true,
                    shufflesOptions = true,
                    allowsAddingOptions = true,
                    openPeriod = 3_600,
                )

            repository().sendPoll(CHAT, poll)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            val photo = (sent.media as TdApi.InputPollMediaPhoto).photo.photo as TdApi.InputFileLocal
            assertEquals(listOf("We meet on Dec 14", "/uploads/1/poll.jpg"), listOf(sent.description.text, photo.path))
            assertEquals(
                listOf<String?>(null, "https://example.org"),
                sent.options.map { (it.media as? TdApi.InputPollMediaLink)?.url },
            )
            assertEquals(
                listOf<Any>(false, true, true, 3_600, 0),
                listOf(
                    sent.allowsRevoting,
                    sent.hideResultsUntilCloses,
                    sent.shuffleOptions,
                    sent.openPeriod,
                    sent.closeDate,
                ),
            )
            assertTrue((sent.type as TdApi.InputPollTypeRegular).allowAddingOptions)
        }

    @Test
    fun `a channel's poll limits its voters to subscribers or some countries`() =
        runTest {
            answerSends()
            val options = persistentListOf(NewPollOption("Yes"), NewPollOption("No"))
            val poll =
                NewPoll(
                    "Ok?",
                    options,
                    isAnonymous = true,
                    allowsMultipleAnswers = false,
                    membersOnly = true,
                    countryCodes = persistentListOf("DE", "FR"),
                )

            repository().sendPoll(CHAT, poll)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            assertTrue(sent.membersOnly)
            assertEquals(listOf("DE", "FR"), sent.countryCodes.toList())
        }

    @Test
    fun `an anonymous poll adds no answers later`() =
        runTest {
            answerSends()
            val options = persistentListOf(NewPollOption("Yes"), NewPollOption("No"))
            val poll =
                NewPoll("Ok?", options, isAnonymous = true, allowsMultipleAnswers = false, allowsAddingOptions = true)

            repository().sendPoll(CHAT, poll)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            assertFalse((sent.type as TdApi.InputPollTypeRegular).allowAddingOptions)
        }

    @Test
    fun `a quiz with two correct answers takes two answers per voter and keeps its explanation`() =
        runTest {
            answerSends()
            val options = persistentListOf(NewPollOption("suspend"), NewPollOption("val"), NewPollOption("defer"))
            val quiz =
                NewPoll(
                    "Kotlin keywords?",
                    options,
                    isAnonymous = true,
                    allowsMultipleAnswers = false,
                    correctOptionIndexes = persistentListOf(0, 1),
                    explanation = "defer isn't one",
                    closeDate = 1_796_580_000,
                )

            repository().sendPoll(CHAT, quiz)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            val type = sent.type as TdApi.InputPollTypeQuiz
            assertArrayEquals(intArrayOf(0, 1), type.correctOptionIds)
            assertEquals("defer isn't one", type.explanation.text)
            assertEquals(
                listOf(true, false, 1_796_580_000),
                listOf(sent.allowsMultipleAnswers, sent.allowsRevoting, sent.closeDate),
            )
        }

    @Test
    fun `a quiz has one correct option, one answer and final votes`() =
        runTest {
            answerSends()
            val options = persistentListOf(NewPollOption("3"), NewPollOption("4"), NewPollOption("5"))
            val quiz =
                NewPoll(
                    "2 + 2?",
                    options,
                    isAnonymous = true,
                    allowsMultipleAnswers = true,
                    correctOptionIndexes = persistentListOf(1),
                )

            repository().sendPoll(CHAT, quiz)

            val sent = client.sentOf<TdApi.SendMessage>().single().inputMessageContent as TdApi.InputMessagePoll
            val type = sent.type as TdApi.InputPollTypeQuiz
            assertArrayEquals(intArrayOf(1), type.correctOptionIds)
            assertEquals(listOf<Any?>("", null), listOf(type.explanation.text, type.explanationMedia))
            assertEquals(
                listOf(true, false, false),
                listOf(sent.isAnonymous, sent.allowsMultipleAnswers, sent.allowsRevoting),
            )
        }

    @Test
    fun `cancelling an upload deletes its messages for everyone`() =
        runTest {
            client.on(TdApi.DeleteMessages::class, TdResult.Success(TdApi.Ok()))

            val result = repository().cancelUpload(CHAT, listOf(-1L, -2L))

            val request = client.sentOf<TdApi.DeleteMessages>().single()
            assertEquals(Outcome.Success(Unit), result)
            assertEquals(listOf(-1L, -2L), request.messageIds.toList())
            assertTrue(request.revoke)
        }

    @Test
    fun `a picked contact is read with its name and number`() =
        runTest {
            content.contacts["content://phone/1"] = PhoneContact(" Ada Lovelace ", " +1 555 123 ")
            content.contacts["content://phone/2"] = PhoneContact("", "+44 20 7946")
            content.contacts["content://phone/3"] = PhoneContact("N".repeat(80), "+1")

            val repository = repository()

            assertEquals(
                Outcome.Success(Contact("+1 555 123", "Ada Lovelace", "", 0)),
                repository.readContact("content://phone/1"),
            )
            assertEquals(
                Outcome.Success(Contact("+44 20 7946", "+44 20 7946", "", 0)),
                repository.readContact("content://phone/2"),
            )
            assertEquals(64, ((repository.readContact("content://phone/3") as Outcome.Success).value.firstName.length))
            assertEquals(Outcome.Failure(DomainError.FileUnavailable), repository.readContact("content://phone/4"))
        }

    @Test
    fun `a camera photo is prepared and the camera's file deleted`() =
        runTest {
            val repository = repository()
            val shot = File((repository.newCameraFile() as Outcome.Success).value)
            shot.writeBytes(byteArrayOf(1))
            media.images[1] = ImageInfo(800, 600, Orientation.Normal)

            val photo = (repository.prepareCameraPhoto(shot.path) as Outcome.Success).value

            assertTrue(photo is Attachment.Photo)
            assertFalse(shot.exists())
        }

    @Test
    fun `only the camera's own files are prepared or deleted as camera photos`() =
        runTest {
            val elsewhere = File(cacheDir, "elsewhere.jpg").apply { writeBytes(byteArrayOf(1)) }
            val repository = repository()

            assertEquals(Outcome.Failure(DomainError.FileUnavailable), repository.prepareCameraPhoto(elsewhere.path))
            repository.discardCameraFile(elsewhere.path)
            runCurrent()

            assertTrue(elsewhere.exists())
        }

    @Test
    fun `discarding deletes the copies, which are missing then`() =
        runTest {
            val attachments = listOf(photo(), document())

            repository().discard(attachments)
            runCurrent()

            assertTrue(attachments.none { File(it.path).exists() })
            assertEquals(attachments, repository().missing(attachments + photo()))
        }

    private companion object {
        const val CHAT = 100L
    }
}
