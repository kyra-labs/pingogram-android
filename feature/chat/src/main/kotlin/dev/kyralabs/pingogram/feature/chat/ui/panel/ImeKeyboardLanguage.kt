package dev.kyralabs.pingogram.feature.chat.ui.panel

import android.content.Context
import android.view.inputmethod.InputMethodManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [KeyboardLanguage] from the input method's current subtype ([keyboardLanguageTag]), asked of the system off the main
 * thread, as it is a call into another process.
 */
internal class ImeKeyboardLanguage
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:Dispatcher(IO) private val io: CoroutineDispatcher,
    ) : KeyboardLanguage {
        override suspend fun current(): String? =
            withContext(io) {
                val subtype = context.getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype
                keyboardLanguageTag(subtype?.mode, subtype?.languageTag)
            }
    }
