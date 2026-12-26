from pathlib import Path

root = Path(".")
h5 = root / "sparkbox-core/src/h5.rs"
client = root / "sparkbox-core/src/client.rs"
ffi = root / "sparkbox-ffi/src/lib.rs"
header = root / "bindings/sparkbox_core.h"

source = h5.read_text()
if "pub(crate) async fn streams_fast_impl" not in source:
    anchor = "    /// Resolve playable streams for"
    fast_impl = """    /// Resolve only the Original variant and inline captions for first playback.
    /// External captions and dub variants are deliberately left to streams_impl.
    pub(crate) async fn streams_fast_impl(
        &self,
        d: &crate::models::Detail,
        se: i64,
        ep: i64,
        is_series: bool,
    ) -> Result<StreamsResult> {
        *self.last_note.lock().unwrap() = String::new();
        let mut subtitles: Vec<SubtitleLink> = Vec::new();
        let mut cap_keys: Vec<(String, String)> = Vec::new();
        let attempts: &[(i64, i64)] = if is_series {
            &[(se, ep)]
        } else {
            &[(0, 0), (1, 1)]
        };
        let mut links: Vec<StreamLink> = Vec::new();
        for (season, episode) in attempts {
            links = self
                .play_once(
                    d,
                    "Original",
                    &d.id,
                    &d.detail_path,
                    *season,
                    *episode,
                    &mut subtitles,
                    &mut cap_keys,
                )
                .await;
            if !links.is_empty() {
                break;
            }
        }
        if links.is_empty() {
            let mut message = format!("No Original stream (se={se} ep={ep})");
            if d.detail_path.is_empty() {
                message.push_str(&format!(" | no detailPath, {}", d.note));
            }
            let note = self.last_note.lock().unwrap().clone();
            if !note.is_empty() {
                message.push_str(&format!(" | {note}"));
            }
            return Err(CoreError::Api(message));
        }
        links.sort_by(|a, b| b.quality.cmp(&a.quality));
        Ok(StreamsResult { links, subtitles })
    }

"""
    if anchor not in source:
        raise SystemExit("SparkBoxCore h5 streams anchor changed; refusing unsafe fast-stream patch.")
    source = source.replace(anchor, fast_impl + anchor, 1)
    h5.write_text(source)

source = client.read_text()
if "pub async fn streams_fast(" not in source:
    anchor = "    pub async fn streams(\n"
    method = """    /// Fast first-play request: Original links and inline captions only.
    pub async fn streams_fast(
        &self,
        d: &Detail,
        se: i64,
        ep: i64,
        is_series: bool,
    ) -> Result<StreamsResult> {
        self.streams_fast_impl(d, se, ep, is_series).await
    }

"""
    if anchor not in source:
        raise SystemExit("SparkBoxCore client streams method changed; refusing unsafe fast-stream patch.")
    source = source.replace(anchor, method + anchor, 1)
    client.write_text(source)

source = ffi.read_text()
if 'pub extern "C" fn sparkbox_streams_fast(' not in source:
    anchor = "/// " + chr(96) + "subjectType" + chr(96) + " →"
    method = """/// Fast first-play stream resolution: Original variant and inline captions only.
#[no_mangle]
pub extern "C" fn sparkbox_streams_fast(
    detail_json: *const c_char,
    se: c_int,
    ep: c_int,
    is_series: c_int,
) -> *mut c_char {
    guard(|| {
        let detail: sparkbox_core::Detail =
            match arg_json(detail_json, "Detail") {
                Ok(value) => value,
                Err(error) => return err(&error),
            };
        match rt().block_on(client().streams_fast(
            &detail,
            se as i64,
            ep as i64,
            is_series != 0,
        )) {
            Ok(result) => ok(&result),
            Err(error) => err(&error),
        }
    })
}

"""
    if anchor not in source:
        raise SystemExit("SparkBoxCore FFI type-label anchor changed; refusing unsafe fast-stream patch.")
    source = source.replace(anchor, method + anchor, 1)
    ffi.write_text(source)

if header.exists():
    source = header.read_text()
    if "sparkbox_streams_fast(" not in source:
        anchor = "char *sparkbox_streams(const char *detail_json, int se, int ep, int is_series);\n"
        declaration = anchor + "char *sparkbox_streams_fast(const char *detail_json, int se, int ep, int is_series);\n"
        if anchor not in source:
            raise SystemExit("SparkBoxCore C header streams declaration changed; refusing unsafe fast-stream patch.")
        header.write_text(source.replace(anchor, declaration, 1))

print("SparkBoxCore Original-first fast playback endpoint is ready.")
