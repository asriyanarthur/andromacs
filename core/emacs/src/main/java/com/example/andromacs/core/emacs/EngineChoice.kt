package com.example.andromacs.core.emacs

/**
 * The two execution paths for Org semantics (ADR-0017 §4, S-016 FR-1).
 *
 * [RUST_NATIVE] is the app model v1 (the only source of `OrgDocument`);
 * [EMACS_SIDECAR] is the optional "tail" — Emacs rules the model does not
 * cover. The sidecar is never a fallback for the model (ADR-0017 §2).
 */
enum class Engine {
    RUST_NATIVE,
    EMACS_SIDECAR,
}

/**
 * Scenario features fed into [EngineChoice.choose] (T-091, TC-4).
 *
 * The flags mirror the criteria of ADR-0017 §4:
 * - [semanticsInModelV1] — the semantics is described by the app model v1
 *   (headlines, planning, properties, tags, drawers, src) and the operation
 *   returns document positions/structure/values without executing code or
 *   reading a user org-config; such an operation must work without the engine
 *   (ADR-0017 §4, ADR-0024);
 * - [requiresEmacsRules] — Emacs rules beyond the model are needed: arbitrary
 *   `org-query`, `org-capture` with targets, custom `#+TODO:`/`#+SEQ_TODO`,
 *   refile under Emacs rules, export;
 * - [emacsSideEffects] — the operation has side effects under Emacs rules
 *   (capture/refile/export); the write-path protocol is then mandatory
 *   (S-016 §11, ADR-0023: the engine computes, the app writes);
 * - [engineOptional] — the scenario tolerates the degradation "engine
 *   unavailable → feature unavailable" (a base-scenario feature must NOT set
 *   this); the engine itself is always on (ADR-0024).
 */
data class EngineScenario(
    val semanticsInModelV1: Boolean,
    val requiresEmacsRules: Boolean = false,
    val emacsSideEffects: Boolean = false,
    val engineOptional: Boolean = false,
)

/**
 * The chosen engine plus a human-readable justification — paste it into the
 * task field «Обоснование выбора движка» (R-ENGINE, S-016 FR-1).
 */
data class EngineDecision(
    val engine: Engine,
    val reason: String,
)

/**
 * Pure formalization of the engine-choice rule (ADR-0017 §4; S-016 FR-1,
 * TC-4; T-091). No engine, IO or Android types are involved.
 *
 * Decision order:
 * 1. ANY Emacs criterion ([EngineScenario.requiresEmacsRules],
 *    [EngineScenario.emacsSideEffects], [EngineScenario.engineOptional])
 *    wins — even when the semantics is also in the model (contested case);
 *    the reason lists every matched criterion.
 * 2. Otherwise the semantics is in model v1 → [Engine.RUST_NATIVE].
 * 3. Otherwise the semantics is outside the model and the Rust core does not
 *    model it → [Engine.EMACS_SIDECAR] (the only remaining path, ADR-0017
 *    §1–2); genuinely unsupported semantics (babel, formulas) stay out of
 *    scope per S-016 §3.
 */
object EngineChoice {

    /** Rust path: all ADR-0017 §4 Rust criteria hold. */
    const val REASON_MODEL_V1: String =
        "semantics in model v1 (ADR-0017 §4, ADR-0024)"

    /** Emacs criterion 1: rules beyond the model. */
    const val REASON_EMACS_RULES: String =
        "Emacs rules beyond model v1 required (ADR-0017 §4)"

    /** Emacs criterion 2: side effects under Emacs rules. */
    const val REASON_EMACS_SIDE_EFFECTS: String =
        "side effects under Emacs rules; write-path protocol required (S-016 §11)"

    /** Emacs criterion 3: degradation "engine off" is acceptable. */
    const val REASON_ENGINE_OPTIONAL: String =
        "degradation 'engine off' is acceptable (ADR-0017 §4)"

    /** Residual case: outside the model, no explicit Emacs criterion. */
    const val REASON_OUTSIDE_MODEL: String =
        "semantics outside model v1; only the sidecar computes it (ADR-0017 §1-2)"

    fun choose(scenario: EngineScenario): EngineDecision {
        val emacsReasons = buildList {
            if (scenario.requiresEmacsRules) add(REASON_EMACS_RULES)
            if (scenario.emacsSideEffects) add(REASON_EMACS_SIDE_EFFECTS)
            if (scenario.engineOptional) add(REASON_ENGINE_OPTIONAL)
        }
        if (emacsReasons.isNotEmpty()) {
            return EngineDecision(Engine.EMACS_SIDECAR, emacsReasons.joinToString("; "))
        }
        if (scenario.semanticsInModelV1) {
            return EngineDecision(Engine.RUST_NATIVE, REASON_MODEL_V1)
        }
        return EngineDecision(Engine.EMACS_SIDECAR, REASON_OUTSIDE_MODEL)
    }
}
