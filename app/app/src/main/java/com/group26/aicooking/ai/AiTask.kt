package com.group26.aicooking.ai

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlinx.serialization.json.jsonPrimitive

internal const val AI_USAGE_NOTICE = "If the request reached the service, usage may have occurred; no automatic retry."

data class AiTaskState(
    val running: Boolean = false,
    val requestId: String? = null,
    val retryOfRequestId: String? = null,
    val error: String? = null,
    val failedInput: String? = null,
    val canRetry: Boolean = false,
)
data class AiAttemptRecord(val requestId: String, val retryOfRequestId: String?, val operation: String,
    val outcome: String, val elapsedMs: Long = 0, val model: String? = null, val usage: AiUsage? = null)

/** Per-page request identity only; business data stays in its existing ViewModel. */
class AiTask(private val scope: CoroutineScope, private val client: AiGatewayClient) {
    private val mutable = MutableStateFlow(AiTaskState())
    val state = mutable.asStateFlow()
    private val records = MutableStateFlow<List<AiAttemptRecord>>(emptyList())
    val attempts = records.asStateFlow()
    private var generation = 0L
    private var job: Job? = null
    private var retry: (() -> Unit)? = null
    private var pageGeneration = 0L

    fun enterPage(): () -> Unit {
        val page = ++pageGeneration
        invalidate()
        return {
            if (page == pageGeneration) {
                pageGeneration++
                invalidate(if (state.value.running) "Request interrupted. Your current input is kept." else null)
            }
        }
    }

    fun invalidate(message: String? = null) {
        val interrupted = state.value.running
        generation++
        job?.cancel(); job = null; retry = null
        mutable.value = AiTaskState(error = message?.let { if (interrupted) "$it $AI_USAGE_NOTICE" else it })
    }

    fun invalidateRetry() {
        retry = null
        mutable.value = mutable.value.copy(canRetry = false)
    }

    fun retry() { retry?.invoke() }

    fun start(request: AiRequest, current: () -> Boolean, retryValid: () -> Boolean = current,
        recover: ((AiFailure) -> Boolean)? = null, accept: (AiReply) -> Unit) {
        if (mutable.value.running) return
        invalidate()
        val identity = generation
        fun run(attempt: AiRequest, second: Boolean) {
            if (identity != generation || !current()) return
            retry = null
            mutable.value = AiTaskState(true, attempt.requestId, attempt.retryOfRequestId)
            val started = System.nanoTime()
            records.value = records.value + AiAttemptRecord(attempt.requestId, attempt.retryOfRequestId, attempt.operation, "STARTED")
            fun record(outcome: String, reply: AiReply? = null) {
                records.value = records.value.map { if (it.requestId == attempt.requestId) it.copy(outcome = outcome,
                    elapsedMs = (System.nanoTime() - started) / 1_000_000, model = reply?.model, usage = reply?.usage) else it }
            }
            job = scope.launch {
                try {
                    val reply = when (attempt.operation) {
                        "extractIngredients" -> client.extractIngredients(attempt)
                        "interpretIngredients" -> client.interpretIngredients(attempt)
                        "prepareRecipe" -> client.prepareRecipe(attempt)
                        "askCooking" -> client.askCooking(attempt)
                        "prepareChecklist" -> client.prepareChecklist(attempt)
                        else -> throw AiFailure("OPERATION", "Unsupported W6 operation.")
                    }
                    if (identity != generation || !current()) { record("DISCARDED_LATE", reply); return@launch }
                    AiResponseParser.validateEnvelope(reply, attempt)
                    accept(reply)
                    record("ACCEPTED", reply)
                    mutable.value = mutable.value.copy(running = false)
                } catch (e: CancellationException) { record("CANCELLED_USAGE_UNCONFIRMED"); throw e }
                catch (e: Exception) {
                    record((e as? AiFailure)?.code ?: "FAILED")
                    if (identity != generation || !current()) return@launch
                    val failure = e as? AiFailure ?: AiFailure("NETWORK", "The request failed. Your input is kept.", true)
                    if (recover?.invoke(failure) == true) {
                        mutable.value = mutable.value.copy(running = false, error = null, canRetry = false)
                        return@launch
                    }
                    val mayRetry = !second && failure.retryable && retryValid()
                    mutable.value = mutable.value.copy(running = false, error = failure.message,
                        failedInput = attempt.input["question"]?.jsonPrimitive?.content, canRetry = mayRetry)
                    if (mayRetry) retry = {
                        if (identity == generation && current() && retryValid() && !mutable.value.running) {
                            run(request.copy(requestId = UUID.randomUUID().toString(), retryOfRequestId = request.requestId), true)
                        } else invalidateRetry()
                    }
                }
            }
        }
        run(request, false)
    }
}
