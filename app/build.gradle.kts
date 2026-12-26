import java.nio.file.FileSystems
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties
import java.util.zip.ZipFile
import org.gradle.api.artifacts.type.ArtifactTypeDefinition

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
    sourceSets["androidTest"].kotlin.srcDir(rootProject.file("test-fixtures"))
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
        managedDevices.localDevices.create("fold") {
            device = "Pixel 9 Pro Fold"
            apiLevel = 37
            systemImageSource = "google"
            testedAbi = "x86_64"
        }
        managedDevices.localDevices.create("tablet") {
            device = "Pixel Tablet"
            apiLevel = 35
            systemImageSource = "aosp-atd"
            testedAbi = "x86_64"
        }
        managedDevices.localDevices.create("phone") {
            apiLevel = providers.gradleProperty("testPhoneApi").orNull?.toInt() ?: 35
            device = if (apiLevel < 30) "Pixel 2" else "Pixel 6"
            systemImageSource = if (apiLevel != 35 || providers.gradleProperty("fullPhone").isPresent) "google" else "aosp-atd"
            require64Bit = true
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
    implementation("androidx.window:window:1.5.1")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("com.google.zxing:core:3.6.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("androidx.work:work-runtime:2.12.0")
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
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.window:window-testing:1.5.1")
    androidTestImplementation("androidx.work:work-testing:2.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

// GeckoView 162 clears cookies only in the non-private store unless the pattern specifies
// privateBrowsingId. Keep the patched source and its MPL header in the APK. Remove this
// addition once https://bugzilla.mozilla.org/show_bug.cgi?id=2103688 is fixed upstream.
abstract class GeckoSessionCleanup : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val gecko: ConfigurableFileCollection
    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun packageGecko() {
        val omni = output.file("omni.ja").get().asFile
        ZipFile(gecko.singleFile).use { aar ->
            aar.getInputStream(aar.getEntry("assets/omni.ja")).use { source ->
                omni.outputStream().use { source.copyTo(it) }
            }
        }
        FileSystems.newFileSystem(omni.toPath()).use { archive ->
            val module = archive.getPath("modules/GeckoViewStorageController.sys.mjs")
            val source = Files.readString(module)
            val digest = MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
            check(HexFormat.of().formatHex(digest) == "d3aa72b7c9e80ecf7b5bfc5d0b42c6488e326f881100a6fda6f9be4a12cd3811") {
                "GeckoView storage changed. Review Mozilla bug 2103688 and run " +
                    "TemporaryContainerTest.openingGlancePrivatelyClearsOnlyThePreviewContext."
            }
            val clear = """
                |    Services.qms.clearStoragesForOriginAttributesPattern(
                |      JSON.stringify(pattern)
                |    );
            """.trimMargin()
            check(source.indexOf(clear) >= 0 && source.indexOf(clear) == source.lastIndexOf(clear))
            val extra = """
                |    // Mellow Browser: clear only this context's private cookies (Mozilla bug 2103688).
                |    if (typeof aContextId === "string" && aContextId.length > 0) {
                |      Services.cookies.removeCookiesWithOriginAttributes(
                |        JSON.stringify({ geckoViewSessionContextId: aContextId, privateBrowsingId: 1 })
                |      );
                |    }
            """.trimMargin()
            val timestamp = Files.getLastModifiedTime(module)
            Files.writeString(module, source.replaceFirst(clear, clear + "\n" + extra))
            Files.setLastModifiedTime(module, timestamp)
        }
    }
}

abstract class PackageNotices : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val archives: ConfigurableFileCollection
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val documents: ConfigurableFileCollection
    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copyNotices() {
        val root = output.get().asFile.resolve("licenses")
        root.deleteRecursively()
        root.mkdirs()
        documents.forEach { it.copyTo(root.resolve(it.name)) }
        for (aar in archives) {
            ZipFile(aar).use { zip ->
                for (suffix in listOf("txt", "json")) {
                    val entry = zip.getEntry("third_party_licenses.$suffix") ?: continue
                    val file = root.resolve("play-services/${aar.nameWithoutExtension}.$suffix")
                    file.parentFile.mkdirs()
                    zip.getInputStream(entry).use { input -> file.outputStream().use { input.copyTo(it) } }
                }
            }
        }
    }
}

androidComponents.onVariants { variant ->
    val geckoView = variant.runtimeConfiguration.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier && it.group == "org.mozilla.geckoview" && it.module == "geckoview-omni" }
        attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
    }.files
    val cleanup = tasks.register<GeckoSessionCleanup>("package${variant.name.replaceFirstChar(Char::uppercaseChar)}Gecko") {
        gecko.from(geckoView)
    }
    variant.sources.assets?.addGeneratedSourceDirectory(cleanup, GeckoSessionCleanup::output)

    val google = variant.runtimeConfiguration.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier && it.group == "com.google.android.gms" }
        attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
    }.files
    val notices = tasks.register<PackageNotices>("package${variant.name.replaceFirstChar(Char::uppercaseChar)}Notices") {
        archives.from(google)
        documents.from(rootProject.file("LICENSE"), rootProject.file("THIRD_PARTY_NOTICES.md"))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(notices, PackageNotices::output)
}
