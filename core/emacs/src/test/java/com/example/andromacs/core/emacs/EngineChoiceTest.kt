package com.example.andromacs.core.emacs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TC-4 (S-016 §14): the ADR-0017 §4 choice rule on the example scenarios
 * (T-091). Model scenarios → Rust; org-query/capture/refile/export → Emacs;
 * contested features → Emacs when at least one Emacs criterion is present.
 */
class EngineChoiceTest {

    @Test
    fun `outline folding search index and model agenda stay rust native`() {
        val modelScenarios = listOf(
            "outline" to EngineScenario(semanticsInModelV1 = true),
            "folding" to EngineScenario(semanticsInModelV1 = true),
            "search" to EngineScenario(semanticsInModelV1 = true),
            "index" to EngineScenario(semanticsInModelV1 = true),
            "agenda by model" to EngineScenario(semanticsInModelV1 = true),
        )
        for ((name, scenario) in modelScenarios) {
            val decision = EngineChoice.choose(scenario)
            assertEquals(Engine.RUST_NATIVE, decision.engine, name)
            assertEquals(EngineChoice.REASON_MODEL_V1, decision.reason, name)
        }
    }

    @Test
    fun `model scenario defaults carry no emacs criteria`() {
        val decision = EngineChoice.choose(EngineScenario(semanticsInModelV1 = true))
        assertEquals(Engine.RUST_NATIVE, decision.engine)
    }

    @Test
    fun `org query goes to emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(
                semanticsInModelV1 = false,
                requiresEmacsRules = true,
                engineOptional = true,
            ),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertTrue(decision.reason.contains(EngineChoice.REASON_EMACS_RULES))
        assertTrue(decision.reason.contains(EngineChoice.REASON_ENGINE_OPTIONAL))
    }

    @Test
    fun `capture with targets goes to emacs and requires the write path`() {
        val decision = EngineChoice.choose(
            EngineScenario(
                semanticsInModelV1 = false,
                requiresEmacsRules = true,
                emacsSideEffects = true,
                engineOptional = true,
            ),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertTrue(decision.reason.contains(EngineChoice.REASON_EMACS_RULES))
        assertTrue(decision.reason.contains(EngineChoice.REASON_EMACS_SIDE_EFFECTS))
    }

    @Test
    fun `refile under emacs rules goes to emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(
                semanticsInModelV1 = false,
                requiresEmacsRules = true,
                emacsSideEffects = true,
                engineOptional = true,
            ),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertTrue(decision.reason.contains(EngineChoice.REASON_EMACS_RULES))
    }

    @Test
    fun `export goes to emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(
                semanticsInModelV1 = false,
                requiresEmacsRules = true,
                emacsSideEffects = true,
                engineOptional = true,
            ),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertTrue(decision.reason.contains(EngineChoice.REASON_EMACS_SIDE_EFFECTS))
    }

    @Test
    fun `contested scenario with emacs rules prefers emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(semanticsInModelV1 = true, requiresEmacsRules = true),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertEquals(EngineChoice.REASON_EMACS_RULES, decision.reason)
    }

    @Test
    fun `contested scenario with side effects prefers emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(semanticsInModelV1 = true, emacsSideEffects = true),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertEquals(EngineChoice.REASON_EMACS_SIDE_EFFECTS, decision.reason)
    }

    @Test
    fun `contested scenario tolerating degradation prefers emacs`() {
        val decision = EngineChoice.choose(
            EngineScenario(semanticsInModelV1 = true, engineOptional = true),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertEquals(EngineChoice.REASON_ENGINE_OPTIONAL, decision.reason)
    }

    @Test
    fun `any single emacs criterion wins over the model`() {
        val contested = listOf(
            EngineScenario(semanticsInModelV1 = true, requiresEmacsRules = true),
            EngineScenario(semanticsInModelV1 = true, emacsSideEffects = true),
            EngineScenario(semanticsInModelV1 = true, engineOptional = true),
        )
        for (scenario in contested) {
            assertEquals(Engine.EMACS_SIDECAR, EngineChoice.choose(scenario).engine)
        }
    }

    @Test
    fun `all matched emacs criteria are listed in the reason`() {
        val decision = EngineChoice.choose(
            EngineScenario(
                semanticsInModelV1 = true,
                requiresEmacsRules = true,
                emacsSideEffects = true,
                engineOptional = true,
            ),
        )
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertEquals(
            listOf(
                EngineChoice.REASON_EMACS_RULES,
                EngineChoice.REASON_EMACS_SIDE_EFFECTS,
                EngineChoice.REASON_ENGINE_OPTIONAL,
            ).joinToString("; "),
            decision.reason,
        )
    }

    @Test
    fun `semantics outside the model without emacs criteria still goes to emacs`() {
        val decision = EngineChoice.choose(EngineScenario(semanticsInModelV1 = false))
        assertEquals(Engine.EMACS_SIDECAR, decision.engine)
        assertEquals(EngineChoice.REASON_OUTSIDE_MODEL, decision.reason)
    }
}
