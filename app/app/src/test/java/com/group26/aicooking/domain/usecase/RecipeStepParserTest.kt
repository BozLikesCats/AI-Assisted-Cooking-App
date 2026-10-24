package com.group26.aicooking.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeStepParserTest {
    @Test
    fun `step labels and wrapped lines become ordered steps`() {
        val steps = RecipeStepParser.parse("52772", "STEP 1\r\nPrepare the vegetables.\r\nSTEP 2: Cook gently\r\nStir until soft.")

        assertEquals(listOf("52772-paragraph-1", "52772-paragraph-2"), steps.map { it.id })
        assertEquals(listOf("Prepare the vegetables.", "Cook gently\nStir until soft."), steps.map { it.instruction })
        assertTrue(steps.all { it.explanation.isEmpty() && it.startCondition == null })
        assertTrue(steps.all { it.timerSeconds == null })
    }

    @Test
    fun `numbered and bulleted lists remove only formatting`() {
        val numbered = RecipeStepParser.parse("meal", "1. Heat the pan.\n2) Add the onions.\n3: Serve.")
        val bulleted = RecipeStepParser.parse("meal", "• Chop onions.\n- Fry onions.")

        assertEquals(listOf("Heat the pan.", "Add the onions.", "Serve."), numbered.map { it.instruction })
        assertEquals(listOf("Chop onions.", "Fry onions."), bulleted.map { it.instruction })
    }

    @Test
    fun `inline numbered steps split but quantities remain text`() {
        val steps = RecipeStepParser.parse("meal", "1. Heat 1.5 tbsp. oil. 2. Stir. 3. Serve.")
        val quantities = RecipeStepParser.parse("meal", "1 cup milk\n2 eggs")

        assertEquals(listOf("Heat 1.5 tbsp. oil.", "Stir.", "Serve."), steps.map { it.instruction })
        assertEquals(listOf("1 cup milk\n2 eggs"), quantities.map { it.instruction })
    }

    @Test
    fun `plain lines split without inventing cooking timers`() {
        val steps = RecipeStepParser.parse("meal", "Chop onions.\r\nFry for 10 minutes.\r\nServe.")

        assertEquals(listOf("Chop onions.", "Fry for 10 minutes.", "Serve."), steps.map { it.instruction })
        steps.forEach { assertNull(it.timerSeconds) }
        assertTrue(RecipeStepParser.parse("meal", null).isEmpty())
        assertTrue(RecipeStepParser.parse("meal", " \r\n ").isEmpty())
    }
}
