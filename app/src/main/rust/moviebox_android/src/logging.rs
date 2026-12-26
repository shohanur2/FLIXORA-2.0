use std::path::Path;
pub fn sanitize_url(raw: &str) -> String {
    match url::Url::parse(raw) {
        Ok(mut u) => { if u.query().is_some() { u.set_query(Some("[redacted]")); } u.set_fragment(None); u.to_string() }
        Err(_) => "[invalid-url]".to_string()
    }
}
pub fn sanitize_path(path: &Path) -> String { path.file_name().and_then(|n| n.to_str()).unwrap_or("[path]").to_string() }
