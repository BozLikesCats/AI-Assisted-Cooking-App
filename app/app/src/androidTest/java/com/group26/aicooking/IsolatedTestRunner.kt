package com.group26.aicooking

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import com.group26.aicooking.data.remote.themealdb.TheMealDbRecipeDataSource

/** Installs all substitutes before any Activity. A missing bundle fails closed. */
class IsolatedTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        val dependencies = if (arguments?.getString("onlineRecipes") == "true")
            AppDependencies.fixed(TheMealDbRecipeDataSource()) else AppDependencies.fixed()
        AppDependencyProvider.installForTests(dependencies)
        check(!AppDependencyProvider.current().realDevices)
        super.onCreate(arguments)
    }
    override fun finish(resultCode: Int, results: Bundle?) {
        AppDependencyProvider.clearTests()
        super.finish(resultCode, results)
    }
}
