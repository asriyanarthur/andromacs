//! The JNI bridge: the transport used by the Android app and the JVM tests.
//!
//! The Kotlin side (`com.example.andromacs.core.parser.NativeOrgParser`)
//! declares three `external` functions; the names below are the JNI symbols
//! for them.
//!
//! The document is transferred as a **bincode blob** of the flat document
//! ([`crate::flat`]) — one call, one array, no per-node chatter. Kotlin
//! decodes it with `FlatDocumentCodec`.
//!
//! Every entry point catches panics: a Rust panic must never take the app
//! down (NFR-14 — the app falls back to the Kotlin parser).

use jni::objects::{JByteArray, JClass, JObjectArray, JString};
use jni::sys::{jbyteArray, jstring};
use jni::JNIEnv;

use crate::flat::{self, FlatDocument};
use crate::model::ParseConfig;

/// The class the JNI symbols belong to.
const CLASS: &str = "com/example/andromacs/core/parser/NativeOrgParser";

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
        let bytes = env
            .convert_byte_array(&content)
            .map_err(|error| error.to_string())?;
        let text = String::from_utf8_lossy(&bytes).to_string();
        let path: String = env
            .get_string(&path)
            .map_err(|error| error.to_string())?
            .into();
        let keywords = read_keywords(&mut env, &keywords)?;
        let config = config_for(keywords);
        let document = crate::parse_bytes(&text, &path, &config);
        let flat = FlatDocument::from_document(&document);
        flat::encode(&flat).map_err(|error| error.to_string())
    }));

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
        let file_path: String = env
            .get_string(&file_path)
            .map_err(|error| error.to_string())?
            .into();
        let document_path: String = env
            .get_string(&document_path)
            .map_err(|error| error.to_string())?
            .into();
        let keywords = read_keywords(&mut env, &keywords)?;
        let config = config_for(keywords);
        let content = std::fs::read_to_string(&file_path).map_err(|error| error.to_string())?;
        let document = crate::parse_bytes(&content, &document_path, &config);
        let flat = FlatDocument::from_document(&document);
        flat::encode(&flat).map_err(|error| error.to_string())
    }));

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

/// Reads the TODO keyword list from a Java string array.
fn read_keywords(env: &mut JNIEnv<'_>, array: &JObjectArray<'_>) -> Result<Vec<String>, String> {
    let mut keywords = Vec::new();
    let length = env
        .get_array_length(array)
        .map_err(|error| error.to_string())?;
    for index in 0..length {
        let element = env
            .get_object_array_element(array, index)
            .map_err(|error| error.to_string())?;
        let value: JString = element.into();
        let text: String = env
            .get_string(&value)
            .map_err(|error| error.to_string())?
            .into();
        keywords.push(text);
    }
    Ok(keywords)
}

/// Builds the parser configuration from the keyword list.
fn config_for(keywords: Vec<String>) -> ParseConfig {
    if keywords.is_empty() {
        ParseConfig::default_config()
    } else {
        ParseConfig::new(keywords)
    }
}

/// The JNI class name — used by the Kotlin side to load the library.
pub const KOTLIN_CLASS: &str = CLASS;
