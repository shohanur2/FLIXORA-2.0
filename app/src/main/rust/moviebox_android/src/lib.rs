mod cache;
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
