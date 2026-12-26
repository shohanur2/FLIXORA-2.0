use serde::{Serialize, de::DeserializeOwned};
use std::path::Path;

pub fn get_typed_cache<T: DeserializeOwned + Serialize>(path: &Path, expiry_secs: u64) -> Option<T> {
    let meta = std::fs::metadata(path).ok()?;
    if meta.modified().ok()?.elapsed().ok()?.as_secs() > expiry_secs { return None; }
    let bytes = std::fs::read(path).ok()?;
    if bytes.starts_with(b"MBC1") { rmp_serde::from_slice(&bytes[4..]).ok() }
    else { serde_json::from_slice(&bytes).ok() }
}
pub fn set_typed_cache<T: Serialize + ?Sized>(path: &Path, _expiry_secs: u64, data: &T) {
    if let Some(parent) = path.parent() { let _ = std::fs::create_dir_all(parent); }
    let mut bytes = b"MBC1".to_vec();
    if rmp_serde::encode::write(&mut bytes, data).is_ok() {
        let tmp = path.with_extension("tmp");
        if std::fs::write(&tmp, bytes).is_ok() { let _ = std::fs::rename(tmp, path); }
    }
}
pub fn md5_hex_bytes(bytes: &[u8]) -> String {
    use md5::{Digest, Md5};
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let digest = Md5::digest(bytes);
    let mut out = String::with_capacity(32);
    for byte in digest {
        out.push(HEX[(byte >> 4) as usize] as char);
        out.push(HEX[(byte & 0x0f) as usize] as char);
    }
    out
}
