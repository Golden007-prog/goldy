import java.util.Properties

plugins { id("com.android.application") }

val releaseMetadata = Properties().apply {
    rootProject.file("release.xcconfig").inputStream().use { load(it) }
}

// Independent NativeActivity for evaluating the Rust-only UI without replacing an installed Goldy.
android {
    namespace = "in.goldenskaraoke.goldy.rust"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "in.goldenskaraoke.goldy.rust"
        minSdk = 26
        targetSdk = 35
        versionCode = releaseMetadata.getProperty("CURRENT_PROJECT_VERSION").toInt()
        versionName = releaseMetadata.getProperty("MARKETING_VERSION")
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("rust-jni"))
    packaging { jniLibs.useLegacyPackaging = true }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}
apply(from = rootProject.file("rust/android.gradle.kts"))
