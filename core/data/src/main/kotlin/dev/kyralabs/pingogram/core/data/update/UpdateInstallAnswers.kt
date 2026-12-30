package dev.kyralabs.pingogram.core.data.update

import android.content.Intent

/** Where the receiver of Android's answers to an installation hands them, on [AppUpdater.installer]'s installer. */
interface UpdateInstallAnswers {
    fun onStatus(answer: Intent)
}
