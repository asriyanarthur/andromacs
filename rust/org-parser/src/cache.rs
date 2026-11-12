//! The parse cache.
//!
//! The cache is a **derived** artefact: it may be deleted at any time and the
//! document is still correct (ADR-0004 — Room and the cache are not the source
//! of truth). The cache file holds the format version, the hash of the parsed
//! content and the flat document; a hash mismatch invalidates the entry.
//!
//! The hash is computed by the caller (the Kotlin side already fingerprints
//! every mirrored file with SHA-256), so the Rust core needs no crypto
//! dependency.

use std::fs;
use std::io;
use std::path::Path;

use serde::{Deserialize, Serialize};

use crate::flat::FlatDocument;

/// The version of the cache format; a mismatch invalidates old files.
///
/// Version 2 adds the `body` field to the flat headline (T-107): the flat
/// layout changed, so version-1 blobs must not be decoded with the new
/// decoder — the cache is derived data and is simply re-created (ADR-0004).
pub const CACHE_FORMAT_VERSION: u32 = 2;

/// The contents of a cache file.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CacheEntry {
    pub format_version: u32,
    /// The hex-encoded hash of the parsed content.
    pub content_hash: String,
    pub document: FlatDocument,
}

/// Loads a cache entry when it exists, is readable and matches the hash.
pub fn load(path: &Path, content_hash: &str) -> Option<CacheEntry> {
    let bytes = fs::read(path).ok()?;
    let (entry, _) =
        bincode::serde::decode_from_slice::<CacheEntry, _>(&bytes, crate::flat::config()).ok()?;
    if entry.format_version != CACHE_FORMAT_VERSION {
        return None;
    }
    if entry.content_hash != content_hash {
        return None;
    }
    Some(entry)
}

/// Writes a cache entry.
///
/// The file is written to a temporary path and renamed, so a crash never
/// leaves a half-written cache behind.
pub fn store(path: &Path, content_hash: &str, document: &FlatDocument) -> io::Result<()> {
    let entry = CacheEntry {
        format_version: CACHE_FORMAT_VERSION,
        content_hash: content_hash.to_string(),
        document: document.clone(),
    };
    let bytes = bincode::serde::encode_to_vec(&entry, crate::flat::config())
        .map_err(|error| io::Error::new(io::ErrorKind::InvalidData, error.to_string()))?;

    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let temporary = path.with_extension("tmp");
    fs::write(&temporary, &bytes)?;
    fs::rename(&temporary, path)
}
