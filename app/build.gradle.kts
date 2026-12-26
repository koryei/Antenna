import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Optional stable signing key, kept outside git. Without it the debug key is used.
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.koryei.antenna"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.koryei.antenna"
        // 25 = Fire OS 6, the oldest version supported until the stick's version is confirmed.
        minSdk = 25
        targetSdk = 34
        versionCode = 4
        versionName = "0.3.1"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("sideload") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("sideload") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // `-Pscreens` takes pictures of every screen, on this computer and with invented content, instead
    // of running the ordinary tests. They are written to app/build/screens.
    val screens = providers.gradleProperty("screens").isPresent
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                if (screens) {
                    test.filter.includeTestsMatching("com.koryei.antenna.screens.*")
                    test.systemProperty("antenna.screens", layout.buildDirectory.dir("screens").get().asFile.path)
                    test.outputs.upToDateWhen { false }
                    test.maxHeapSize = "900m"
                    test.maxParallelForks = 2
                    // The app keeps things for the life of its process, so each walk through it gets its own.
                    test.setForkEvery(1)
                } else {
                    test.exclude("com/koryei/antenna/screens/**")
                }
            }
        }
    }
}

// A debug-signed release cannot be updated by a properly signed one, so it must not go out unnoticed.
if (keystoreProps.isEmpty()) {
    tasks.matching { it.name == "packageRelease" }.configureEach {
        doLast {
            logger.warn(
                "WARNING: this release APK is signed with this machine's debug key. It is for testing only. " +
                    "Do not publish it: add keystore.properties first (see README).",
            )
        }
    }
}

// The database's shape at every version, kept in git so upgrades can be tested.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // Only its QR writer is kept by the shrinker.
    implementation(libs.zxing.core)
    implementation(libs.core)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.roborazzi)
}
