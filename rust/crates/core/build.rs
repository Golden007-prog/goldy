fn main() {
    let metadata = "../../../release.xcconfig";
    println!("cargo:rerun-if-changed={metadata}");
    let config = std::fs::read_to_string(metadata).expect("missing release.xcconfig");
    let version = config
        .lines()
        .find_map(|line| line.strip_prefix("MARKETING_VERSION = "))
        .expect("missing marketing version");
    assert!(
        version.split('.').count() == 3 && version.split('.').all(|v| v.parse::<u32>().is_ok())
    );
    println!("cargo:rustc-env=GOLDY_MARKETING_VERSION={version}");
}
