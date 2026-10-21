package com.group26.aicooking

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

/** Installs all substitutes before any Activity. A missing bundle fails closed. */
class IsolatedTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        AppDependencyProvider.installForTests(AppDependencies.fixed())
        check(!AppDependencyProvider.current().realDevices)
        super.onCreate(arguments)
    }
    override fun finish(resultCode: Int, results: Bundle?) {
        AppDependencyProvider.clearTests()
        super.finish(resultCode, results)
    }
}
