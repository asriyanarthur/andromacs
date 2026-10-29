package com.example.andromacs.core.emacs

/** Minimal JSON AST used by the Emacs bridge codec (no external dependencies). */
sealed interface JsonValue {

    data class Obj(val fields: Map<String, JsonValue>) : JsonValue

    data class Arr(val items: List<JsonValue>) : JsonValue

    data class Str(val value: String) : JsonValue

    /** JSON-RPC v1 uses integer ids/codes; decimals are rejected by the parser. */
    data class Num(val value: Long) : JsonValue

    data class Bool(val value: Boolean) : JsonValue

    data object Null : JsonValue
}

fun jsonObject(vararg fields: Pair<String, JsonValue>): JsonValue.Obj =
    JsonValue.Obj(linkedMapOf(*fields))

fun jsonArray(vararg values: JsonValue): JsonValue.Arr =
    JsonValue.Arr(values.toList())

fun JsonValue.Obj.string(name: String): String? =
    (fields[name] as? JsonValue.Str)?.value

fun JsonValue.Obj.number(name: String): Long? =
    (fields[name] as? JsonValue.Num)?.value

fun JsonValue.Obj.boolean(name: String): Boolean? =
    (fields[name] as? JsonValue.Bool)?.value

fun JsonValue.Obj.obj(name: String): JsonValue.Obj? =
    fields[name] as? JsonValue.Obj

fun JsonValue.Obj.array(name: String): JsonValue.Arr? =
    fields[name] as? JsonValue.Arr
