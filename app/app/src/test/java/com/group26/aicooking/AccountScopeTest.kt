package com.group26.aicooking

import androidx.lifecycle.ViewModel
import com.group26.aicooking.account.AccountScopeViewModel
import org.junit.Assert.*
import org.junit.Test

class AccountScopeTest {
    private class Tracked : ViewModel() {
        var released = false
        override fun onCleared() { released = true }
    }
    @Test fun rotationRetainsScopeButLogoutAndSwitchReleaseOldViewModels() {
        val scopes = AccountScopeViewModel()
        val first = scopes.owner("a:1")
        val tracked = Tracked()
        first.viewModelStore.put("cooking", tracked)
        assertSame(first, scopes.owner("a:1"))
        assertFalse(tracked.released)
        val next = scopes.owner("b:2")
        assertTrue(tracked.released)
        assertNotSame(first, next)
        val second = Tracked()
        next.viewModelStore.put("cooking", second)
        scopes.clear()
        assertTrue(second.released)
        assertNotSame(next, scopes.owner("b:3"))
    }
}
