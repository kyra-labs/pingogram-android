package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntityType

/** The code blocks of this text, an empty line between two; empty without one. */
internal fun FormattedText.codeBlocks(): String =
    entities
        .filter { it.type == TextEntityType.Pre || it.type is TextEntityType.PreCode }
        .joinToString("\n\n") { text.substring(it.offset, it.offset + it.length).trimEnd('\n') }
