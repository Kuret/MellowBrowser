plugins {
    id("com.android.test")
}

android {
    namespace = "app.mellowbrowser.smoke"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    targetProjectPath = ":app"
    sourceSets["main"].kotlin.srcDir(rootProject.file("test-fixtures"))
    experimentalProperties["android.experimental.self-instrumenting"] = true
    defaultConfig {
        minSdk = 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        create("smoke") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    testOptions.managedDevices.localDevices.create("phone") {
        apiLevel = providers.gradleProperty("testPhoneApi").orNull?.toInt() ?: 35
        device = if (apiLevel < 30) "Pixel 2" else "Pixel 6"
        systemImageSource = if (apiLevel == 35) "aosp-atd" else "google"
        require64Bit = true
        testedAbi = "x86_64"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.beforeVariants { variant -> variant.enable = variant.buildType == "smoke" }

dependencies {
    implementation("androidx.test:runner:1.7.0")
    implementation("androidx.test.ext:junit:1.3.0")
    implementation("androidx.test.uiautomator:uiautomator:2.4.1")
}
