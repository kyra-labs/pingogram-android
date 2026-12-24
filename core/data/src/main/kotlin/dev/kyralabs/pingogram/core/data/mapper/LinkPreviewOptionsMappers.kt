package dev.kyralabs.pingogram.core.data.mapper

import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import org.drinkless.tdlib.TdApi

internal fun TdApi.LinkPreviewOptions.toLinkPreviewOptions(): LinkPreviewOptions =
    LinkPreviewOptions(
        isDisabled = isDisabled,
        url = url.orEmpty(),
        forceSmallMedia = forceSmallMedia,
        forceLargeMedia = forceLargeMedia,
        showAboveText = showAboveText,
    )

internal fun LinkPreviewOptions.toTdLinkPreviewOptions(): TdApi.LinkPreviewOptions =
    TdApi.LinkPreviewOptions(isDisabled, url, forceSmallMedia, forceLargeMedia, showAboveText)

internal fun TdApi.MessageText.toLinkPreviewOptions(): LinkPreviewOptions? = linkPreviewOptions?.toLinkPreviewOptions()
