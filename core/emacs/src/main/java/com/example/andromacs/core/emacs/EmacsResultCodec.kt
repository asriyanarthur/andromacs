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

    fun captureRender(result: JsonValue?): CaptureRenderResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val insert = obj.string("insert") ?: return null
        val line = obj.number("line")?.toInt() ?: return null
        if (line < 0) return null
        return CaptureRenderResult(insert = insert, line = line)
    }

    fun refilePlan(result: JsonValue?): RefilePlanResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val source = obj.obj("source") ?: return null
        val target = obj.obj("target") ?: return null
        val rangeStart = source.number("rangeStart")?.toInt() ?: return null
        val rangeEnd = source.number("rangeEnd")?.toInt() ?: return null
        val line = target.number("line")?.toInt() ?: return null
        val text = target.string("text") ?: return null
        if (rangeStart < 0 || rangeEnd <= rangeStart || line < 0 || text.isBlank()) return null
        // The plan text shares the 16 KiB patch budget (OQ-046); an oversized
        // proposal is malformed rather than applied (the bridge guards too).
        if (text.toByteArray(Charsets.UTF_8).size > PayloadLimits.MAX_PATCH_BYTES) return null
        return RefilePlanResult(
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            line = line,
            text = text,
        )
    }

    fun exportRun(result: JsonValue?): ExportRunResult? {
        val obj = result as? JsonValue.Obj ?: return null
        return ExportRunResult(outputPath = obj.string("outputPath") ?: return null)
    }

    fun clockTable(result: JsonValue?): ClockTableResult? {
        val obj = result as? JsonValue.Obj ?: return null
        val table = obj.string("table") ?: return null
        return ClockTableResult(table = table, truncated = obj.boolean("truncated") ?: false)
    }
}
