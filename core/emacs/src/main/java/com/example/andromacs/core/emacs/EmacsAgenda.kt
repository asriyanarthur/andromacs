package com.example.andromacs.core.emacs

import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSelector
import com.example.andromacs.core.parser.HeadlineIndexRow
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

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
)

/**
 * Maps `agenda/build` results onto the native agenda model (T-048).
 *
 * The engine returns flat entries; grouping/sorting must stay identical to the
 * native `:core:parser` path, so entries are projected onto [HeadlineIndexRow]
 * and run through [AgendaSelector]. That reuses the single source of truth for
 * DONE filtering, date parsing (ISO/active/inactive), section boundaries and
 * ordering. Entries with an unsafe mirror path are dropped: they cannot be
 * navigated and must not leak outside the mirror (ADR-0006).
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
                )
            }
        return AgendaSelector.select(rows = rows, today = today, weekEnd = weekEnd)
    }
}

/** Outcome of one engine attempt, before the native fallback is applied. */
sealed interface EmacsAgendaLoad {

    data class Loaded(val groups: AgendaGroups) : EmacsAgendaLoad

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
        if (current.availability.first() != EngineAvailability.AVAILABLE) {
            return EmacsAgendaLoad.Unavailable
        }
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
            val result = withTimeoutOrNull(timeout) {
                current.agendaBuild(AgendaBuildParams(query), timeout)
            } ?: return EmacsAgendaLoad.Failed("Engine timeout")
            when (result) {
                is EngineResult.Success -> EmacsAgendaLoad.Loaded(
                    EmacsAgendaMapper.toGroups(result.value, today, weekEnd),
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
         * Deliberately short: a local engine should answer a full agenda in well
         * under a second; the native path takes over afterwards (ADR-0005 — the
         * engine never blocks base UX).
         */
        val DEFAULT_TIMEOUT: Duration = 1_000.milliseconds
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
