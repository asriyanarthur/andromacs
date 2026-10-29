package com.example.andromacs.core.emacs

/** Typed result decoding for engine responses (T-043). */
object EmacsResultCodec {

    fun hello(result: JsonValue?): HelloResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return HelloResult(
            protocolVersion = obj.string("protocolVersion") ?: return null,
            engineVersion = obj.string("engineVersion") ?: return null,
        )
    }

    fun status(result: JsonValue?): StatusResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val available = obj.boolean("available") ?: return null
        val tasks = obj.array("tasks")?.items?.mapNotNull { (it as? JsonValue.Str)?.value }
            ?: emptyList()
        return StatusResult(
            available = available,
            busy = obj.boolean("busy") ?: false,
            tasks = tasks,
        )
    }

    fun fileIndex(result: JsonValue?): FileIndexResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return FileIndexResult(
            indexed = obj.number("indexed")?.toInt() ?: return null,
            elapsedMs = obj.number("elapsedMs"),
        )
    }

    fun ack(result: JsonValue?): AckResult? {
        val obj = result as? JsonValue.Obj ?: return AckResult()
        return AckResult(ok = obj.boolean("ok") ?: true)
    }

    fun outlineQuery(result: JsonValue?): OutlineQueryResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val items = obj.array("items")?.items ?: return null
        val decoded = items.mapNotNull { item ->
            val row = item as? JsonValue.Obj ?: return@mapNotNull null
            OutlineItem(
                startLine = row.number("startLine")?.toInt() ?: return@mapNotNull null,
                level = row.number("level")?.toInt() ?: return@mapNotNull null,
                title = row.string("title") ?: return@mapNotNull null,
            )
        }
        if (decoded.size != items.size) return null
        return OutlineQueryResult(decoded, truncated = obj.boolean("truncated") ?: false)
    }

    fun agendaBuild(result: JsonValue?): AgendaBuildResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val entries = obj.array("entries")?.items ?: return null
        val decoded = entries.mapNotNull { item ->
            val row = item as? JsonValue.Obj ?: return@mapNotNull null
            AgendaItem(
                path = row.string("path") ?: return@mapNotNull null,
                startLine = row.number("startLine")?.toInt() ?: return@mapNotNull null,
                title = row.string("title") ?: return@mapNotNull null,
                date = row.string("date"),
                todo = row.string("todo"),
            )
        }
        if (decoded.size != entries.size) return null
        return AgendaBuildResult(decoded, truncated = obj.boolean("truncated") ?: false)
    }

    fun captureRun(result: JsonValue?): CaptureRunResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return CaptureRunResult(
            path = obj.string("path") ?: return null,
            line = obj.number("line")?.toInt() ?: return null,
        )
    }

    fun refileRun(result: JsonValue?): RefileRunResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return RefileRunResult(
            sourcePath = obj.string("sourcePath") ?: return null,
            targetPath = obj.string("targetPath") ?: return null,
        )
    }

    fun exportRun(result: JsonValue?): ExportRunResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return ExportRunResult(outputPath = obj.string("outputPath") ?: return null)
    }
}
