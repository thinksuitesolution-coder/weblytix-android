plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    `maven-publish`
}

android {
    namespace = "com.weblytix.analytics"
    compileSdk = 35
    defaultConfig {
        minSdk = 21
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "SDK_VERSION", "\"1.0.0\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    publishing { singleVariant("release") { withSourcesJar() } }
}

kotlin {
    // Readable by apps still on Kotlin 1.8 / 1.9: old language level and an old stdlib dependency.
    coreLibrariesVersion = "1.9.0"
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_9)
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_9)
    }
}

dependencies {
    // Google Play install referrer: where the install came from (utm tags). Tiny, official, optional at runtime.
    implementation("com.android.installreferrer:installreferrer:2.2")
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                // JitPack coordinate: com.github.thinksuitesolution-coder:weblytix-android:<tag>
                groupId = "com.github.thinksuitesolution-coder"
                artifactId = "weblytix-android"
                version = "1.0.0"
            }
        }
    }
}
