package com.moneytracker.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moneytracker.app.ui.navigation.MoneyTrackerRoot
import com.moneytracker.app.ui.theme.MoneyTrackerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {

    private val _pendingNavRoute = MutableStateFlow<String?>(null)
    val pendingNavRoute: StateFlow<String?> = _pendingNavRoute.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleNavIntent(intent)
        val container = (application as MoneyTrackerApp).container

        setContent {
            MoneyTrackerTheme {
                MoneyTrackerRoot(
                    container = container,
                    pendingNavRoute = pendingNavRoute,
                    onRouteConsumed = { _pendingNavRoute.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavIntent(intent)
    }

    private fun handleNavIntent(intent: Intent?) {
        val route = intent?.getStringExtra(EXTRA_NAV_ROUTE)?.trim()?.takeIf { it.isNotEmpty() }
        if (route != null) {
            _pendingNavRoute.value = route
            intent.removeExtra(EXTRA_NAV_ROUTE)
        }
    }

    companion object {
        const val EXTRA_NAV_ROUTE = "extra_nav_route"
    }
}
