plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// A bare test app for the SDK (no AndroidX), used to check it end to end on an emulator.
// Endpoint and key come from Gradle properties: -PwxEndpoint=http://10.0.2.2:3999/api/app/collect -PwxKey=wxa_…
android {
    namespace = "com.weblytix.sample"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.weblytix.sample"
        minSdk = 21
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "WX_ENDPOINT", "\"${project.findProperty("wxEndpoint") ?: "https://weblytix.in/api/app/collect"}\"")
        buildConfigField("String", "WX_KEY", "\"${project.findProperty("wxKey") ?: "wxa_replace_me_000"}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8) } }

dependencies { implementation(project(":weblytix")) }
