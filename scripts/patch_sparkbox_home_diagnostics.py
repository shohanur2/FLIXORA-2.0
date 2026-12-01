from pathlib import Path

path = Path("sparkbox-core/src/client.rs")
source = path.read_text()

old = """        let server_sections = match self.home_mobile().await {
            Ok(s) => s,
            Err(_) => match self.home_h5().await {
                Ok(s) => s,
                Err(_) => return Err(CoreError::Api("home feed unavailable".into())),
            },
        };"""

new = """        let server_sections = match self.home_mobile().await {
            Ok(s) => s,
            Err(mobile_error) => match self.home_h5().await {
                Ok(s) => s,
                Err(h5_error) => {
                    return Err(CoreError::Api(format!(
                        "Home API diagnostics | mobile: {mobile_error} | H5 fallback: {h5_error}"
                    )));
                }
            },
        };"""

if old not in source:
    raise SystemExit("Expected SparkBoxCore home() implementation was not found; refusing to build without diagnostics.")

path.write_text(source.replace(old, new, 1))
print("Patched home() to preserve mobile and H5 fallback errors.")
