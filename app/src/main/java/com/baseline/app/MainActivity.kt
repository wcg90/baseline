package com.baseline.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.baseline.app.ui.BaselineApp
import com.baseline.app.ui.theme.BaselineTheme

class MainActivity : ComponentActivity() {
    private val requestedTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTab.value = intent?.getStringExtra(EXTRA_START_TAB)
        val container = (application as BaselineApplication).container
        setContent {
            BaselineTheme {
                BaselineApp(
                    container = container,
                    requestedTab = requestedTab.value,
                    onConsumedRequestedTab = { requestedTab.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_START_TAB)?.let { tab ->
            requestedTab.value = tab
        }
    }

    companion object {
        const val EXTRA_START_TAB = "com.baseline.app.extra.START_TAB"
    }
}
