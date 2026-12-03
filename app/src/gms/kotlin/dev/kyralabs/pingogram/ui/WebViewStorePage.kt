package dev.kyralabs.pingogram.ui

import android.content.Intent
import androidx.core.net.toUri

/** Google Play's page of a WebView package, in the Play Store app (`gms`). */
internal val webViewStorePage =
    StorePage { packageName ->
        Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri()).setPackage("com.android.vending")
    }
