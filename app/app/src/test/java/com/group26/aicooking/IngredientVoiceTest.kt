package com.group26.aicooking

import com.group26.aicooking.ai.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.usecase.matchesIngredientAddCommand
import com.group26.aicooking.ui.whatcanicook.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlinx.serialization.json.*

class IngredientVoiceTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun commandsRequireNativeExplicitMatchingNamesAndPreserveNegation() {
        assertTrue(matchesIngredientAddCommand("请添加番茄和鸡蛋", listOf("番茄", "鸡蛋"), "zh-CN"))
        assertTrue(matchesIngredientAddCommand("Add tomatoes and eggs", listOf("tomato", "egg"), "en-US"))
        assertFalse(matchesIngredientAddCommand("不要添加番茄", listOf("番茄"), "zh-CN"))
        assertFalse(matchesIngredientAddCommand("Add no eggs", listOf("no eggs"), "en-US"))
        assertFalse(matchesIngredientAddCommand("I would like soup", listOf("tomato"), "en-US"))
        assertFalse(matchesIngredientAddCommand("Add tomatoes", listOf("milk"), "en-US"))
        assertFalse(matchesIngredientAddCommand("添加番茄", listOf("番茄"), "en-US"))
    }

    private fun reply(request: AiRequest, vararg names: Pair<String, String>) = AiReply(
        1, request.requestId, request.operation, request.promptVersion, request.context, "test", "stop",
        buildJsonObject { putJsonArray("ingredients") { names.forEach { (name, display) ->
            add(buildJsonObject { put("name", name); put("displayName", display) })
        } } })

    @Test fun chineseProposalsWaitForApprovalAndCorrectionsReplaceTheProposal() = runBlocking {
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                assertEquals("zh-CN", request.input.getValue("language").jsonPrimitive.content)
                return when (request.input.getValue("transcript").jsonPrimitive.content) {
                    "请添加番茄" -> reply(request, "tomato" to "番茄")
                    "改成鸡蛋" -> {
                        assertEquals(listOf("洋葱", "土豆"), request.input.getValue("previousIngredients").jsonArray.map { it.jsonPrimitive.content })
                        reply(request, "egg" to "鸡蛋")
                    }
                    else -> reply(request, "onion" to "洋葱", "potato" to "土豆")
                }
            }
        }
        val vm = IngredientsViewModel(client, DemoRecipeDataSource())
        vm.setVoiceLanguage("zh-CN")
        vm.onEvent(IngredientsEvent.VoiceTranscript("请添加番茄"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.approved == true } }
        assertEquals(listOf("tomato"), vm.state.value.ingredients)
        assertEquals("请添加番茄", vm.state.value.voiceTurn!!.text)
        assertEquals(listOf("番茄"), vm.state.value.voiceTurn!!.displayNames)
        vm.onEvent(IngredientsEvent.VoiceTranscript("我想喝汤"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.displayNames == listOf("洋葱", "土豆") } }
        assertEquals(listOf("tomato"), vm.state.value.ingredients)
        vm.onEvent(IngredientsEvent.VoiceTranscript("改成鸡蛋"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.displayNames == listOf("鸡蛋") } }
        vm.onEvent(IngredientsEvent.ApproveVoiceIngredients)
        vm.onEvent(IngredientsEvent.ApproveVoiceIngredients)
        assertEquals(listOf("tomato", "egg"), vm.state.value.ingredients)
    }

    @Test fun transcriptIsAvailableBeforeAiAndSurvivesNetworkFailure() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                gate.await()
                throw AiFailure("NETWORK", "The request failed. Your input is kept.", true)
            }
        }
        val vm = IngredientsViewModel(client, DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.VoiceTranscript("I have tomatoes"))
        assertEquals("I have tomatoes", vm.state.value.voiceTurn!!.text)
        assertTrue(vm.state.value.voiceTurn!!.processing)
        assertTrue(vm.aiState.value.running)
        vm.onEvent(IngredientsEvent.ApproveVoiceIngredients)
        assertTrue(vm.state.value.ingredients.isEmpty())
        gate.complete(Unit)
        withTimeout(1000) { vm.aiState.first { it.error != null } }
        assertEquals("I have tomatoes", vm.state.value.voiceTurn!!.text)
        assertTrue(vm.state.value.ingredients.isEmpty())
    }

    @Test fun consecutiveMessagesKeepEachTranscriptAndAiReplyInOrder() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                val text = request.input.getValue("transcript").jsonPrimitive.content
                if (text == "Add eggs") gate.await()
                return if (text == "Add tomato") reply(request, "tomato" to "tomato")
                    else reply(request, "egg" to "eggs")
            }
        }
        val vm = IngredientsViewModel(client, DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomato"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.approved == true } }
        val firstTurn = vm.state.value.voiceTurn!!
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add eggs"))
        assertEquals(listOf("Add tomato", "Add eggs"), vm.state.value.voiceTurns.map { it.text })
        assertEquals(firstTurn, vm.state.value.voiceTurns.first())
        assertTrue(vm.state.value.voiceTurn!!.processing)
        gate.complete(Unit)
        withTimeout(1000) { vm.state.first { it.voiceTurn?.approved == true } }
        assertEquals(firstTurn, vm.state.value.voiceTurns.first())
        assertEquals(listOf(listOf("tomato"), listOf("eggs")), vm.state.value.voiceTurns.map { it.displayNames })
        assertTrue(vm.state.value.voiceTurns.all { it.approved && !it.processing })
        assertEquals(listOf("tomato", "egg"), vm.state.value.ingredients)
        vm.startIngredientSession()
        assertTrue(vm.state.value.voiceTurns.isEmpty())
    }

    @Test fun wrongLanguageIsRejectedAndLanguageChangeDiscardsOldAiReply() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                calls++
                gate.await()
                return reply(request, "tomato" to "tomato")
            }
        }
        val vm = IngredientsViewModel(client, DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.VoiceTranscript("请添加番茄"))
        assertEquals(0, calls)
        assertEquals(IngredientMessage.Resource(R.string.cookie_english_only), vm.state.value.message)
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomato"))
        assertEquals(1, calls)
        vm.setVoiceLanguage("zh-CN")
        gate.complete(Unit)
        assertNull(vm.state.value.voiceTurn)
        assertTrue(vm.state.value.ingredients.isEmpty())
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomato"))
        assertEquals(1, calls)
        assertEquals(IngredientMessage.Resource(R.string.cookie_chinese_only), vm.state.value.message)
    }

    @Test fun parserRejectsForeignLanguageDisplayNames() {
        val request = AiRequest(operation = "interpretIngredients", promptVersion = INGREDIENT_VOICE_PROMPT_VERSION,
            context = AiContext(inputRevision = 1), input = buildJsonObject {})
        for ((language, display) in listOf("zh-CN" to "tomato", "en-US" to "番茄", "zh-CN" to "番茄 tomato")) {
            assertThrows(AiFailure::class.java) { AiResponseParser.voiceIngredients(reply(request, "tomato" to display), language) }
        }
    }

    @Test fun newSessionDiscardsAnOldReplyEvenWhenTheProviderIgnoresCancellation() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gate.await() }
                return reply(request, "tomato" to "tomato")
            }
        }
        val vm = IngredientsViewModel(client, DemoRecipeDataSource())
        vm.startIngredientSession()
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomato"))
        assertTrue(vm.aiState.value.running)
        vm.startIngredientSession()
        gate.complete(Unit)
        assertFalse(vm.aiState.value.running)
        assertNull(vm.state.value.voiceTurn)
        assertTrue(vm.state.value.ingredients.isEmpty())
    }

    @Test fun reopeningResetsTheConversationAndMergesOnlyNewIngredientNames() = runBlocking {
        val requests = mutableListOf<AiRequest>()
        val client = object : AiGatewayClient by FixedAiGatewayClient() {
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                requests += request
                return if (requests.size == 1) reply(request, "tomatoes" to "tomatoes", "aubergine" to "aubergine")
                else reply(request, "tomato" to "tomato", "eggplant" to "eggplant", "egg" to "egg")
            }
        }
        val saved = com.group26.aicooking.domain.model.UserPreferences(flavors = setOf("Spicy"))
        val vm = IngredientsViewModel(client, DemoRecipeDataSource(), saved)
        vm.startIngredientSession()
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomatoes and aubergine"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.approved == true } }
        vm.onEvent(IngredientsEvent.Description("unfinished draft"))
        vm.startIngredientSession()
        assertNull(vm.state.value.voiceTurn)
        assertNull(vm.state.value.candidates)
        assertEquals("", vm.state.value.description)
        assertEquals(listOf("tomatoes", "aubergine"), vm.state.value.ingredients)
        vm.onEvent(IngredientsEvent.VoiceTranscript("Add tomato, eggplant and egg"))
        withTimeout(1000) { vm.state.first { it.voiceTurn?.approved == true } }
        assertEquals(listOf("tomatoes", "aubergine", "egg"), vm.state.value.ingredients)
        assertEquals(listOf("egg"), vm.state.value.voiceTurn!!.added)
        assertTrue(requests.all { it.input.getValue("previousIngredients").jsonArray.isEmpty() })
        assertEquals(saved, vm.state.value.savedPreferences)
    }
}
