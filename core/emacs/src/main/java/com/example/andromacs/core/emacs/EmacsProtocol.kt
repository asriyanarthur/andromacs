package com.example.andromacs.core.emacs

import com.example.andromacs.core.parser.OrgTagsExclusion

/** Wire method names for protocol v1 (S-008 FR-3). */
object EmacsMethods {
    const val HELLO = "hello"
    const val STATUS = "status"
    const val FILE_INDEX = "file/index"
    const val FILE_CHANGED = "file/changed"
    const val OUTLINE_QUERY = "outline/query"
    const val AGENDA_BUILD = "agenda/build"

    /**
     * Capture write-proposal (ADR-0023 §1, T-094): the engine fills an
     * org-capture template and computes an insertion position; it never writes
     * the file. Replaces the unused v1 `capture/run`. Additive to protocol v1.
     */
    const val CAPTURE_RENDER = "capture/render"

    /**
     * Refile write-proposal (ADR-0023 §1, T-095): the engine extracts a subtree
     * by Org rules and returns a move *plan* (source removal range + target
     * insertion line/text); it never writes either file. Replaces the unused
     * v1 `refile/run`. Additive to protocol v1.
     */
    const val REFILE_PLAN = "refile/plan"
    const val EXPORT_RUN = "export/run"

    /**
     * Read-only clocktable report (S-045 FR-C1, T-258): the engine renders an
     * org-clocktable over one mirror file or the whole mirror; it never writes.
     * Additive to protocol v1 (bridge version 7).
     */
    const val CLOCK_TABLE = "clock/table"

    /**
     * Engine org configuration (S-054 FR-4, T-298): applies the app's settings
     * to Org variables of the engine. v1 accepts one whitelisted key —
     * `tagsExcludeFromInheritance` (`org-tags-exclude-from-inheritance`).
     * Additive to protocol v1 (bridge version 8).
     */
    const val CONFIG_SET = "config/set"
    const val CANCEL = "cancel"
    const val SHUTDOWN = "shutdown"
}

data class HelloParams(
    val clientVersion: String = "andromacs",
    val protocolVersion: String = "1",
)

data class HelloResult(
    val protocolVersion: String,
    val engineVersion: String,
)

data class StatusParams(val verbose: Boolean = false)

data class StatusResult(
    val available: Boolean,
    val busy: Boolean = false,
    val tasks: List<String> = emptyList(),
)

data class FileIndexParams(
    val path: String,
    val hash: String,
    val revision: Long,
) {
    init {
        MirrorPath.validate(path)
        require(hash.isNotBlank()) { "hash must not be blank" }
        require(revision >= 0) { "revision must be >= 0: $revision" }
    }
}

data class FileIndexResult(
    val indexed: Int,
    val elapsedMs: Long? = null,
)

data class TextRange(
    val startLine: Int,
    val endLineExclusive: Int,
) {
    init {
        require(startLine >= 0) { "startLine must be >= 0: $startLine" }
        require(endLineExclusive >= startLine) {
            "endLineExclusive must be >= startLine: $endLineExclusive"
        }
    }

    fun toJson(): JsonValue = jsonObject(
        "startLine" to JsonValue.Num(startLine.toLong()),
        "endLineExclusive" to JsonValue.Num(endLineExclusive.toLong()),
    )
}

data class FileChangedParams(
    val path: String,
    val revision: Long,
    val range: TextRange? = null,
    val patch: String? = null,
) {
    init {
        MirrorPath.validate(path)
        require(revision >= 0) { "revision must be >= 0: $revision" }
        patch?.let(PayloadGuard::checkPatch)
    }
}

data class AckResult(val ok: Boolean = true)

data class OutlineQueryParams(
    val path: String,
    val query: String,
) {
    init {
        MirrorPath.validate(path)
        require(query.isNotBlank()) { "query must not be blank" }
    }
}

data class OutlineItem(
    val startLine: Int,
    val level: Int,
    val title: String,
)

data class OutlineQueryResult(
    val items: List<OutlineItem>,
    /** The engine hit its entry/size budget and returned only a prefix (S-011). */
    val truncated: Boolean = false,
)

data class AgendaBuildParams(val query: String)

data class AgendaItem(
    val path: String,
    val startLine: Int,
    val title: String,
    val date: String? = null,
    val todo: String? = null,
)

data class AgendaBuildResult(
    val entries: List<AgendaItem>,
    /**
     * The engine returned only a prefix of the agenda because it hit its entry
     * or message-size budget (S-011 FR-3/OQ-016). Additive to protocol v1: old
     * peers omit the field and it defaults to `false`.
     */
    val truncated: Boolean = false,
)

/**
 * Params of `capture/render` (ADR-0023 §1/§2, S-016 FR-6, T-094).
 *
 * The engine only computes a proposal: [revision]/[hash] are the caller's
 * compare-and-swap baseline for the target file, checked by the bridge against
 * the mirror manifest before any rendering. [olp] is an optional outline path
 * (headline titles, top level first); `null` means "append at end of file".
 * [annotation] feeds `%a`/`%A`. No file content travels over the wire.
 */
data class CaptureRenderParams(
    val path: String,
    val template: String,
    val revision: Long,
    val hash: String,
    val title: String? = null,
    val annotation: String? = null,
    val olp: List<String>? = null,
) {
    init {
        MirrorPath.validate(path)
        require(template.isNotBlank()) { "template must not be blank" }
        PayloadGuard.checkTemplate(template)
        require(revision >= 0) { "revision must be >= 0: $revision" }
        require(hash.isNotBlank()) { "hash must not be blank" }
        olp?.forEach { require(it.isNotBlank()) { "olp headlines must not be blank" } }
    }
}

/**
 * Result of `capture/render`: the filled fragment [insert] and the 0-based
 * [line] before which the app inserts it (line == line-count means append).
 * The engine writes nothing; the app applies this through its save pipeline.
 */
data class CaptureRenderResult(
    val insert: String,
    val line: Int,
) {
    init {
        require(line >= 0) { "line must be >= 0: $line" }
    }
}

/**
 * Params of `refile/plan` (ADR-0023 §1/§2, S-016 FR-6, T-095).
 *
 * The engine only computes a move plan; it never writes either file.
 * [sourceLine] is the 0-based headline line to move; [targetLine] is the 0-based
 * target headline line, or `-1` for the file root (top level). The
 * revision/hash pairs are the caller's compare-and-swap baselines for BOTH
 * files, checked by the bridge against the mirror manifest before planning
 * (FR-6). No file content travels over the wire.
 *
 * Same-file moves ([sourcePath] == [targetPath]) are not supported in v1; the
 * bridge answers -32602 with a hint to use the native refile (AC-7). The
 * params allow equal paths so [EmacsRefileSource] can map that to a distinct
 * outcome before sending.
 */
data class RefilePlanParams(
    val sourcePath: String,
    val sourceLine: Int,
    val targetPath: String,
    val targetLine: Int,
    val sourceRevision: Long,
    val sourceHash: String,
    val targetRevision: Long,
    val targetHash: String,
) {
    init {
        MirrorPath.validate(sourcePath)
        MirrorPath.validate(targetPath)
        require(sourceLine >= 0) { "sourceLine must be >= 0: $sourceLine" }
        require(targetLine >= -1) { "targetLine must be >= -1: $targetLine" }
        require(sourceRevision >= 0) { "sourceRevision must be >= 0: $sourceRevision" }
        require(targetRevision >= 0) { "targetRevision must be >= 0: $targetRevision" }
        require(sourceHash.isNotBlank()) { "sourceHash must not be blank" }
        require(targetHash.isNotBlank()) { "targetHash must not be blank" }
    }
}

/**
 * Result of `refile/plan`: the source removal range `[rangeStart, rangeEnd)`
 * (0-based, half-open lines) and the target insertion [line] (0-based;
 * `line == line-count` appends) plus the exact [text] to insert there (headline
 * levels already adapted by Org, trailing blank lines of the subtree included).
 * The engine writes nothing; the app applies this through `SafSavePipeline.refile`
 * (`RefileCommit`, rollback).
 */
data class RefilePlanResult(
    val rangeStart: Int,
    val rangeEnd: Int,
    val line: Int,
    val text: String,
) {
    init {
        require(rangeStart >= 0) { "rangeStart must be >= 0: $rangeStart" }
        require(rangeEnd > rangeStart) { "rangeEnd must be > rangeStart: $rangeEnd" }
        require(line >= 0) { "line must be >= 0: $line" }
        require(text.isNotBlank()) { "refile text must not be blank" }
    }
}

data class ExportRunParams(
    val path: String,
    val format: String,
    val outputPath: String? = null,
) {
    init {
        MirrorPath.validate(path)
        outputPath?.let(MirrorPath::validate)
        require(format.isNotBlank()) { "format must not be blank" }
    }
}

data class ExportRunResult(val outputPath: String)

/**
 * Params of `clock/table` (S-045 FR-C1, T-258).
 *
 * [scope] is a mirror-relative file path or [SCOPE_ALL] (every mirror file);
 * [block] selects the org time range; [step] is optional and only [STEP_DAY]
 * (the default). Read-only: no revision/hash — the engine only reads the
 * mirror (stale-buffer re-read, T-245) and returns the ASCII table text.
 */
data class ClockTableParams(
    val scope: String,
    val block: String,
    val step: String? = null,
) {
    init {
        require(scope.isNotEmpty()) { "scope must not be empty" }
        if (scope != SCOPE_ALL) MirrorPath.validate(scope)
        require(block == BLOCK_TODAY || block == BLOCK_THISWEEK) {
            "block must be today or thisweek: $block"
        }
        require(step == null || step == STEP_DAY) { "step must be day: $step" }
    }

    companion object {
        const val SCOPE_ALL: String = "all"
        const val BLOCK_TODAY: String = "today"
        const val BLOCK_THISWEEK: String = "thisweek"
        const val STEP_DAY: String = "day"
    }
}

/**
 * Result of `clock/table`: the ASCII org-clocktable [table]
 * (org-clocktable-write-default format) and the engine's byte-budget
 * [truncated] flag (S-045 FR-C1.3). Empty CLOCK data is org's zero table,
 * not an error (FR-C1.4).
 */
data class ClockTableResult(
    val table: String,
    val truncated: Boolean = false,
)

data class CancelParams(val requestId: Long? = null)

data class ShutdownParams(val force: Boolean = false)

/**
 * Params of `config/set` (S-054 FR-4, T-298): the tags that are **not**
 * inherited by child headlines in Org queries
 * (`org-tags-exclude-from-inheritance`).
 *
 * An empty list is valid — nothing is excluded (Org `nil`), all tags are
 * inherited. Each tag is validated with [OrgTagsExclusion.isValidTag]
 * (`:core:parser`), so the wire never carries a malformed tag.
 */
data class ConfigSetParams(
    val tags: List<String>,
) {
    init {
        tags.forEach { tag ->
            require(OrgTagsExclusion.isValidTag(tag)) {
                "invalid tag for tagsExcludeFromInheritance: $tag"
            }
        }
    }
}

/** Typed v1 calls; [toRequest] applies payload guards. */
sealed interface EmacsCall {
    val method: String

    fun paramsJson(): JsonValue

    fun toRequest(id: Long): RpcRequest {
        val params = paramsJson()
        PayloadGuard.checkParams(params)
        return RpcRequest(id = id, method = method, params = params)
    }

    data class Hello(val params: HelloParams = HelloParams()) : EmacsCall {
        override val method: String = EmacsMethods.HELLO
        override fun paramsJson(): JsonValue = jsonObject(
            "clientVersion" to JsonValue.Str(params.clientVersion),
            "protocolVersion" to JsonValue.Str(params.protocolVersion),
        )
    }

    data class Status(val params: StatusParams = StatusParams()) : EmacsCall {
        override val method: String = EmacsMethods.STATUS
        override fun paramsJson(): JsonValue = jsonObject(
            "verbose" to JsonValue.Bool(params.verbose),
        )
    }

    data class FileIndex(val params: FileIndexParams) : EmacsCall {
        override val method: String = EmacsMethods.FILE_INDEX
        override fun paramsJson(): JsonValue = jsonObject(
            "path" to JsonValue.Str(params.path),
            "hash" to JsonValue.Str(params.hash),
            "revision" to JsonValue.Num(params.revision),
        )
    }

    data class FileChanged(val params: FileChangedParams) : EmacsCall {
        override val method: String = EmacsMethods.FILE_CHANGED
        override fun paramsJson(): JsonValue = jsonObject(
            "path" to JsonValue.Str(params.path),
            "revision" to JsonValue.Num(params.revision),
            "range" to (params.range?.toJson() ?: JsonValue.Null),
            "patch" to (params.patch?.let(JsonValue::Str) ?: JsonValue.Null),
        )
    }

    data class OutlineQuery(val params: OutlineQueryParams) : EmacsCall {
        override val method: String = EmacsMethods.OUTLINE_QUERY
        override fun paramsJson(): JsonValue = jsonObject(
            "path" to JsonValue.Str(params.path),
            "query" to JsonValue.Str(params.query),
        )
    }

    data class AgendaBuild(val params: AgendaBuildParams) : EmacsCall {
        override val method: String = EmacsMethods.AGENDA_BUILD
        override fun paramsJson(): JsonValue = jsonObject(
            "query" to JsonValue.Str(params.query),
        )
    }

    data class CaptureRender(val params: CaptureRenderParams) : EmacsCall {
        override val method: String = EmacsMethods.CAPTURE_RENDER
        override fun paramsJson(): JsonValue = jsonObject(
            "path" to JsonValue.Str(params.path),
            "template" to JsonValue.Str(params.template),
            "title" to (params.title?.let(JsonValue::Str) ?: JsonValue.Null),
            "revision" to JsonValue.Num(params.revision),
            "hash" to JsonValue.Str(params.hash),
            "annotation" to (params.annotation?.let(JsonValue::Str) ?: JsonValue.Null),
            "olp" to (params.olp?.let { olp ->
                JsonValue.Arr(olp.map(JsonValue::Str))
            } ?: JsonValue.Null),
        )
    }

    data class RefilePlan(val params: RefilePlanParams) : EmacsCall {
        override val method: String = EmacsMethods.REFILE_PLAN
        override fun paramsJson(): JsonValue = jsonObject(
            "sourcePath" to JsonValue.Str(params.sourcePath),
            "sourceLine" to JsonValue.Num(params.sourceLine.toLong()),
            "targetPath" to JsonValue.Str(params.targetPath),
            "targetLine" to JsonValue.Num(params.targetLine.toLong()),
            "sourceRevision" to JsonValue.Num(params.sourceRevision),
            "sourceHash" to JsonValue.Str(params.sourceHash),
            "targetRevision" to JsonValue.Num(params.targetRevision),
            "targetHash" to JsonValue.Str(params.targetHash),
        )
    }

    data class ExportRun(val params: ExportRunParams) : EmacsCall {
        override val method: String = EmacsMethods.EXPORT_RUN
        override fun paramsJson(): JsonValue = jsonObject(
            "path" to JsonValue.Str(params.path),
            "format" to JsonValue.Str(params.format),
            "outputPath" to (params.outputPath?.let(JsonValue::Str) ?: JsonValue.Null),
        )
    }

    data class ClockTable(val params: ClockTableParams) : EmacsCall {
        override val method: String = EmacsMethods.CLOCK_TABLE
        override fun paramsJson(): JsonValue = jsonObject(
            "scope" to JsonValue.Str(params.scope),
            "block" to JsonValue.Str(params.block),
            "step" to (params.step?.let(JsonValue::Str) ?: JsonValue.Null),
        )
    }

    data class ConfigSet(val params: ConfigSetParams) : EmacsCall {
        override val method: String = EmacsMethods.CONFIG_SET
        override fun paramsJson(): JsonValue = jsonObject(
            "tagsExcludeFromInheritance" to
                JsonValue.Arr(params.tags.map(JsonValue::Str)),
        )
    }

    data class Cancel(val params: CancelParams = CancelParams()) : EmacsCall {
        override val method: String = EmacsMethods.CANCEL
        override fun paramsJson(): JsonValue = jsonObject(
            "requestId" to (params.requestId?.let(JsonValue::Num) ?: JsonValue.Null),
        )
    }

    data class Shutdown(val params: ShutdownParams = ShutdownParams()) : EmacsCall {
        override val method: String = EmacsMethods.SHUTDOWN
        override fun paramsJson(): JsonValue = jsonObject(
            "force" to JsonValue.Bool(params.force),
        )
    }
}
