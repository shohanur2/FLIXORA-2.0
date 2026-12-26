use std::process::Command;
pub fn is_dash_url(url: &str) -> bool { url.split('?').next().unwrap_or(url).to_ascii_lowercase().ends_with(".mpd") }
pub fn configure_detached_process(_cmd: &mut Command) {}
