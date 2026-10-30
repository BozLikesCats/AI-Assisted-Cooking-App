package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class IngredientCoverageTest {
    @Test fun reviewedSinglePlantNamesBecomeRecognizedWithoutInventingGroups() {
        val names = listOf("Avocado", "Banana", "basil", "Basil Leaves", "Bay Leaves", "Black Olives", "Blackberries",
            "Braeburn Apples", "Broccoli", "Brussels Sprouts", "Celery", "Cherry Tomatoes", "Chestnuts",
            "Chopped Tomatoes", "Cinnamon", "Coriander", "Corn Flour", "Cornstarch", "Cucumber", "Lettuce",
            "Lime", "Mint", "Mustard Powder", "Nutmeg", "Parsley", "Plain Flour", "Rapeseed Oil", "Raspberries",
            "Red Chilli", "red chilli flakes", "Rosemary", "Sage", "Sweetcorn", "Tomato Puree", "Truffle Oil",
            "Wild Mushrooms", "Wood Ear Mushrooms")
        for (name in names) {
            val result = IngredientClassifier.classify(name)
            assertTrue(name, result.recognized)
            assertTrue(name, result.groups.isEmpty())
            assertTrue(name, result.uncertainGroups.isEmpty())
        }
    }

    @Test fun reviewedAliasesUseExistingCategoriesAndRespectWordBoundaries() {
        val cases = mapOf("Pilchards" to IngredientGroup.FISH, "Creme Fraiche" to IngredientGroup.DAIRY,
            "crème fraîche" to IngredientGroup.DAIRY, "Fromage Frais" to IngredientGroup.DAIRY,
            "Parmigiano-Reggiano" to IngredientGroup.DAIRY, "Challots" to IngredientGroup.ROOT_VEGETABLE,
            "Pecan Nuts" to IngredientGroup.PROTEIN_SOURCE)
        for ((name, group) in cases) assertTrue(name, group in IngredientClassifier.classify(name).groups)
        for (name in listOf("Pilchardsworth", "Fromage Fraisette", "Challotsworth", "Pecantastic"))
            assertFalse(name, IngredientClassifier.classify(name).recognized)
        assertFalse(IngredientGroup.KOSHER_FISH in IngredientClassifier.classify("Pilchards").groups)
    }

    @Test fun recognizingPastaAndPlantNamesDoesNotCertifyAmbiguousAdvancedDiets() {
        for (name in listOf("Fettuccine", "Spaghetti", "Linguine Pasta", "Paccheri Pasta", "Lasagne Sheets", "penne rigate")) {
            assertEquals(setOf(IngredientGroup.EGG), IngredientClassifier.classify(name).uncertainGroups)
            assertEquals(RecipeDetailStatus.MATCH, assess(name, SpecialRequirement.VEGETARIAN))
            assertEquals(RecipeDetailStatus.MATCH, assess(name, SpecialRequirement.HALAL_FRIENDLY))
            assertEquals(RecipeDetailStatus.UNVERIFIED, assess(name, SpecialRequirement.VEGAN))
        }
        for (name in listOf("Fennel", "Starch")) {
            assertEquals(RecipeDetailStatus.MATCH, assess(name, SpecialRequirement.VEGETARIAN))
            assertEquals(RecipeDetailStatus.UNVERIFIED, assess(name, SpecialRequirement.JAIN_DIET))
        }
        // Existing explicit plant alternatives must not inherit an unqualified-name ambiguity.
        assertEquals(RecipeDetailStatus.MATCH, assess("Vegan lasagne sheets", SpecialRequirement.VEGAN))
        assertEquals(RecipeDetailStatus.MATCH, assess("Plant based spaghetti", SpecialRequirement.VEGAN))
        assertFalse(IngredientClassifier.classify("Fennel seeds").recognized)
    }

    @Test fun mixturesStayUnverifiedAndExplicitConflictsStillExclude() {
        for (name in listOf("Baking Powder", "Breadcrumbs", "English Mustard", "Mixed Grain", "Oil", "Roasted Vegetables")) {
            assertFalse(name, IngredientClassifier.classify(name).recognized)
            assertEquals(RecipeDetailStatus.UNVERIFIED, assess(name, SpecialRequirement.VEGETARIAN))
        }
        for (name in listOf("Hotsauce", "Sauce", "Stock", "Seasoning"))
            assertEquals(RecipeDetailStatus.UNVERIFIED, assess(name, SpecialRequirement.HALAL_FRIENDLY))
        assertEquals(RecipeDetailStatus.EXCLUDED, assess("Pilchards", SpecialRequirement.VEGETARIAN))
        assertEquals(RecipeDetailStatus.EXCLUDED, assess("White Wine", SpecialRequirement.HALAL_FRIENDLY))
        assertEquals(RecipeDetailStatus.EXCLUDED, assess("Fromage Frais", SpecialRequirement.DAIRY_FREE))
    }

    private fun assess(name: String, requirement: SpecialRequirement) = SpecialRequirementEvaluator.evaluate(
        Recipe("alias", "Explicit classification fixture", ingredients = listOf(Ingredient(name))), setOf(requirement))
}
