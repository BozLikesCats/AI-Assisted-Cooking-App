package com.group26.aicooking.domain.usecase

import java.util.Collections
import java.util.Locale

internal enum class IngredientGroup {
    LAND_MEAT,
    PORK,
    FISH,
    SHELLFISH,
    KOSHER_FISH,
    NON_KOSHER_FISH,
    EGG,
    DAIRY,
    HONEY,
    ANIMAL_PRODUCT,
    BLOOD,
    ALCOHOL,
    ADDED_SUGAR,
    PROCESSED_MEAT,
    ROOT_VEGETABLE,
    PROTEIN_SOURCE,
}

internal data class IngredientClassification(
    val groups: Set<IngredientGroup>,
    val uncertainGroups: Set<IngredientGroup>,
    val recognized: Boolean,
)

internal object IngredientClassifier {
    private fun terms(vararg names: String) = Regex(
        "(?<![\\p{L}\\p{N}])(?:${names.joinToString("|") { Regex.escape(it) }})(?![\\p{L}\\p{N}])",
    )

    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val pork = terms("pork", "pig", "lard", "pork fat", "pork gelatin")
    private val usuallyPork = terms("bacon", "ham", "prosciutto", "pancetta", "lardon", "lardons")
    private val possiblyPork = terms("sausage", "sausages", "salami", "chorizo", "pepperoni", "hot dog", "hot dogs")
    private val otherMeatQualifier = terms("turkey", "beef", "chicken", "duck", "lamb", "vegan", "vegetarian", "plant based", "meat free")
    private val landMeat = terms(
        "beef", "veal", "lamb", "mutton", "chicken", "turkey", "duck", "goose",
        "rabbit", "venison", "goat meat", "meat", "mince", "ground beef",
    )
    private val processedMeat = terms(
        "bacon", "ham", "sausage", "sausages", "salami", "chorizo", "pepperoni",
        "prosciutto", "pancetta", "lardon", "lardons", "hot dog", "hot dogs", "corned beef", "deli meat",
        "smoked meat", "cured meat", "black pudding", "spam",
    )
    private val plantMeat = terms("vegan", "vegetarian", "plant based", "meat free", "soy sausage", "tofu sausage")
    private val fish = terms(
        "fish", "seafood", "salmon", "tuna", "cod", "haddock", "trout", "sardine",
        "sardines", "anchovy", "anchovies", "mackerel", "herring", "tilapia",
        "sea bass", "bass", "snapper", "pollock", "halibut", "flounder", "carp",
        "catfish", "eel", "shark", "sturgeon", "swordfish", "pilchard", "pilchards",
    )
    private val kosherFish = terms(
        "salmon", "tuna", "cod", "haddock", "trout", "sardine", "sardines",
        "anchovy", "anchovies", "mackerel", "herring", "tilapia", "sea bass",
        "bass", "snapper", "pollock", "halibut", "flounder", "carp",
    )
    private val nonKosherFish = terms("catfish", "eel", "shark", "sturgeon")
    private val shellfish = terms(
        "shrimp", "shrimps", "prawn", "prawns", "crab", "lobster", "crayfish",
        "scallop", "scallops", "oyster", "oysters", "mussel", "mussels",
        "clam", "clams", "squid", "octopus", "calamari", "abalone",
    )
    private val oysterMushrooms = terms("oyster mushroom", "oyster mushrooms")
    private val egg = terms("egg", "eggs", "egg white", "egg yolk", "mayonnaise", "mayo")
    private val dairy = terms(
        "milk", "cream", "butter", "cheese", "yogurt", "yoghurt", "ghee",
        "whey", "casein", "paneer", "curd", "buttermilk", "mascarpone",
        "parmesan", "mozzarella", "cheddar", "feta", "ricotta",
        "creme fraiche", "crème fraîche", "fromage frais", "parmigiano reggiano",
    )
    private val plantDairy = terms(
        "coconut milk", "coconut cream", "almond milk", "oat milk", "soy milk",
        "rice milk", "cashew milk", "plant milk", "plant based milk", "vegetable milk",
        "oat cream", "soy cream",
        "vegan cheese", "dairy free cheese", "peanut butter", "almond butter",
        "cocoa butter", "butter beans", "butternut squash",
    )
    private val honey = terms("honey")
    private val addedSugar = terms(
        "sugar", "syrup", "molasses", "treacle", "jaggery", "dextrose", "glucose",
        "fructose", "agave", "honey", "maple syrup", "sweetened",
    )
    private val alcohol = terms(
        "wine", "sherry", "beer", "ale", "lager", "rum", "vodka", "brandy",
        "whiskey", "whisky", "bourbon", "gin", "tequila", "sake", "mirin",
        "marsala", "champagne", "liqueur", "liquor", "cider",
    )
    private val vinegar = Regex(
        "(?<![\\p{L}])(?:(?:white|red|rice|apple) )?(?:(?:wine|cider|beer) )?vinegar(?![\\p{L}])",
    )
    private val nonAlcoholicDrink = Regex(
        "(?<![\\p{L}])(?:non alcoholic|alcohol free) (?:wine|beer|cider)(?![\\p{L}])",
    )
    private val ambiguousBeer = terms("ginger beer", "root beer")
    private val blood = terms("blood", "black pudding")
    private val roots = terms(
        "onion", "onions", "garlic", "potato", "potatoes", "sweet potato",
        "carrot", "carrots", "radish", "radishes", "turnip", "turnips",
        "beet", "beetroot", "ginger", "leek", "leeks", "shallot", "shallots",
        "scallion", "scallions", "spring onion", "spring onions", "challots",
    )
    private val legumes = terms(
        "bean", "beans", "lentil", "lentils", "chickpea", "chickpeas",
        "pea", "peas", "tofu", "tempeh", "edamame", "seitan", "soybean", "soybeans",
    )
    private val nutsAndSeeds = terms(
        "almond", "almonds", "peanut", "peanuts", "walnut", "walnuts",
        "cashew", "cashews", "pistachio", "pistachios", "hazelnut", "hazelnuts",
        "sesame", "chia", "pumpkin seed", "pumpkin seeds", "sunflower seed", "sunflower seeds", "pecan", "pecans",
    )
    private val lowProteinLegumes = terms("green bean", "green beans", "string bean", "string beans", "soy sauce")
    private val lowProteinAnimalFoods = terms("lard", "butter", "cream", "ghee")
    private val stock = terms("stock", "broth", "bouillon", "gravy")
    private val vegetableStock = terms("vegetable stock", "vegetable broth", "vegetarian stock", "vegan stock")
    private val complexFood = terms(
        "sauce", "dressing", "marinade", "seasoning", "flavouring", "flavoring",
        "emulsifier", "shortening", "margarine", "extract", "hotsauce",
    )
    private val sweetenedFood = terms("chocolate", "ketchup", "jam", "jelly", "cereal", "bread", "condensed milk")
    private val chocolate = terms("chocolate")
    private val explicitlyDairyFree = terms("vegan", "dairy free")
    private val animalDerived = terms("gelatin", "gelatine", "animal fat")
    private val uncertainAnimal = terms("rennet", "enzyme", "enzymes")
    private val proteinPowder = terms("protein powder", "protein isolate")
    private val sugarFree = terms("sugar free", "no added sugar", "unsweetened")
    private val sugarSnapPeas = terms("sugar snap pea", "sugar snap peas")
    // These pasta names can include egg; recognition must not certify an egg-free recipe.
    private val possiblyEggPasta = setOf("fettuccine", "spaghetti", "linguine pasta", "paccheri pasta", "lasagne sheets", "penne rigate")
    private val possiblyRootIngredient = setOf("fennel", "starch")
    // Exact names reviewed in the source-bound recipe fixtures; generic mixtures stay unknown.
    private val neutralIngredients = setOf(
        "tomato", "tomatoes", "apple", "apples", "lemon", "rice", "pasta",
        "spinach", "mushroom", "mushrooms", "eggplant", "oyster mushroom", "oyster mushrooms",
        "olive oil", "water", "salt", "pepper", "black pepper", "flour", "chamomile tea",
        "avocado", "banana", "basil", "basil leaves", "bay leaves", "black olives", "blackberries",
        "braeburn apples", "broccoli", "brussels sprouts", "celery", "cherry tomatoes", "chestnuts",
        "chopped tomatoes", "cinnamon", "coriander", "corn flour", "cornstarch", "cucumber",
        "lettuce", "lime", "mint", "mustard powder", "nutmeg", "parsley", "plain flour",
        "rapeseed oil", "raspberries", "red chilli", "red chilli flakes", "rosemary", "sage", "sweetcorn",
        "tomato puree", "truffle oil", "wild mushrooms", "wood ear mushrooms",
        // Exact single-ingredient names in the 793-recipe snapshot. Unspecified oils,
        // extracts, pastry, baking powder and composite sauces remain unverified.
        "vegetable oil", "sunflower oil", "extra virgin olive oil", "all purpose flour",
        "red pepper", "green pepper", "yellow pepper", "paprika", "smoked paprika",
        "lemon juice", "lime juice", "lemons", "orange", "thyme", "dried thyme",
        "cumin", "ground cumin", "cumin seeds", "ground cinnamon", "cinnamon stick",
        "bay leaf", "cardamom", "ground cardomom", "cilantro", "allspice", "ground allspice",
        "green chilli", "chilli", "chili powder", "chilli powder", "chilli flakes",
        "red pepper flakes", "cayenne pepper", "scotch bonnet", "jalapeno",
        "dill", "dried mint", "aubergine", "turmeric", "cabbage", "red cabbage",
        "desiccated coconut", "coconut", "tinned tomatos", "plum tomatoes", "passata",
        "sea salt", "kosher salt", "warm water", "oregano", "dried oregano", "courgettes",
        "chives", "pumpkin", "squash", "cloves", "strawberries", "cocoa", "cocoa powder",
        "ground nutmeg", "rocket", "coriander leaves", "ground coriander", "basmati rice",
        "jasmine rice", "bicarbonate of soda", "mango", "kale", "vanilla pod",
        "green olives", "saffron", "dried apricots", "raisins", "semolina", "star anise",
    )

    // The bundled catalogue repeats ingredient names across recipes and dietary checks.
    private val classifications = Collections.synchronizedMap(
        object : LinkedHashMap<String, IngredientClassification>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IngredientClassification>?) =
                size > 2048
        },
    )

    fun classify(ingredientName: String): IngredientClassification =
        classifications[ingredientName] ?: classifyUncached(ingredientName).also {
            classifications[ingredientName] = it
        }

    private fun classifyUncached(ingredientName: String): IngredientClassification {
        val name = separators.replace(ingredientName.lowercase(Locale.ROOT), " ").trim()
        val groups = mutableSetOf<IngredientGroup>()
        val uncertain = mutableSetOf<IngredientGroup>()
        if (name.isEmpty()) return IngredientClassification(groups, IngredientGroup.entries.toSet(), false)

        val isPlantMeat = plantMeat.containsMatchIn(name)
        val isProcessedMeat = processedMeat.containsMatchIn(name) && !isPlantMeat
        val isPork = (pork.containsMatchIn(name) && !isPlantMeat) ||
            (usuallyPork.containsMatchIn(name) && !otherMeatQualifier.containsMatchIn(name))
        val isLandMeat = (landMeat.containsMatchIn(name) && !isPlantMeat) || isProcessedMeat || isPork
        val seafoodRelevantName = oysterMushrooms.replace(name, " ")
        val isShellfish = shellfish.containsMatchIn(seafoodRelevantName)
        val isFish = fish.containsMatchIn(seafoodRelevantName) || isShellfish
        val isDairy = dairy.containsMatchIn(plantDairy.replace(name, " "))
        val isEgg = egg.containsMatchIn(name)
        val isHoney = honey.containsMatchIn(name)
        val isStock = stock.containsMatchIn(name)
        val isSauce = complexFood.containsMatchIn(name)

        if (isPork) groups += IngredientGroup.PORK
        if (isLandMeat) groups += IngredientGroup.LAND_MEAT
        if (isProcessedMeat) groups += IngredientGroup.PROCESSED_MEAT
        if (isFish) groups += IngredientGroup.FISH
        if (isShellfish) groups += IngredientGroup.SHELLFISH
        if (kosherFish.containsMatchIn(name)) groups += IngredientGroup.KOSHER_FISH
        if (nonKosherFish.containsMatchIn(name)) groups += IngredientGroup.NON_KOSHER_FISH
        if (isEgg) groups += IngredientGroup.EGG
        if (isDairy) groups += IngredientGroup.DAIRY
        if (isHoney) groups += IngredientGroup.HONEY
        if (name in possiblyEggPasta) uncertain += IngredientGroup.EGG
        if (name in possiblyRootIngredient) uncertain += IngredientGroup.ROOT_VEGETABLE
        if (animalDerived.containsMatchIn(name) && !isPlantMeat) groups += IngredientGroup.ANIMAL_PRODUCT
        if (blood.containsMatchIn(name)) groups += IngredientGroup.BLOOD
        val alcoholRelevantName = ambiguousBeer.replace(
            nonAlcoholicDrink.replace(vinegar.replace(name, " "), " "), " ",
        )
        if (alcohol.containsMatchIn(alcoholRelevantName)) {
            groups += IngredientGroup.ALCOHOL
        }
        if (addedSugar.containsMatchIn(sugarSnapPeas.replace(name, " ")) &&
            !sugarFree.containsMatchIn(name)) {
            groups += IngredientGroup.ADDED_SUGAR
        }
        if (roots.containsMatchIn(name)) groups += IngredientGroup.ROOT_VEGETABLE
        if ((isLandMeat && !isStock && !lowProteinAnimalFoods.containsMatchIn(name)) ||
            (isFish && !isSauce && !isStock) || isEgg ||
            (isDairy && !lowProteinAnimalFoods.containsMatchIn(name)) ||
            (legumes.containsMatchIn(name) && !lowProteinLegumes.containsMatchIn(name)) ||
            nutsAndSeeds.containsMatchIn(name) || proteinPowder.containsMatchIn(name)
        ) {
            groups += IngredientGroup.PROTEIN_SOURCE
        }

        if (isStock && !isLandMeat && !isFish && !vegetableStock.containsMatchIn(name)) {
            uncertain += setOf(IngredientGroup.LAND_MEAT, IngredientGroup.PORK, IngredientGroup.FISH)
        }
        if (isSauce) {
            uncertain += setOf(
                IngredientGroup.LAND_MEAT, IngredientGroup.PORK, IngredientGroup.FISH,
                IngredientGroup.DAIRY, IngredientGroup.ADDED_SUGAR, IngredientGroup.ALCOHOL,
            )
        }
        if (possiblyPork.containsMatchIn(name) && !isPork &&
            !otherMeatQualifier.containsMatchIn(name)) {
            uncertain += IngredientGroup.PORK
        }
        if (sweetenedFood.containsMatchIn(name) && !sugarFree.containsMatchIn(name)) {
            uncertain += IngredientGroup.ADDED_SUGAR
        }
        if (chocolate.containsMatchIn(name) && !explicitlyDairyFree.containsMatchIn(name)) {
            uncertain += IngredientGroup.DAIRY
        }
        if (animalDerived.containsMatchIn(name) && !isPork) uncertain += IngredientGroup.PORK
        if (uncertainAnimal.containsMatchIn(name)) {
            uncertain += setOf(IngredientGroup.LAND_MEAT, IngredientGroup.PORK, IngredientGroup.FISH)
        }
        if (proteinPowder.containsMatchIn(name)) {
            uncertain += setOf(IngredientGroup.DAIRY, IngredientGroup.ANIMAL_PRODUCT)
        }
        if (ambiguousBeer.containsMatchIn(name)) uncertain += IngredientGroup.ALCOHOL
        if (sugarFree.containsMatchIn(name)) uncertain -= IngredientGroup.ADDED_SUGAR
        if (isFish && !isShellfish && IngredientGroup.KOSHER_FISH !in groups &&
            IngredientGroup.NON_KOSHER_FISH !in groups) {
            uncertain += IngredientGroup.KOSHER_FISH
        }
        if (name == "seafood") uncertain += IngredientGroup.SHELLFISH
        val recognized = groups.isNotEmpty() || uncertain.isNotEmpty() || name in neutralIngredients ||
            isPlantMeat || plantDairy.containsMatchIn(name) || vegetableStock.containsMatchIn(name) ||
            vinegar.containsMatchIn(name) || nonAlcoholicDrink.containsMatchIn(name) || sugarSnapPeas.containsMatchIn(name)
        return IngredientClassification(groups, uncertain, recognized)
    }
}
