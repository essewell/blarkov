plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ./gradlew assembleDebug -PappSuffix=.yourname installs beside the real game as "Blarkov yourname", with its own save.
val appSuffix = (project.findProperty("appSuffix") as String?).orEmpty()
require(appSuffix.isEmpty() || Regex("\\.[A-Za-z][A-Za-z0-9_]*").matches(appSuffix)) { "appSuffix must look like .name" }

android {
    namespace = "com.blarkov.game"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.blarkov.game"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        applicationIdSuffix = appSuffix.ifEmpty { null }
        resValue("string", "app_name", if (appSuffix.isEmpty()) "Blarkov" else "Blarkov " + appSuffix.drop(1))

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Committed debug key so every CI build has the same signature and installs as an update.
    // shortcut: debug-only key checked into the repo, fine for a friends-only demo; use a secret release key before any public release.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // Same committed key as debug, so a release build installs over the published debug one and keeps the save.
            // shortcut: swap in a secret key before any public release; this one is in the repository.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        resValues = true
    }

    testOptions {
        unitTests.all { test ->
            // -Pblarkov.exportMap=true makes MapExportTest rewrite art/map/brackwater.json instead of comparing with it.
            if (project.hasProperty("blarkov.exportMap")) {
                test.systemProperty("blarkov.exportMap", "true")
                test.outputs.upToDateWhen { false }
            }
            // -Pblarkov.balance=true runs only BalanceReport (300 raids per kit; see docs/BALANCE.md). Tune it with blarkov.balance.raids / .threads / .seed.
            if (project.hasProperty("blarkov.balance")) {
                test.systemProperty("blarkov.balance", "true")
                for (k in listOf("raids", "threads", "seed")) project.findProperty("blarkov.balance.$k")?.let { test.systemProperty("blarkov.balance.$k", it.toString()) }
                test.outputs.upToDateWhen { false }
                test.filter.includeTestsMatching("*BalanceReport*")
                test.testLogging.showStandardStreams = true
            }
            // -Pblarkov.repro=<seed> replays one balance-report raid and prints where the player is every 30 seconds (see docs/BALANCE.md).
            project.findProperty("blarkov.repro")?.let {
                test.systemProperty("blarkov.repro", it.toString())
                test.outputs.upToDateWhen { false }
                test.filter.includeTestsMatching("*StuckRepro*")
                test.testLogging.showStandardStreams = true
            }
            // -Pblarkov.soundRender=<folder> renders the raid sound scenes to WAV files there (SoundRenderTest, docs/SOUND_ENGINE.md); needs ffmpeg on the PATH.
            project.findProperty("blarkov.soundRender")?.let {
                test.systemProperty("blarkov.soundRender", it.toString())
                test.outputs.upToDateWhen { false }
                test.filter.includeTestsMatching("*SoundRenderTest*")
            }
            test.systemProperty("blarkov.repoRoot", rootProject.projectDir.absolutePath)
        }
    }

}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.activity:activity-compose:1.10.1")

    // Compose BOM
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
