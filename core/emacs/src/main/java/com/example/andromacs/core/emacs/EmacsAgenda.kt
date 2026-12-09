package com.example.andromacs.core.emacs

import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSelector
import com.example.andromacs.core.parser.HeadlineIndexRow
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Where the agenda on screen came from (S-008, T-048). */
enum class AgendaSource {
    EMACS,
    NATIVE,
}

/**
 * Agenda plus its provenance. [engineError] is set when the engine was tried
 * but failed/timed out and the native path was used instead.
 */
data class AgendaLoadResult(
    val groups: AgendaGroups,
    val source: AgendaSource,
    val engineError: String? = null,
    /** Engine was skipped because the mirror is not synchronized with it. */
    val engineStale: Boolean = false,
    /** The engine answered with a prefix only (S-011/OQ-016). */
    val truncated: Boolean = false,
)

/**
 * Maps `agenda/build` results onto the native agenda model (T-048).
 *
 * The engine returns flat entries; grouping/sorting must stay identical to the
 * native `:core:parser` path, so entries are projected onto [HeadlineIndexRow]
 * and run through [AgendaSelector]. That reuses the single source of truth for
 * date parsing (ISO/active/inactive), section boundaries and ordering. Entries
 * with an unsafe mirror path are dropped: they cannot be navigated and must
 * not leak outside the mirror (ADR-0006).
 *
 * Done filtering is **the engine's own** (T-232, S-021 FR-5 ред. M50):
 * `agenda/build` returns active TODO entries only — the bridge drops a
 * headline whose state is done in the file's own `#+TODO:` workflow
 * (`andromacs-bridge--active-p`, per-file `org-done-keywords`). No global
 * keyword set participates in this path, so every mapped row is active
 * (`isDone = false`).
 */
object EmacsAgendaMapper {

    private const val EMPTY_TAGS = "[]"

    fun toGroups(
        result: AgendaBuildResult,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): AgendaGroups {
        require(!weekEnd.isBefore(today)) { "weekEnd must not be before today" }

        val rows = result.entries
            .filter { item -> MirrorPath.isValid(item.path) }
            .mapIndexed { index, item ->
                HeadlineIndexRow(
                    filePath = item.path,
                    headlineIndex = index,
                    // Level/priority/tags do not affect agenda selection.
                    level = 1,
                    todoKeyword = item.todo?.trim()?.takeIf(String::isNotEmpty),
                    priority = null,
                    title = item.title,
                    tagsJson = EMPTY_TAGS,
                    startLine = item.startLine,
                    endLine = item.startLine,
                    plannedDate = item.date,
                    // T-232: agenda/build yields active entries only (the
                    // bridge filters done per the file's #+TODO: workflow),
                    // so the selector must keep every row that has a keyword.
                    isDone = false,
                )
            }
        return AgendaSelector.select(rows = rows, today = today, weekEnd = weekEnd)
    }
}

/** Outcome of one engine attempt, before the native fallback is applied. */
sealed interface EmacsAgendaLoad {

    data class Loaded(val groups: AgendaGroups, val truncated: Boolean = false) :
        EmacsAgendaLoad

    /** Engine is not AVAILABLE; no request is sent (fast native path). */
    data object Unavailable : EmacsAgendaLoad

    /** Mirror revisions are not reconciled with the engine; no stale request. */
    data object Stale : EmacsAgendaLoad

    data class Failed(val reason: String) : EmacsAgendaLoad
}

/**
 * `agenda/build` over the current engine (T-048).
 *
 * Only called when the engine reports AVAILABLE. The request carries just the
 * query — never file contents (payload guard, ADR-0006). A short [timeout]
 * bounds the wait so the agenda stays responsive; the caller falls back to the
 * native path on [EmacsAgendaLoad.Failed].
 */
class EmacsAgendaSource(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = DEFAULT_TIMEOUT,
    private val query: String = "",
    private val freshness: suspend () -> Boolean = { true },
) {

    suspend fun load(
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): EmacsAgendaLoad = loadQuery(query, today, weekEnd)

    /** Loads a custom org-query (T-055); only the query string is sent. */
    suspend fun loadQuery(
        query: String,
        today: LocalDate,
        weekEnd: LocalDate = today.plusDays(7),
    ): EmacsAgendaLoad {
        val current = engine()
        // Never ask the engine about a mirror it has not seen (T-049).
        val fresh = try {
            freshness()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            false
        }
        if (!fresh) return EmacsAgendaLoad.Stale
        return try {
            var unavailable = false
            val result = withTimeoutOrNull(timeout) {
                // Readiness (and a restore, if needed) shares the caller's
                // budget (S-063 FR-3.4).
                if (current.awaitAvailability() != EngineAvailability.AVAILABLE) {
                    unavailable = true
                    null
                } else {
                    current.agendaBuild(AgendaBuildParams(query), timeout)
                }
            }
            if (unavailable) return EmacsAgendaLoad.Unavailable
            if (result == null) return EmacsAgendaLoad.Failed("Engine timeout")
            when (result) {
                is EngineResult.Success -> EmacsAgendaLoad.Loaded(
                    EmacsAgendaMapper.toGroups(result.value, today, weekEnd),
                    truncated = result.value.truncated,
                )

                is EngineResult.Failure -> EmacsAgendaLoad.Failed(result.error.message)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            EmacsAgendaLoad.Failed(error.message ?: error.javaClass.simpleName)
        }
    }

    companion object {
        /**
         * Budget for one engine agenda call (OQ-016, S-011).
         *
         * The bundled engine parses the mirror with org on first use (cold start
         * measured ~0.8 s on an emulator for the fixture corpus), so 1 s was too
         * tight; 3 s keeps the agenda responsive while giving the engine room.
         * The native path still takes over on timeout (ADR-0024).
         */
        val DEFAULT_TIMEOUT: Duration get() = EmacsClientConfig.DEFAULT_AGENDA_TIMEOUT
    }
}

/**
 * Engine-first agenda with a native fallback (T-048).
 *
 * - AVAILABLE engine + successful build → engine groups;
 * - engine unavailable/not configured → native, no request (no delay);
 * - engine error/timeout → native groups and [AgendaLoadResult.engineError]
 *   set so the UI can show "Emacs не ответил".
 *
 * Native is always available, so the agenda never fails because of Emacs.
 */
class AgendaLoader(
    private val native: suspend (LocalDate) -> AgendaGroups,
    private val engine: EmacsAgendaSource? = null,
) {

    suspend fun load(today: LocalDate): AgendaLoadResult {
        val engineResult = engine?.load(today) ?: EmacsAgendaLoad.Unavailable
        return when (engineResult) {
            is EmacsAgendaLoad.Loaded -> AgendaLoadResult(
                groups = engineResult.groups,
                source = AgendaSource.EMACS,
                truncated = engineResult.truncated,
            )

            EmacsAgendaLoad.Unavailable -> AgendaLoadResult(
                groups = native(today),
                source = AgendaSource.NATIVE,
            )

            EmacsAgendaLoad.Stale -> AgendaLoadResult(
                groups = native(today),
                source = AgendaSource.NATIVE,
                engineStale = true,
            )

            is EmacsAgendaLoad.Failed -> AgendaLoadResult(
                groups = native(today),
                source = AgendaSource.NATIVE,
                engineError = engineResult.reason,
            )
        }
    }
}
