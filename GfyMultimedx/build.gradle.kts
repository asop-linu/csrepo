version = 1

cloudstream {
    description = "Film, serial, dan anime dari gfymultimedx.online (butuh sesi login + Turnstile)"
    language = "id"
    authors = listOf("asop-linu")
    status = 1
    tvTypes = listOf("Movie", "TvSeries", "Anime")
    iconUrl = "https://www.google.com/s2/favicons?domain=https://gfymultimedx.online&sz=%size%"
    requiresResources = true
}

dependencies {
    // UI settings fragment (BottomSheetDialogFragment) — mengikuti pola
    // resmi recloudstream/TestPlugins
    implementation("com.google.android.material:material:1.12.0")
}

android {
    buildFeatures {
        // Memakai BuildConfig.LIBRARY_PACKAGE_NAME untuk lookup resource
        // (pola TestPlugins BlankFragment)
        buildConfig = true
    }
}
