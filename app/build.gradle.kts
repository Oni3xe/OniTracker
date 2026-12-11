import java.util.Properties

// Release signing: keystore.properties (untracked) or ONI_KEYSTORE_* env vars. Without either,
// the release build is simply left unsigned, so CI and contributors still build.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? = keystoreProps.getProperty(prop) ?: System.getenv(env)

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.room")
}

android {
    namespace = "com.oni3xe.opsync"
    compileSdk = 37

    defaultConfig {
        // The launcher is still signed with the box debug key and ChromeKit has no release pin yet, so release
        // builds must trust that key or theme/wallpaper sync fails closed. Set false once the launcher has a pinned release key.
        buildConfigField("boolean", "TRUST_BOX_SIGNED_LAUNCHER", "true")
        applicationId = "com.oni3xe.onitracker"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // src/test/assets links at the exported schemas so MigrationTestHelper can open them.
    testOptions {
        animationsDisabled = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty(
                "opsync.shots",
                System.getenv("OPSYNC_SHOTS") ?: layout.buildDirectory.file("screenshots").get().asFile.absolutePath,
            )
        }
    }

    signingConfigs {
        val storePath = signingValue("storeFile", "ONI_KEYSTORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "ONI_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "ONI_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "ONI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

room {
    // Exported schemas are committed so future CalDAV migrations can be tested against them.
    schemaDirectory("$projectDir/schemas")
}

// Native screenshots need a fresh Robolectric sandbox. A previous class in the same
// JVM has already opened the android-all jar, and the native loader then throws.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    forkEvery = 1
}

dependencies {
    implementation(project(":chromekit"))
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.room:room-testing:2.8.5")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
