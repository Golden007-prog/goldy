// Compiles the Android bridge or Rust NativeActivity through the NDK's ABI-specific clang.
val appOnly = project.name == "rustApp"
val native = tasks.register<Exec>("compileGoldyRust") {
    val cargo = rootProject.file("rust/crates")
    inputs.files(rootProject.file("Cargo.lock"), rootProject.file("Cargo.toml"),
        rootProject.file("release.xcconfig"), rootProject.file("rust/public/supabase-key.txt"), rootProject.file("tools/build_goldy_rust.py"),
        rootProject.fileTree(cargo) { include("**/*.rs", "**/*.toml", "**/*.tsv", "**/*.json", "**/*.txt") })
    if (appOnly) inputs.dir(rootProject.file("androidApp/src/main/assets/speaker"))
    outputs.dir(layout.buildDirectory.dir("rust-jni"))
    workingDir(rootProject.rootDir)
    val python = if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
    commandLine(python, "-B", "tools/build_goldy_rust.py")
    if (appOnly) args("--app", "--abi", "arm64-v8a", "--abi", "x86_64")
    if (gradle.startParameter.isOffline) args("--offline")
}
tasks.named("preBuild") { dependsOn(native) }
