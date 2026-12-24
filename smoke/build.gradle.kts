plugins {
    id("com.android.test")
}

android {
    namespace = "app.mellowbrowser.smoke"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    targetProjectPath = ":app"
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
        device = "Pixel 6"
        apiLevel = 35
        systemImageSource = "aosp-atd"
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
