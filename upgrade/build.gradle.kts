plugins {
    id("com.android.application")
}

val published = providers.gradleProperty("publishedUpgrade").orNull == "true"

android {
    namespace = "app.mellowbrowser.upgrade"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 35
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["published"] = published.toString()
    }
    androidResources.noCompress += "apk"
    sourceSets["androidTest"].kotlin.srcDir(rootProject.file("test-fixtures"))
    sourceSets["androidTest"].assets.srcDir(providers.gradleProperty("upgradeApks").get())
    testOptions.managedDevices.localDevices.create("fold") {
        device = "Pixel 9 Pro Fold"
        apiLevel = 37
        systemImageSource = "google"
        testedAbi = "x86_64"
    }
    testOptions.managedDevices.localDevices.create("phone") {
        device = "Pixel 6"
        apiLevel = 35
        systemImageSource = if (published || providers.gradleProperty("fullPhone").isPresent) "google" else "aosp-atd"
        testedAbi = "x86_64"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
}
