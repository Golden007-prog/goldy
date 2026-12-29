import java.security.MessageDigest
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
    // Separate test package. The offline preview cannot access the network.
    buildTypes {
        create("connected") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".connected"
            versionNameSuffix = "-review"
            isDebuggable = false
        }
    }
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("rust-jni"))
    packaging { jniLibs.useLegacyPackaging = true }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}
apply(from = rootProject.file("rust/android.gradle.kts"))

// Only the native CPU runtime is packaged. No Java recorder, model downloader or provider SDK.
val voiceRuntime by configurations.creating {
    isTransitive = false
}
dependencies {
    add(voiceRuntime.name, "com.microsoft.onnxruntime:onnxruntime-android:1.23.2@aar")
}
val prepareVoiceRuntime = tasks.register<Sync>("prepareVoiceRuntime") {
    val runtime = voiceRuntime.elements.map { it.single().asFile }
    inputs.file(runtime)
    doFirst {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(runtime.get().readBytes()).joinToString("") { "%02x".format(it) }
        check(hash == "82048d1f462218adae4ba76477089ab0ba76093d84f733540066db1a8ba6b827") {
            "Unexpected ONNX Runtime artifact."
        }
    }
    from(runtime.map { zipTree(it) }) {
        include("jni/arm64-v8a/libonnxruntime.so", "jni/x86_64/libonnxruntime.so")
        eachFile { path = path.removePrefix("jni/") }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("onnx-jni"))
}
android.sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("onnx-jni"))
tasks.named("preBuild") { dependsOn(prepareVoiceRuntime) }
