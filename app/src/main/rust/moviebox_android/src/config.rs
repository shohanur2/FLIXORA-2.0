use std::path::PathBuf;
pub fn cache_dir() -> PathBuf {
    let path = std::env::temp_dir().join("flixora-moviebox-cache");
    let _ = std::fs::create_dir_all(&path);
    path
}
pub fn is_test_environment() -> bool {
    cfg!(test) || std::env::var_os("FLIXORA_TEST_MODE").is_some()
}
