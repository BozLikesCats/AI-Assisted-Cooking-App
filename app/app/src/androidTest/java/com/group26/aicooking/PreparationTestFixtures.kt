package com.group26.aicooking

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

/** Terminal response for cooking-focused tests: no request reaches DNS, a socket or a provider. */
internal fun emptyChecklistResponse(chain: Interceptor.Chain): Response = Response.Builder()
    .request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Offline preparation fixture")
    .body("""{"model":"offline-preparation","choices":[{"finish_reason":"stop","message":{"content":"{\"tasks\":[]}"}}]}"""
        .toResponseBody("application/json".toMediaType())).build()
