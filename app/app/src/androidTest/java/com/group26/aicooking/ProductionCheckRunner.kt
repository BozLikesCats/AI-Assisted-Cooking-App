package com.group26.aicooking

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

/** Explicit opt-in; leaves normal production dependencies intact. No real-model test mode. */
class ProductionCheckRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        require(arguments?.getString("class") == "com.group26.aicooking.ProductionGatewayUiTest")
        require(arguments.getString("productionCheck") in setOf("manual", "offline"))
        super.onCreate(arguments)
    }
}
