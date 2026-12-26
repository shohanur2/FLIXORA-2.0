pub mod models;
pub mod moviebox;
use std::future::Future;
use models::{CatalogItem, MediaDetails, ProviderError, ProviderKind, Release};
pub trait Provider: Send + Sync {
    fn id(&self) -> ProviderKind;
    fn search<'a>(&'a self, query: &'a str, page: usize) -> impl Future<Output=Result<Vec<CatalogItem>,ProviderError>> + Send + 'a;
    fn details<'a>(&'a self, id: &'a str) -> impl Future<Output=Result<MediaDetails,ProviderError>> + Send + 'a;
    fn episode_streams<'a>(&'a self, _id: &'a str, _season: usize, _episode: usize) -> impl Future<Output=Result<Vec<Release>,ProviderError>> + Send + 'a {
        async { Err(ProviderError::Unavailable("episode streams unsupported".into())) }
    }
}
