package com.example.andromacs.core.parser

/**
 * The decoder of the flat document blob produced by the Rust core.
 *
 * The format is `bincode` with the standard configuration — fixed-width
 * little-endian integers, no field names:
 *
 * ```text
 * document  := path:String lines:u32 headlines:Vec<headline> blocks:Vec<block>
 * headline  := level:u8 title:String todoKeyword:Option<String> priority:Option<String>
 *              tags:Vec<String> scheduled:Option<String> deadline:Option<String>
 *              closed:Option<String> properties:Vec<(String,String)>
 *              startLine:u32 endLine:u32 parent:i32 body:String
 * block     := kind:String startLine:u32 endLine:u32
 * ```
 *
 * `String` is a `u64` length in bytes followed by the UTF-8 bytes, `Vec` is a
 * `u64` length followed by the items, `Option` is a `u8` tag (`0` — none,
 * `1` — some) followed by the value.
 *
 * The decoder is intentionally dependency-free: `:core:parser` stays a pure
 * JVM module (ADR-0009).
 */
internal object FlatDocumentCodec {

    /** Decodes the blob into the flat model. */
    fun decode(bytes: ByteArray): FlatDocument {
        val reader = BinaryReader(bytes)
        val path = reader.readString()
        val lines = reader.readUInt32()
        val headlineCount = reader.readUInt64()
        val headlines = ArrayList<FlatHeadline>(headlineCount.toInt())
        repeat(headlineCount.toInt()) {
            headlines.add(
                FlatHeadline(
                    level = reader.readUInt8(),
                    title = reader.readString(),
                    todoKeyword = reader.readOptionalString(),
                    priority = reader.readOptionalString(),
                    tags = reader.readStringList(),
                    scheduled = reader.readOptionalString(),
                    deadline = reader.readOptionalString(),
                    closed = reader.readOptionalString(),
                    properties = reader.readPropertyList(),
                    startLine = reader.readUInt32(),
                    endLine = reader.readUInt32(),
                    parent = reader.readInt32(),
                    body = reader.readString(),
                ),
            )
        }
        val blockCount = reader.readUInt64()
        val blocks = ArrayList<FlatBlock>(blockCount.toInt())
        repeat(blockCount.toInt()) {
            blocks.add(
                FlatBlock(
                    kind = reader.readString(),
                    startLine = reader.readUInt32(),
                    endLine = reader.readUInt32(),
                ),
            )
        }
        return FlatDocument(path = path, lines = lines, headlines = headlines, blocks = blocks)
    }

    /** Decodes the syntax-facts blob (T-084/T-085). */
    internal fun decodeSyntaxFacts(bytes: ByteArray): OrgSyntaxFacts {
        val reader = BinaryReader(bytes)
        val tableCount = reader.readUInt64()
        val tables = ArrayList<IntRange>(tableCount.toInt())
        repeat(tableCount.toInt()) {
            val start = reader.readUInt32()
            val end = reader.readUInt32()
            tables.add(start until end)
        }
        val listCount = reader.readUInt64()
        val lists = ArrayList<IntRange>(listCount.toInt())
        repeat(listCount.toInt()) {
            val start = reader.readUInt32()
            val end = reader.readUInt32()
            lists.add(start until end)
        }
        val directiveCount = reader.readUInt64()
        val directives = ArrayList<OrgSyntaxFacts.OrgDirective>(directiveCount.toInt())
        repeat(directiveCount.toInt()) {
            directives.add(
                OrgSyntaxFacts.OrgDirective(
                    name = reader.readString(),
                    value = reader.readString(),
                    startLine = reader.readUInt32(),
                ),
            )
        }
        return OrgSyntaxFacts(tables = tables, lists = lists, directives = directives)
    }

    /** A headline of the flat model. */
    internal data class FlatHeadline(
        val level: Int,
        val title: String,
        val todoKeyword: String?,
        val priority: String?,
        val tags: List<String>,
        val scheduled: String?,
        val deadline: String?,
        val closed: String?,
        val properties: List<Pair<String, String>>,
        val startLine: Int,
        val endLine: Int,
        val parent: Int,
        val body: String,
    )

    /** An opaque block of the flat model. */
    internal data class FlatBlock(
        val kind: String,
        val startLine: Int,
        val endLine: Int,
    )

    /** A whole document of the flat model. */
    internal data class FlatDocument(
        val path: String,
        val lines: Int,
        val headlines: List<FlatHeadline>,
        val blocks: List<FlatBlock>,
    )

    /** A little-endian reader over the blob. */
    private class BinaryReader(private val bytes: ByteArray) {
        private var position: Int = 0

        fun readUInt8(): Int {
            require(bytes.size - position >= 1) { "the document blob ended unexpectedly" }
            return bytes[position++].toInt() and 0xFF
        }

        fun readUInt32(): Int {
            require(bytes.size - position >= 4) { "the document blob ended unexpectedly" }
            val value = (bytes[position].toInt() and 0xFF) or
                ((bytes[position + 1].toInt() and 0xFF) shl 8) or
                ((bytes[position + 2].toInt() and 0xFF) shl 16) or
                ((bytes[position + 3].toInt() and 0xFF) shl 24)
            position += 4
            return value
        }

        fun readInt32(): Int = readUInt32()

        fun readUInt64(): Long {
            require(bytes.size - position >= 8) { "the document blob ended unexpectedly" }
            var value = 0L
            for (index in 0 until 8) {
                value = value or ((bytes[position + index].toLong() and 0xFF) shl (8 * index))
            }
            position += 8
            return value
        }

        fun readString(): String {
            val length = readUInt64()
            require(length <= Int.MAX_VALUE && position + length <= bytes.size) {
                "the document blob declares an impossible string length"
            }
            val text = String(bytes, position, length.toInt(), Charsets.UTF_8)
            position += length.toInt()
            return text
        }

        fun readOptionalString(): String? = when (val tag = readUInt8()) {
            0 -> null
            1 -> readString()
            else -> throw IllegalArgumentException("unknown option tag: $tag")
        }

        fun readStringList(): List<String> {
            val count = readUInt64()
            require(count <= Int.MAX_VALUE) { "the document blob declares an impossible list" }
            val values = ArrayList<String>(count.toInt())
            repeat(count.toInt()) { values.add(readString()) }
            return values
        }

        fun readPropertyList(): List<Pair<String, String>> {
            val count = readUInt64()
            require(count <= Int.MAX_VALUE) { "the document blob declares an impossible list" }
            val values = ArrayList<Pair<String, String>>(count.toInt())
            repeat(count.toInt()) {
                val key = readString()
                val value = readString()
                values.add(key to value)
            }
            return values
        }
    }
}
