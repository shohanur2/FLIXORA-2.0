mod cache;
mod download;
mod config;
mod logging;
mod models;
mod net;
mod player;
mod proxy;
mod service;
mod providers;

use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use providers::Provider;
use providers::moviebox::client::MovieBoxClient;
use serde_json::json;
use std::sync::OnceLock;
use tokio::runtime::Runtime;

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static CLIENT: OnceLock<MovieBoxClient> = OnceLock::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| Runtime::new().expect("FLIXORA playback runtime"))
}
fn client() -> &'static MovieBoxClient {
    CLIENT.get_or_init(MovieBoxClient::new)
}
fn java_string(env: &mut JNIEnv<'_>, value: JString<'_>) -> String {
    env.get_string(&value).map(|s| s.into()).unwrap_or_default()
}
fn to_java(env: &mut JNIEnv<'_>, value: String) -> jstring {
    env.new_string(value).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}
fn error_json(message: impl AsRef<str>) -> String {
    json!({"ok":false,"error":message.as_ref()}).to_string()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_resolveStreams(
    mut env: JNIEnv<'_>, _object: JObject<'_>, subject_id: JString<'_>,
    season: i32, episode: i32, is_series: jni::sys::jboolean
) -> jstring {
    let id = java_string(&mut env, subject_id);
    if id.trim().is_empty() { return to_java(&mut env, error_json("Missing subject id")); }
    let result = runtime().block_on(async {
        let s = if is_series == 0 { 0 } else { season.max(0) as usize };
        let e = if is_series == 0 { 0 } else { episode.max(0) as usize };
        let releases = client().episode_streams(&id, s, e).await.map_err(|e| e.to_string())?;
        let mut links = Vec::new();
        for release in releases {
            let quality = release.quality.clone();
            let filename = release.filename.clone();
            let language = release.language.clone();
            let size = release.size_bytes;
            for mirror in release.mirrors {
                let headers = mirror.headers;
                let local_url = proxy::start_android_proxy(&mirror.resolver_url, &headers, None, None)
                    .await.map_err(|e| format!("Stream relay could not start: {e}"))?;
                let clean = mirror.resolver_url.split('?').next().unwrap_or(&mirror.resolver_url).to_ascii_lowercase();
                let kind = if clean.ends_with(".m3u8") { "hls" }
                    else if clean.ends_with(".mpd") { "dash" }
                    else if clean.ends_with(".mp4") { "mp4" } else { "file" };
                let header_object: serde_json::Map<String, serde_json::Value> =
                    headers.into_iter().map(|(k,v)| (k, serde_json::Value::String(v))).collect();
                links.push(json!({
                    "url": local_url, "downloadUrl": mirror.resolver_url, "label": mirror.label, "quality": quality,
                    "kind": kind, "filename": filename, "language": language,
                    "size": size, "headers": header_object, "source": "moviebox"
                }));
            }
        }
        if links.is_empty() { return Err("No playable stream was returned".to_string()); }
        Ok::<_,String>(json!({"ok":true,"data":{"links":links}}).to_string())
    });
    to_java(&mut env, result.unwrap_or_else(error_json))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_details(
    mut env: JNIEnv<'_>, _object: JObject<'_>, subject_id: JString<'_>
) -> jstring {
    let id = java_string(&mut env, subject_id);
    let result = runtime().block_on(async { client().get_details(&id).await.map_err(|e| e.to_string()) });
    let output = result.map(|data| json!({"ok":true,"data":data}).to_string()).unwrap_or_else(error_json);
    to_java(&mut env, output)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_captions(
    mut env: JNIEnv<'_>, _object: JObject<'_>, subject_id: JString<'_>, resource_id: JString<'_>
) -> jstring {
    let id = java_string(&mut env, subject_id);
    let rid = java_string(&mut env, resource_id);
    let result = runtime().block_on(async { client().get_ext_captions(&id, &rid).await.map_err(|e| e.to_string()) });
    let output = result.map(|data| json!({"ok":true,"data":data}).to_string()).unwrap_or_else(error_json);
    to_java(&mut env, output)
}

use std::collections::HashMap;
use std::path::Path;
use std::sync::{Arc, Mutex};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use reqwest::header::{HeaderMap, HeaderName, HeaderValue};

#[derive(Clone)]
struct NativeDownloadState { cancel: Arc<AtomicBool>, status: Arc<Mutex<serde_json::Value>> }
static DOWNLOADS: OnceLock<Mutex<HashMap<String, NativeDownloadState>>> = OnceLock::new();
static DOWNLOAD_ID: AtomicU64 = AtomicU64::new(1);
fn downloads() -> &'static Mutex<HashMap<String, NativeDownloadState>> { DOWNLOADS.get_or_init(|| Mutex::new(HashMap::new())) }

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_startDownload(mut env: JNIEnv<'_>, _object: JObject<'_>, url: JString<'_>, headers_json: JString<'_>, destination: JString<'_>) -> jstring {
    let url = java_string(&mut env, url); let headers_json = java_string(&mut env, headers_json); let destination = java_string(&mut env, destination);
    if url.trim().is_empty() || destination.trim().is_empty() { return to_java(&mut env, error_json("Missing download URL or destination")); }
    let parsed: serde_json::Value = match serde_json::from_str(&headers_json) { Ok(v) => v, Err(_) => return to_java(&mut env, error_json("Invalid download headers")) };
    let mut headers = HeaderMap::new();
    if let Some(map) = parsed.as_object() { for (key, value) in map { let Ok(name) = HeaderName::from_bytes(key.as_bytes()) else { continue }; let Some(value) = value.as_str() else { continue }; if let Ok(value) = HeaderValue::from_str(value) { headers.insert(name, value); } } }
    let id = format!("{}-{}", std::process::id(), DOWNLOAD_ID.fetch_add(1, Ordering::Relaxed));
    let cancel = Arc::new(AtomicBool::new(false));
    let status = Arc::new(Mutex::new(json!({"ok":true,"id":id,"status":"Queued","downloaded":0,"total":0,"speed":0,"error":""})));
    downloads().lock().unwrap_or_else(|e| e.into_inner()).insert(id.clone(), NativeDownloadState { cancel: cancel.clone(), status: status.clone() });
    let task_id = id.clone();
    std::thread::spawn(move || {
        if let Ok(mut value) = status.lock() { value["status"] = json!("Downloading"); }
        let progress_status = status.clone();
        let result = runtime().block_on(async move {
            let client = net::http_client_builder_base().default_headers(headers).build().map_err(|e| e.to_string())?;
            let result = download::download(&client, &url, Path::new(&destination), cancel, move |progress| {
                if let Ok(mut value) = progress_status.lock() { value["status"] = json!("Downloading"); value["downloaded"] = json!(progress.downloaded); value["total"] = json!(progress.total.unwrap_or(0)); value["speed"] = json!(progress.bytes_per_second.max(0.0) as u64); }
            }).await.map_err(|e| e.user_message())?;
            Ok::<_, String>(result)
        });
        if let Ok(mut value) = status.lock() { match result {
            Ok(download::DownloadOutcome::Completed { bytes }) => { value["status"] = json!("Completed"); value["downloaded"] = json!(bytes); value["total"] = json!(bytes); value["speed"] = json!(0); value["error"] = json!(""); }
            Ok(download::DownloadOutcome::Paused { bytes }) => { value["status"] = json!("Paused"); value["downloaded"] = json!(bytes); value["speed"] = json!(0); }
            Err(error) => { value["status"] = json!("Failed"); value["error"] = json!(error); value["speed"] = json!(0); }
        } }
    });
    to_java(&mut env, json!({"ok":true,"id":task_id}).to_string())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_downloadStatus(mut env: JNIEnv<'_>, _object: JObject<'_>, id: JString<'_>) -> jstring {
    let id = java_string(&mut env, id);
    let output = downloads().lock().unwrap_or_else(|e| e.into_inner()).get(&id).and_then(|task| task.status.lock().ok().map(|s| s.to_string())).unwrap_or_else(|| error_json("Download task not found"));
    to_java(&mut env, output)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_example_flixora20_data_MovieBoxTuiNative_cancelDownload(mut env: JNIEnv<'_>, _object: JObject<'_>, id: JString<'_>) -> jstring {
    let id = java_string(&mut env, id);
    let found = downloads().lock().unwrap_or_else(|e| e.into_inner()).get(&id).cloned();
    if let Some(task) = found { task.cancel.store(true, Ordering::Relaxed); to_java(&mut env, json!({"ok":true,"status":"Cancelling"}).to_string()) } else { to_java(&mut env, error_json("Download task not found")) }
}
