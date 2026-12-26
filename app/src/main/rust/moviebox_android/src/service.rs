use crate::models::BrowseMetrics;
pub fn extract_browse_metrics(value: &serde_json::Value) -> BrowseMetrics {
    let number = |keys: &[&str]| keys.iter().find_map(|k| value.get(*k).and_then(|v| v.as_f64()).or_else(|| value.get(*k).and_then(|v| v.as_str()).and_then(|s| s.parse().ok())));
    BrowseMetrics {
        trending: number(&["trending","trend","trendScore"]),
        rating: number(&["rating","imdbRatingValue"]),
        recent_rating: number(&["recentRating","recent_rating"]),
        popularity: number(&["popularity","viewCount","views"])
    }
}
pub fn subtitle_extension_from_url(url: &str) -> &'static str {
    let path = url.split('?').next().unwrap_or(url);
    match std::path::Path::new(path).extension().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase().as_str() {
        "vtt" => "vtt", "ass" => "ass", "ssa" => "ssa", _ => "srt"
    }
}
pub fn resolve_download_dir() -> std::path::PathBuf {
    std::env::temp_dir().join("flixora-downloads")
}
