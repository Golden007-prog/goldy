import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

// Public OAuth audience only. The client secret belongs in Supabase Auth.
val googleWebClientId = providers.environmentVariable("GCP_WEB_CLIENT_ID")
    .map { it.trim() }.orNull?.takeIf { it.isNotEmpty() }
    ?: "364332895487-c49hj2i7mmfitkdm4at3tgcpd4jv2kia.apps.googleusercontent.com"
require(googleWebClientId.matches(Regex("""[0-9]+-[a-zA-Z0-9_-]+[.]apps[.]googleusercontent[.]com"""))) {
    "GCP_WEB_CLIENT_ID must be a public Google web application ID."
}

val releaseVersion = Properties().apply {
    rootProject.file("release.xcconfig").inputStream().use { load(it) }
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "in.goldenskaraoke.sankalp"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("rust-jni"))
    // The optional hardware check uses synthetic fixtures supplied only to the instrumented test APK.
    // Android instrumentation inherits the signing identity of its subject. Keep the
    // workstation's release tests, but never ask an unprivileged runner for that identity.
    testBuildType = if (keystorePropsFile.isFile && !providers.gradleProperty("goldyCloud").isPresent)
        "release" else "debug"
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.layout.buildDirectory.dir("speaker-fixtures"))

    defaultConfig {
        applicationId = "in.goldenskaraoke.sankalp"
        minSdk = 26
        testInstrumentationRunner = "in.goldenskaraoke.sankalp.SpeakerCheck"
        targetSdk = 35
        versionCode = releaseVersion.getProperty("CURRENT_PROJECT_VERSION").toInt()
        versionName = releaseVersion.getProperty("MARKETING_VERSION")

        buildConfigField(
            "String",
            "GCP_WEB_CLIENT_ID",
            "\"$googleWebClientId\""
        )
    }

    signingConfigs {
        create("release") {
            val sf = keystoreProps.getProperty("storeFile")
            if (sf != null && rootProject.file(sf).exists()) {
                storeFile = rootProject.file(sf)
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            // AGP rejects incomplete signing configurations. Never substitute a debug key.
            signingConfig = signingConfigs.getByName("release")
        }
        // Browser OAuth works without registering a temporary Android signing identity.
        // Keep this test-only package completely separate from the public release.
        create("review") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".review"
            isDebuggable = false
            versionNameSuffix = "-review"
            matchingFallbacks += listOf("debug")
        }
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            // Only the protected job may sign this reviewed, unsigned input.
            signingConfig = null
        }
    }

    // The test app editor and its ACTION_SET_TEXT adapter exist only in debug builds.
    listOf("release", "preview", "review").forEach { variant ->
        sourceSets.getByName(variant).java.srcDir("src/production/kotlin")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JvmTarget.JVM_17.target
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val requireReleaseSigning = tasks.register("requireReleaseSigning") {
    doLast {
        val path = keystoreProps.getProperty("storeFile")
        check(!path.isNullOrBlank() && rootProject.file(path).isFile &&
                listOf("storePassword", "keyAlias", "keyPassword").all { !keystoreProps.getProperty(it).isNullOrBlank() }) {
            "Production signing is unavailable. Use :androidApp:assemblePreview for unsigned validation."
        }
    }
}

tasks.matching { it.name in setOf("assembleRelease", "packageRelease", "bundleRelease", "signReleaseBundle") }
    .configureEach { dependsOn(requireReleaseSigning) }

dependencies {
    implementation(project(":shared"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.ui)

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // Optional live preview and on-demand frame analysis only.
    implementation("androidx.camera:camera-core:1.4.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
    testImplementation("junit:junit:4.13.2")
}

apply(from = rootProject.file("rust/android.gradle.kts"))
