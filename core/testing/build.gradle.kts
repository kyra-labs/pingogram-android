// Fakes (FakeTdlibClient), fixtures and test rules, used only from test source sets.
plugins {
    alias(libs.plugins.pingogram.android.library)
    // Kotlin warnings fail the build here (docs/audit/v1-readiness.md).
    alias(libs.plugins.pingogram.kotlin.warnings)
}

dependencies {
    api(projects.core.domain)
    api(projects.core.tdlib)
    // assertAccessible: semantics checks for Compose UI tests (docs/audit/accessibility.md).
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui.test.junit4)
    // FakeActivityResultRegistry: activity results without another app, for Compose UI tests.
    api(libs.androidx.activity.compose)
    // EmojiStatusFakes: a custom emoji renderer for the emoji statuses' unit tests and goldens.
    implementation(projects.core.ui)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
