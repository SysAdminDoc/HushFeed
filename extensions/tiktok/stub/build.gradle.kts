plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.morphe.extension.tiktok.stub"
    // The SDK the app.morphe.patches plugin compiles the extensions against (37 since 2.2.0).
    compileSdk = 37

    defaultConfig {
        minSdk = 23
    }
}
