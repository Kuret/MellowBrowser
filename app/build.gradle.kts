import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use(::load)
}

android {
    namespace = "app.mellowbrowser.android"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.mellowbrowser.android"
        minSdk = 26
        targetSdk = 37
        versionName = releaseVersion.getProperty("versionName")
        versionCode = releaseVersion.getProperty("versionCode").toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        debug {
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-dev"
        }
        release {
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("smoke") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".smoke"
            signingConfig = signingConfigs.getByName("debug")
            ndk { abiFilters.clear(); abiFilters += "x86_64" }
        }
    }
    // Compress Gecko for direct APK distribution. Android extracts it at install time.
    packaging { jniLibs.useLegacyPackaging = true }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        managedDevices.localDevices.create("phone") {
            device = "Pixel 6"
            apiLevel = 35
            systemImageSource = "aosp-atd"
            testedAbi = "x86_64"
        }
    }
}

configurations.configureEach {
    // GeckoView supplies the native Glean library.
    exclude(group = "org.mozilla.telemetry", module = "glean-native")
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("org.mozilla.geckoview:geckoview-omni:162.0.20261218144139")
    implementation("org.mozilla.appservices:init_rust_components:162.0")
    implementation("org.mozilla.appservices:fxaclient:162.0")
    implementation("org.mozilla.appservices:viaduct:162.0")
    implementation("org.mozilla.appservices:places:162.0")
    implementation("org.mozilla.appservices:tabs:162.0")
    implementation("org.mozilla.appservices:syncmanager:162.0")
    implementation("org.mozilla.components:lib-fetch-httpurlconnection:162.0.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
