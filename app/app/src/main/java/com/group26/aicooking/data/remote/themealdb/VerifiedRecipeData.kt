package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import java.security.MessageDigest

/** Reviewed source facts only; never supplies recipes when a network lookup fails. */
object VerifiedRecipeData {
    const val VERSION = RECIPE_SUPPLEMENT_VERSION
    data class Entry(val id: String, val fingerprint: String, val minutes: Int? = null, val support: RecipeSupport)

    private fun fact(url: String, checkedOn: String, note: String) = RecipeFactSource(url, checkedOn, note)

    private val source52855 = fact("https://www.bbcgoodfood.com/recipes/banana-pancakes", "2026-10-30",
        "Publisher totalTime 10 minutes. Original fact record rechecked against the publisher; fingerprint unchanged.")
    private val source52959 = fact("https://www.bbcgoodfood.com/recipes/baked-salmon-fennel-tomatoes", "2026-10-30",
        "Publisher totalTime 45 minutes. Original fact record rechecked against the publisher; fingerprint unchanged.")
    private val source52835 = fact("https://www.bbcgoodfood.com/recipes/fettucine-alfredo", "2026-10-30",
        "Publisher totalTime 25 minutes. Clotted cream, butter, cornflour, parmesan and 250g pasta amounts match; source permits parsley garnish.")
    private val source52837 = fact("https://www.bbcgoodfood.com/recipes/pilchard-puttanesca", "2026-10-30",
        "Publisher totalTime 20 minutes. Method matches including the pilchards and their tomato sauce; 300g pasta, 425g pilchards and 70g olives match. Publisher explicitly categorizes this recipe as Spicy tomato pasta.")
    private val source52838 = fact("https://www.bbcgoodfood.com/recipes/venetian-duck-ragu", "2026-10-30",
        "Publisher totalTime 165 minutes. Four duck legs, 250ml wine, 800g tomatoes and 600g pasta match; the method makes stock from the cube. No extra waiting stage.")
    private val source52839 = fact("https://www.bbcgoodfood.com/recipes/chilli-prawn-linguine", "2026-10-30",
        "Publisher totalTime 35 minutes. 280g pasta, 24 prawns, peas and dressing match. The method uses lime dressing; the source clarifies juice as well as zest.")
    private val source52842 = fact("https://www.bbcgoodfood.com/recipes/broccoli-stilton-soup", "2026-10-30",
        "Publisher totalTime 45 minutes. Same soup method and quantities; TheMealDB selects the vegetable-stock option explicitly allowed by the publisher. Nutrition withheld: publisher permits alternative stocks/blue cheese and does not specify the nutritional variant.")
    private val source52844 = fact("https://www.bbcgoodfood.com/recipes/classic-lasagne", "2026-10-30",
        "Publisher totalTime 75 minutes. Amounts match the publisher, including 500g fresh lasagne, 400ml creme fraiche and 500g beef; the full method matches.")
    private val source52846 = fact("https://www.bbcgoodfood.com/recipes/chicken-mushroom-hot-pot", "2026-10-30",
        "Publisher totalTime 60 minutes. Full hot-pot method matches; publisher total starts with cooked chicken, as explicitly required in the TheMealDB method. Nutrition withheld: TheMealDB lists sweetcorn while the publisher uses a variable mixed-vegetable handful.")
    private val source52848 = fact("https://www.bbcgoodfood.com/recipes/bean-sausage-hotpot", "2026-10-30",
        "Publisher totalTime 45 minutes. Full sausage-hotpot method and its cooking stages match. Nutrition withheld: one jar of sauce has no size and cannot be matched to the publisher homemade sauce quantity.")
    private val source52864 = fact("https://www.bbcgoodfood.com/recipes/mushroom-chestnut-rotolo", "2026-10-30",
        "Publisher totalTime 100 minutes. Full rotolo method matches, including mushroom soaking, cooking and assembly; source specifies vegan ingredients. Nutrition withheld: olive oil is present in the method but its total amount is omitted from the TheMealDB ingredient table; vegan qualifications are also absent there.")
    private val source52866 = fact("https://www.bbcgoodfood.com/recipes/creamy-squash-linguine", "2026-10-30",
        "Publisher totalTime 65 minutes. 350g squash, 350g linguine, three garlic cloves and 3 tbsp oil match; full method matches.")
    private val source52867 = fact("https://www.bbcgoodfood.com/recipes/veggie-chilli", "2026-10-30",
        "Publisher totalTime 32 minutes. Full vegetable-chilli method matches; ingredients use ready-roasted vegetables and ready-to-eat grain pouch. Nutrition withheld: TheMealDB does not specify that the kidney beans include the publisher chilli sauce.")
    private val source52884 = fact("https://www.bbcgoodfood.com/recipes/lancashire-hotpot", "2026-10-30",
        "Publisher totalTime 120 minutes. Lamb, kidney, potato and other quantities match. The source explicitly permits butter and chicken stock, as selected in TheMealDB. Nutrition withheld: publisher nutrition does not identify its fat/stock alternative.")
    private val source52885 = fact("https://www.bbcgoodfood.com/recipes/bubble-squeak", "2026-10-30",
        "Publisher totalTime 30 minutes. Same pan method; publisher total starts with cooked leftover potatoes and sprouts/cabbage, not their prior cooking. Nutrition withheld: fat and vegetable alternatives and unspecified cooked ingredient state prevent exact nutritional correspondence.")
    private val source52893 = fact("https://www.bbcgoodfood.com/recipes/apple-blackberry-crumble", "2026-10-30",
        "Publisher totalTime 35 minutes. The crumble preparation and timed cooking stages match. Only total time is retained; the 5g berry discrepancy does not alter the published method. Nutrition withheld: TheMealDB has 120g blackberries; publisher has 115g. Ice cream is an unquantified accompaniment.")
    private val source52960 = fact("https://www.bbcgoodfood.com/recipes/salmon-avocado-cucumber-salad", "2026-10-30",
        "Publisher totalTime 18 minutes. Full salad/frying method matches; 400g salmon, avocado and cucumber preparation match. Nutrition withheld: TheMealDB specifies spinach while the publisher uses mixed salad leaves.")

    val entries = listOf(
        Entry("themealdb-52855", "d172722ef01cf4e4607b4fa7de88bc0a4441c9a97489c34c3a16a7a5daed9189",
            minutes = 10,
            support = RecipeSupport(
                timeSource = source52855,
                nutrition = RecipeNutrition(243.0, 9.0, 2.0,
                    "2 pancakes with half the listed pecans and raspberries", source52855),
                flavors = mapOf("Sweet" to
                    fact("https://www.themealdb.com/meal/52855", "2026-10-30", "The source explicitly labels this recipe Sweet.")),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52959", "7de909df34b40816a786b7d2450542fdf1bb0ce1509c39f75ca86140032f4bab",
            minutes = 45,
            support = RecipeSupport(
                timeSource = source52959,
                nutrition = RecipeNutrition(398.0, 37.0, 2.0,
                    "Half the recipe, including one 175g salmon fillet; extra sides excluded", source52959),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52771", "e1e0cb89d93aeadbe4ebee6149e3e59d72e67ac1d97d8179d980806d4dc408e5",
            support = RecipeSupport(
                flavors = mapOf("Spicy" to
                    fact("https://www.themealdb.com/meal/52771", "2026-10-30", "The source title explicitly describes this dish as Spicy.")),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52949", "5fe389e752e082ba31e3fc18af13e1ffbcb321fd0ff7f22ed1590df65d94b894",
            support = RecipeSupport(
                flavors = listOf("Sweet", "Sour").associateWith {
                    fact("https://www.themealdb.com/meal/52949", "2026-10-30", "The source title explicitly describes this dish as Sweet and Sour.")
                },
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52954", "7262632a8b9f865902507f58db1863610fab82fd8671b187246d5d31788c8eb5",
            support = RecipeSupport(
                flavors = mapOf("Sour" to
                    fact("https://www.themealdb.com/meal/52954", "2026-10-30", "The source title explicitly says Sour; Hot is not interpreted as a Spicy label.")),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52835", "92aa3716bf799c265cbd34deea30db374d49617034481567e422ab5fdf5293db",
            minutes = 25,
            support = RecipeSupport(
                timeSource = source52835,
                nutrition = RecipeNutrition(898.0, 23.0, 3.0,
                    "One third of the recipe; optional parsley garnish.", source52835),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52837", "90dd4826c59e51e09c5deef229241ce86ccfc126f587f5c052c567cea6637003",
            minutes = 20,
            support = RecipeSupport(
                timeSource = source52837,
                nutrition = RecipeNutrition(510.0, 28.0, 4.0,
                    "One quarter of the pasta, pilchards and sauce; source parmesan garnish.", source52837),
                flavors = mapOf("Spicy" to source52837),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52838", "94facbaa7c3fc5977a662923bea2af136648249d82a97ac204962160b06c8d3e",
            minutes = 165,
            support = RecipeSupport(
                timeSource = source52838,
                nutrition = RecipeNutrition(505.0, 30.0, 6.0,
                    "One sixth of the duck ragu and 600g pasta recipe; source parmesan garnish.", source52838),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52839", "e07252e725ebd8484b6e76b86aed178d46394a88dde61eb193075a1b0223f6c4",
            minutes = 35,
            support = RecipeSupport(
                timeSource = source52839,
                nutrition = RecipeNutrition(237.0, 14.0, 6.0,
                    "One sixth of the recipe with lime dressing; source serving accompaniments are not separately estimated.", source52839),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52842", "b59123b73c783ae15d74b81e97a942d1c41a7f6fe96e0366637a614ebe8629ce",
            minutes = 45,
            support = RecipeSupport(
                timeSource = source52842,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52844", "9bde4e1725fdd35b5b52b30055771263bfd20024e7dd0061bec918b97895c8a2",
            minutes = 75,
            support = RecipeSupport(
                timeSource = source52844,
                nutrition = RecipeNutrition(844.0, 37.0, 6.0,
                    "One sixth of the lasagne made with the listed bacon, beef, creme fraiche and cheeses.", source52844),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52846", "c34e4c96d5614cfbe36ca02f8f17ab1d17f0ac6d68aa94d5a9be778c94bb42da",
            minutes = 60,
            support = RecipeSupport(
                timeSource = source52846,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52848", "97ab6e3ed8674a26533f80502fc1199be943bfadf2026fc2053b0161eba756e3",
            minutes = 45,
            support = RecipeSupport(
                timeSource = source52848,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52864", "a52a576fa1f125c9ff28fb6cfe36ad75090dca16a20d6fdb9a5b44d794014072",
            minutes = 100,
            support = RecipeSupport(
                timeSource = source52864,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52866", "cd9b5113142184f8590ee131c6ca79580fa321d8f1d7629d9a1d1665e15ddb21",
            minutes = 65,
            support = RecipeSupport(
                timeSource = source52866,
                nutrition = RecipeNutrition(441.0, 12.0, 4.0,
                    "One quarter of the linguine and squash recipe with sage.", source52866),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52867", "63fbd51c6be52ca85cd3d49edd3c52694100cc92987d55559c3d77634049413f",
            minutes = 32,
            support = RecipeSupport(
                timeSource = source52867,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52884", "c7b3f91305b417e98cb31e653e39b1e2d86aa4da702bab534a4fb9d81d32218f",
            minutes = 120,
            support = RecipeSupport(
                timeSource = source52884,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52885", "85be60e1d9d4d3691842b5dfb0b53f67233e585fb69bb0bf09b035f34e85fe55",
            minutes = 30,
            support = RecipeSupport(
                timeSource = source52885,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52893", "80566d4ef8a0b634b96b494a445583ead94c5ea94bbb642801ceceafe2b2c035",
            minutes = 35,
            support = RecipeSupport(
                timeSource = source52893,
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52960", "7f4b3d27e1bb979a9137aa426732255a20079aeb6a54382fdb1152b1fe6c7619",
            minutes = 18,
            support = RecipeSupport(
                timeSource = source52960,
                version = VERSION, status = SupplementStatus.VERIFIED)),
    ).associateBy { it.id }

    fun enrich(recipe: Recipe): Recipe {
        val entry = entries[recipe.id] ?: return recipe
        return if (fingerprint(recipe) == entry.fingerprint) recipe.copy(minutes = entry.minutes, support = entry.support)
        else recipe.copy(minutes = null, support = RecipeSupport(version = VERSION, status = SupplementStatus.STALE))
    }

    /** Length framing preserves null/empty distinctions and binds flavour evidence to title/tags too. */
    fun fingerprint(recipe: Recipe): String {
        val fields = listOf(recipe.id, recipe.title, recipe.sourceUrl, recipe.rawInstructions, recipe.tags.size.toString()) +
            recipe.tags + recipe.ingredients.size.toString() + recipe.ingredients.flatMap { listOf(it.name, it.amount) }
        val digest = MessageDigest.getInstance("SHA-256")
        for (field in fields) {
            val bytes = field?.toByteArray(Charsets.UTF_8)
            digest.update("${bytes?.size ?: -1}:".toByteArray(Charsets.UTF_8))
            if (bytes != null) digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
