package com.group26.aicooking

import com.group26.aicooking.ai.SourceQuote
import com.group26.aicooking.ai.SourceParagraph
import com.group26.aicooking.ai.locateQuote
import com.group26.aicooking.ai.referenceText
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.recipeInstructionParagraphs
import org.junit.Assert.*
import org.junit.Test

class RecipeInstructionsTest {
    @Test fun standaloneNumbersAreFormattingAndQuotesKeepTheirSourceLines() {
        val raw = "  Melt 100 grams of sugar. Swirl the pan. Fill four 120 milliliter containers.  \r\n\r\n2\r\nPreheat oven to 150 degrees Celsius.\r\n\r\n3\r\nHeat milk with 45 grams of sugar."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("p0001", "p0004", "p0007"), paragraphs.map { it.id })
        assertEquals(listOf("Melt 100 grams of sugar. Swirl the pan. Fill four 120 milliliter containers.",
            "Preheat oven to 150 degrees Celsius.", "Heat milk with 45 grams of sugar."), paragraphs.map { it.text })
        paragraphs.forEach { paragraph ->
            val range = locateQuote(raw, SourceQuote(paragraph.id, paragraph.text))
            assertEquals(paragraph.start, range.first)
            assertEquals(paragraph.text, referenceText(raw).substring(range))
        }
        val input = RecipeSourceInput.fromRecipe(Recipe("themealdb-flan", "Flan", rawInstructions = raw))
        val review = input.reviewSource()
        assertEquals(raw, input.rawText)
        assertEquals(raw, review.rawText)
        assertEquals(paragraphs.map { it.text }, review.recipe.steps.map { it.instruction })
        review.recipe.steps.forEachIndexed { index, step ->
            assertNull(step.timerSeconds)
            assertNull(step.startCondition)
            assertEquals(paragraphs[index].text, review.originals.getValue(step.id).originalQuote)
            assertTrue(review.originals.getValue(step.id).sourceLocation.contains(paragraphs[index].id))
        }
    }

    @Test fun inlineNumberingAndStandaloneFirstMarkerShareTheSameSafeFormatting() {
        listOf("  1. Prepare the ingredients.\n\n2) Stir gently.", "1\nPrepare the ingredients.\n2.\nStir gently.")
            .forEach { raw ->
                val paragraphs = recipeInstructionParagraphs(raw)
                assertEquals(listOf("Prepare the ingredients.", "Stir gently."), paragraphs.map { it.text })
                paragraphs.forEach { paragraph ->
                    assertEquals(paragraph.text, referenceText(raw).substring(paragraph.start, paragraph.start + paragraph.text.length))
                    assertEquals(paragraph.start, locateQuote(raw, SourceQuote(paragraph.id, paragraph.text)).first)
                }
            }
    }

    @Test fun ambiguousNumbersQuantitiesAndDecimalsRemainUnchanged() {
        listOf("1\nStir gently.", "2\nStir.\n3\nCool.", "1\nStir.\n3\nCool.", "1\n2\n3",
            "100\n150", "1.5 liters milk\n2.5 grams salt", "1 cup milk\n2 eggs", "1. Stir.\n3. Cool.",
            "Whisk together\n2\neggs and\n3\ntablespoons sugar.", "1\nStir.\n2\nCool.",
            "Prepare ingredients.\n2\nStir.\n3\nCool.")
            .forEach { raw -> assertEquals(raw, recipeInstructionParagraphs(raw).joinToString("\n") { it.text }) }
        assertEquals(emptyList<String>(), recipeInstructionParagraphs("\r\n  \r").map { it.text })
    }

    @Test fun lineWrappedQuantitiesKeepTheirOffsetsAndSourceQuotes() {
        val raw = "Whisk together\r\n2\r\neggs and\r\n3\r\ntablespoons sugar."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf(referenceText(raw)), paragraphs.map { it.text })
        paragraphs.forEach { paragraph ->
            assertEquals(0, paragraph.start)
            assertEquals("p0001", paragraph.id)
            assertEquals(paragraph.text, referenceText(raw).substring(paragraph.start, paragraph.start + paragraph.text.length))
        }
    }

    @Test fun commonStepLabelsKeepTheSourceWordingAndLineIds() {
        listOf(
            "STEP 1\r\nPrepare the ingredients.\r\nSTEP 2\r\nStir gently.",
            "Step 1: Prepare the ingredients.\nStep 2: Stir gently.",
            "STEP1\nPrepare the ingredients.\nSTEP2\nStir gently.",
            "1: Prepare the ingredients.\n2: Stir gently.",
        ).forEach { raw ->
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(raw, listOf("Prepare the ingredients.", "Stir gently."), paragraphs.map { it.text })
            assertSourceSlices(raw, paragraphs)
            assertTrue(paragraphs[1].start > paragraphs[0].start)
            assertNotEquals(paragraphs[0].id, paragraphs[1].id)
        }
    }

    @Test fun numberedStepsOnOneLineShareTheirSourceIdButHaveDistinctOffsets() {
        listOf(
            "1. Heat 1.5 tbsp. oil. 2. Stir. 3. Serve.",
            "Step 1: Heat 1.5 tbsp. oil. Step 2: Stir. Step 3: Serve.",
        ).forEach { raw ->
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(listOf("Heat 1.5 tbsp. oil.", "Stir.", "Serve."), paragraphs.map { it.text })
            assertEquals(listOf("p0001", "p0001", "p0001"), paragraphs.map { it.id })
            assertSourceSlices(raw, paragraphs)
            assertTrue(paragraphs.zipWithNext().all { (first, next) ->
                next.start >= first.start + first.text.length
            })
        }
    }

    @Test fun bulletPrefixesAreFormattingAndLeaveExactSourceSubstrings() {
        val raw = "  - Measure 1.5 tbsp. oil.\r\n• Heat the oven to 180°C.\r\n* Bake for 15–20 min."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("Measure 1.5 tbsp. oil.", "Heat the oven to 180°C.", "Bake for 15–20 min."),
            paragraphs.map { it.text })
        assertEquals(listOf("p0001", "p0002", "p0003"), paragraphs.map { it.id })
        assertSourceSlices(raw, paragraphs)
    }

    @Test fun longUnnumberedProseBecomesReadableSourceSlicesWithoutLosingCookingDetails() {
        val raw = "  $longInstructions  "
        val paragraphs = recipeInstructionParagraphs(raw)
        assertTrue("Long prose should be shown in more than one readable section", paragraphs.size > 1)
        assertTrue(paragraphs.all { it.id == "p0001" && it.text.isNotBlank() })
        assertSourceSlices(raw, paragraphs)
        assertEquals(longInstructions, paragraphs.joinToString(" ") { it.text })
        assertTrue(paragraphs.zipWithNext().all { (first, next) ->
            raw.substring(first.start + first.text.length, next.start).isBlank()
        })
        val visible = paragraphs.joinToString(" ") { it.text }
        listOf("1.5 tbsp.", "180°C", "15–20 min.").forEach { assertTrue(visible.contains(it)) }
    }

    @Test fun shortParagraphsAndExplicitNumberedStepsKeepTheirOriginalBoundaries() {
        val flan = "For the caramel place 100 grams of sugar in a frying pan without any fat and melt on medium heat. " +
            "Try not to stir with a spoon, but swirl the pan itself. Let melt until you have an amber color and sugar is fully melted. " +
            "Fill the bottom of four flan containers with it. Caramel will harden immediately, so you need to be fast. " +
            "My containers yield about 120 milliliters each."
        assertEquals(listOf(flan), recipeInstructionParagraphs(flan).map { it.text })
        val raw = "Step 1: $longInstructions\nStep 2: Serve the dish while warm."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf(longInstructions, "Serve the dish while warm."), paragraphs.map { it.text })
        assertSourceSlices(raw, paragraphs)
    }

    @Test fun splittingLongWrappedProseKeepsEachChunksActualSourceLine() {
        val raw = longInstructions.replace("and ", "and\r\n")
        val paragraphs = recipeInstructionParagraphs(raw)
        assertTrue(paragraphs.size > 1)
        assertTrue(paragraphs.map { it.id }.distinct().size > 1)
        assertSourceSlices(raw, paragraphs)
        assertEquals(longInstructions, paragraphs.joinToString(" ") { it.text }.replace(Regex("\\s+"), " "))
    }

    @Test fun decimalTemperaturesAndAmbiguousInlineNumberingRemainSourceText() {
        listOf(
            "Heat to 180.5 degrees and stir in 1.5 tablespoons of oil.",
            "Use 1.5 cups of milk, then add 2.5 grams of salt.",
            "Cook gently. 2. Stir. 3. Serve.",
            "1. Stir. 3. Serve.",
        ).forEach { raw ->
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(listOf(raw), paragraphs.map { it.text })
            assertSourceSlices(raw, paragraphs)
        }
    }

    @Test fun explicitStepLabelsAllowSingleOrRepeatedNumbers() {
        val single = "STEP 1: Stir the sauce until smooth."
        assertEquals(listOf("Stir the sauce until smooth."), recipeInstructionParagraphs(single).map { it.text })
        val raw = "STEP 1\nPrepare the vegetables.\nSTEP 2\nHeat the pan.\nSTEP 2\nServe while warm."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("Prepare the vegetables.", "Heat the pan.", "Serve while warm."), paragraphs.map { it.text })
        assertSourceSlices(raw, paragraphs)
    }

    @Test fun numberedHeadersKeepTheirWrappedBodyTogether() {
        listOf(
            "STEP 1 - Prepare vegetables\r\nWash the carrots.\r\nCut into thin slices.\r\nSTEP 2 - Cook gently\r\nWarm 1.5 tbsp. oil.\r\nStir until soft." to
                listOf("Prepare vegetables\nWash the carrots.\nCut into thin slices.",
                    "Cook gently\nWarm 1.5 tbsp. oil.\nStir until soft."),
            "1. Prepare the sauce.\nAdd tomatoes and stock.\nStir until smooth.\n2. Finish the dish.\nServe with bread." to
                listOf("Prepare the sauce.\nAdd tomatoes and stock.\nStir until smooth.",
                    "Finish the dish.\nServe with bread."),
        ).forEach { (raw, expected) ->
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(expected, paragraphs.map { it.text })
            assertSourceSlices(raw, paragraphs)
        }
    }

    @Test fun zeroBasedListsAndNumberedColonTitlesAreRecognizedWithoutEatingQuantities() {
        listOf(
            "0. Prepare the pan.\n1. Stir in the milk.\n2. Serve while warm." to
                listOf("Prepare the pan.", "Stir in the milk.", "Serve while warm."),
            "1 Prepare vegetables: Wash the carrots.\n2 Make sauce: Heat the stock." to
                listOf("Prepare vegetables: Wash the carrots.", "Make sauce: Heat the stock."),
        ).forEach { (raw, expected) ->
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(expected, paragraphs.map { it.text })
            assertSourceSlices(raw, paragraphs)
        }
        val quantities = "1 cup milk\n2 eggs"
        assertEquals(quantities, recipeInstructionParagraphs(quantities).joinToString("\n") { it.text })
    }

    @Test fun standaloneCheckboxesKeepTheirWrappedInstructionsTogether() {
        val raw = "▢\r\nMeasure the milk.\r\nStir in the flour.\r\n▢\r\nBake until golden.\r\nLeave to cool."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("Measure the milk.\nStir in the flour.", "Bake until golden.\nLeave to cool."),
            paragraphs.map { it.text })
        assertSourceSlices(raw, paragraphs)
    }

    @Test fun shortSectionHeadingsStayWithTheirBodyAndInvisibleLinesAreNotSteps() {
        val raw = "\uFEFFPrepare the vegetables:\r\nWash and slice the carrots.\r\nCook the sauce:\r\nStir until smooth."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("Prepare the vegetables:\nWash and slice the carrots.",
            "Cook the sauce:\nStir until smooth."), paragraphs.map { it.text })
        assertSourceSlices(raw, paragraphs)
        val withInvisibleLines = "Stir the sauce.\r\n\u200B\r\nServe while warm."
        val visible = recipeInstructionParagraphs(withInvisibleLines)
        assertEquals(listOf("Stir the sauce.", "Serve while warm."), visible.map { it.text })
        assertSourceSlices(withInvisibleLines, visible)
    }

    @Test fun trailingTipsDoNotCollapseThePrecedingRecipeSteps() {
        val raw = "Make the dough and leave it to rest.\nBake until golden.\nAssemble the layers.\nPro Tips:\nLet the dish cool before slicing."
        val paragraphs = recipeInstructionParagraphs(raw)
        assertEquals(listOf("Make the dough and leave it to rest.", "Bake until golden.",
            "Assemble the layers.", "Pro Tips:\nLet the dish cool before slicing."), paragraphs.map { it.text })
        assertSourceSlices(raw, paragraphs)
    }

    @Test fun formattedImportsPreserveTheSourceSnapshotAndNeverInferTimers() {
        val sources = listOf(
            "STEP 1\r\nHeat the oven to 180°C.\r\nSTEP 2\r\nBake for 15–20 min.",
            "1. Measure 1.5 tbsp. oil. 2. Stir. 3. Serve.",
            "• Measure the milk.\n- Fold in the flour.\n* Leave to cool.",
            "STEP 1 - Prepare vegetables\r\nWash the carrots.\r\nCut into thin slices.\r\nSTEP 2 - Cook gently\r\nWarm 1.5 tbsp. oil.\r\nStir until soft.",
            longInstructions,
        )
        sources.forEachIndexed { index, raw ->
            val recipe = Recipe("themealdb-${100 + index}", "Imported recipe $index",
                sourceUrl = "https://example.com/recipes/$index", rawInstructions = raw)
            val input = RecipeSourceInput.fromRecipe(recipe)
            val review = input.reviewSource()
            val paragraphs = recipeInstructionParagraphs(raw)
            assertEquals(raw, input.rawText)
            assertEquals(raw, review.rawText)
            assertEquals(raw, review.recipe.rawInstructions)
            assertEquals(recipe.sourceUrl, input.publicationUrl)
            assertEquals(recipe.sourceUrl, review.recipe.sourceUrl)
            assertEquals("https://www.themealdb.com/api/json/v1/1/lookup.php?i=${100 + index}", input.sourceUrl)
            assertEquals(input.version, review.version)
            assertEquals(input.version, RecipeSourceInput.fromRecipe(recipe).version)
            assertEquals(input.key, review.sourceKey)
            assertTrue(review.source.contains(input.sourceUrl!!))
            assertEquals(paragraphs.map { it.text }, review.recipe.steps.map { it.instruction })
            review.recipe.steps.forEachIndexed { stepIndex, step ->
                val paragraph = paragraphs[stepIndex]
                val original = review.originals.getValue(step.id)
                assertNull(step.timerSeconds)
                assertNull(step.startCondition)
                assertEquals(paragraph.text, original.originalQuote)
                val firstLine = paragraph.id.removePrefix("p").toInt()
                val lastLine = firstLine + paragraph.text.count { it == '\n' }
                val expectedLocation = if (firstLine == lastLine) "Source line $firstLine · ${paragraph.id}"
                    else "Source lines $firstLine–$lastLine · ${paragraph.id}"
                assertEquals(expectedLocation, original.sourceLocation)
            }
        }
    }

    private fun assertSourceSlices(raw: String, paragraphs: List<SourceParagraph>) {
        val reference = referenceText(raw)
        paragraphs.forEach { paragraph ->
            assertEquals(paragraph.text,
                reference.substring(paragraph.start, paragraph.start + paragraph.text.length))
            val line = reference.take(paragraph.start).count { it == '\n' } + 1
            assertEquals("p${line.toString().padStart(4, '0')}", paragraph.id)
            if (!paragraph.text.contains('\n')) {
                assertEquals(paragraph.start, locateQuote(raw, SourceQuote(paragraph.id, paragraph.text)).first)
            }
        }
    }

    private val longInstructions = listOf(
        "Begin by measuring 1.5 tbsp. oil into a wide heavy pan and setting out the chopped vegetables beside it.",
        "Preheat the oven to 180°C and place a rack in the middle so the covered dish will cook evenly.",
        "Warm the oil over medium heat, add the onions and stir slowly until their edges become soft and translucent.",
        "Add the carrots and celery, scraping the base of the pan gently to mix them with the softened onions.",
        "Fold in the chopped tomatoes and stock, keeping all of the vegetables covered with a thin layer of liquid.",
        "Transfer the mixture to a baking dish and cover it tightly so the steam stays inside during cooking.",
        "Bake for 15–20 min. until the vegetables are tender when tested with the tip of a small kitchen knife.",
        "Remove the dish from the oven, lift the lid carefully and stir the sauce once before serving it with bread.",
    ).joinToString(" ")
}
