//! The JNI bridge: the transport used by the Android app and the JVM tests.
//!
//! The Kotlin side (`com.example.andromacs.core.parser.NativeOrgParser`)
//! declares the `external` functions matching the symbols below.
//!
//! The document is transferred as a **bincode blob** of the flat document
//! ([`crate::flat`]) — one call, one array, no per-node chatter. Kotlin
//! decodes it with `FlatDocumentCodec`.
//!
//! Every entry point catches panics: a Rust panic must never take the app
//! down (NFR-14 — the app falls back to the Kotlin parser).

use std::path::Path;

use jni::objects::{JByteArray, JClass, JObjectArray, JString};
use jni::sys::{jbyteArray, jstring};
use jni::JNIEnv;

use crate::cache;
use crate::flat::{self, FlatDocument};
use crate::model::ParseConfig;
use crate::reparse;

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParse`
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParse<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    content: JByteArray<'local>,
    path: JString<'local>,
    keywords: JObjectArray<'local>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let text = read_text(&mut env, &content)?;
        let path = read_string(&mut env, &path)?;
        let config = config_for(read_keywords(&mut env, &keywords)?);
        let document = crate::parse_bytes(&text, &path, &config);
        encode_blob(&FlatDocument::from_document(&document))
    }));
    finish(env, result)
}

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParseFile`
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParseFile<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    file_path: JString<'local>,
    document_path: JString<'local>,
    keywords: JObjectArray<'local>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let file_path = read_string(&mut env, &file_path)?;
        let document_path = read_string(&mut env, &document_path)?;
        let config = config_for(read_keywords(&mut env, &keywords)?);
        let content = std::fs::read_to_string(&file_path).map_err(|error| error.to_string())?;
        let document = crate::parse_bytes(&content, &document_path, &config);
        encode_blob(&FlatDocument::from_document(&document))
    }));
    finish(env, result)
}

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParseCached`
///
/// Checks the parse cache first (the hash is computed by the caller); on a
/// miss the document is parsed and stored (S-015 FR-5). The cache is
/// best-effort: a failed write never fails the call.
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeParseCached<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache_path: JString<'local>,
    content: JByteArray<'local>,
    content_hash: JString<'local>,
    document_path: JString<'local>,
    keywords: JObjectArray<'local>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let cache_path = read_string(&mut env, &cache_path)?;
        let text = read_text(&mut env, &content)?;
        let content_hash = read_string(&mut env, &content_hash)?;
        let document_path = read_string(&mut env, &document_path)?;
        let config = config_for(read_keywords(&mut env, &keywords)?);

        if let Some(entry) = cache::load(Path::new(&cache_path), &content_hash) {
            return encode_blob(&entry.document);
        }
        let document = crate::parse_bytes(&text, &document_path, &config);
        let flat = FlatDocument::from_document(&document);
        let _ = cache::store(Path::new(&cache_path), &content_hash, &flat);
        encode_blob(&flat)
    }));
    finish(env, result)
}

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeReparse`
///
/// Incrementally re-parses after `[first, last]` (inclusive, in the **new**
/// document) was replaced by `new_lines`; `source_lines` is the complete new
/// document (S-015 FR-4).
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeReparse<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    old_blob: JByteArray<'local>,
    first: i32,
    last: i32,
    new_lines: JObjectArray<'local>,
    source_lines: JObjectArray<'local>,
    document_path: JString<'local>,
    keywords: JObjectArray<'local>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let blob = env
            .convert_byte_array(&old_blob)
            .map_err(|error| error.to_string())?;
        let old = flat::decode(&blob).map_err(|error| error.to_string())?;
        let new_lines = read_keywords(&mut env, &new_lines)?;
        let source = read_keywords(&mut env, &source_lines)?;
        let document_path = read_string(&mut env, &document_path)?;
        let config = config_for(read_keywords(&mut env, &keywords)?);

        let new_lines_ref: Vec<&str> = new_lines.iter().map(String::as_str).collect();
        let source_ref: Vec<&str> = source.iter().map(String::as_str).collect();
        let document = reparse::reparse(
            &old.to_document(),
            first as i64,
            last as i64,
            &new_lines_ref,
            &source_ref,
            &config,
        );
        // The re-parsed document keeps the document path it was given.
        let mut flat = FlatDocument::from_document(&document);
        flat.path = document_path;
        encode_blob(&flat)
    }));
    finish(env, result)
}

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeSyntaxFacts`
///
/// The tables/lists/export-keyword facts of a document (T-084/T-085). A
/// separate call on purpose: the hot parse path stays scanner-only.
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeSyntaxFacts<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    content: JByteArray<'local>,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let text = read_text(&mut env, &content)?;
        let facts = crate::flat::FlatSyntaxFacts::of(&text);
        crate::flat::encode_facts(&facts).map_err(|error| error.to_string())
    }));
    finish(env, result)
}

/// `Java_com_example_andromacs_core_parser_NativeOrgParser_nativeVersion`
#[no_mangle]
pub extern "system" fn Java_com_example_andromacs_core_parser_NativeOrgParser_nativeVersion<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let version = crate::api::core_version();
    match env.new_string(version) {
        Ok(value) => value.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

// ---------------------------------------------------------------------------
// helpers
// ---------------------------------------------------------------------------

/// Turns a `Result<Vec<u8>, String>` into a Java byte array, throwing a
/// `RuntimeException` (or rethrowing a caught panic) on failure.
fn finish(mut env: JNIEnv<'_>, result: std::thread::Result<Result<Vec<u8>, String>>) -> jbyteArray {
    match result {
        Ok(Ok(bytes)) => match env.byte_array_from_slice(&bytes) {
            Ok(array) => array.into_raw(),
            Err(error) => {
                let _ = env.throw_new(
                    "java/lang/RuntimeException",
                    format!("cannot allocate the result array: {error}"),
                );
                std::ptr::null_mut()
            }
        },
        Ok(Err(error)) => {
            let _ = env.throw_new("java/lang/RuntimeException", error);
            std::ptr::null_mut()
        }
        Err(_) => {
            let _ = env.throw_new("java/lang/RuntimeException", "the Rust parser panicked");
            std::ptr::null_mut()
        }
    }
}

/// Reads a Java string.
fn read_string(env: &mut JNIEnv<'_>, value: &JString<'_>) -> Result<String, String> {
    env.get_string(value)
        .map_err(|error| error.to_string())
        .map(|text| text.into())
}

/// Reads a Java byte array as UTF-8 text (invalid bytes are replaced).
fn read_text(env: &mut JNIEnv<'_>, content: &JByteArray<'_>) -> Result<String, String> {
    let bytes = env
        .convert_byte_array(content)
        .map_err(|error| error.to_string())?;
    Ok(String::from_utf8_lossy(&bytes).to_string())
}

/// Reads a Java string array (TODO keywords or document lines).
fn read_keywords(env: &mut JNIEnv<'_>, array: &JObjectArray<'_>) -> Result<Vec<String>, String> {
    let mut values = Vec::new();
    let length = env
        .get_array_length(array)
        .map_err(|error| error.to_string())?;
    for index in 0..length {
        let element = env
            .get_object_array_element(array, index)
            .map_err(|error| error.to_string())?;
        let value: JString = element.into();
        values.push(read_string(env, &value)?);
    }
    Ok(values)
}

/// Builds the parser configuration from the keyword list.
fn config_for(keywords: Vec<String>) -> ParseConfig {
    if keywords.is_empty() {
        ParseConfig::default_config()
    } else {
        ParseConfig::new(keywords)
    }
}

/// Encodes a flat document into the wire blob.
fn encode_blob(flat: &FlatDocument) -> Result<Vec<u8>, String> {
    flat::encode(flat).map_err(|error| error.to_string())
}
