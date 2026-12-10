plugins {
    id("rikkahub.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "me.rerere.oauth"
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    // Resolve the standalone module against the same AndroidX baseline as the app.
    constraints {
        implementation("androidx.collection:collection:1.6.0")
        implementation("androidx.activity:activity:${libs.versions.activityCompose.get()}")
        implementation("androidx.navigationevent:navigationevent:1.1.2")
    }
    api(libs.okhttp)

    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)

    testImplementation(libs.junit)
}
