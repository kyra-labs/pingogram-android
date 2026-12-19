package dev.kyralabs.pingogram.feature.chat.ui.panel

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent

/** The emoji panel's view model reads the keyboard's language from the input method ([ImeKeyboardLanguage]). */
@Module
@InstallIn(ViewModelComponent::class)
internal interface KeyboardLanguageModule {
    @Binds
    fun keyboardLanguage(language: ImeKeyboardLanguage): KeyboardLanguage
}
