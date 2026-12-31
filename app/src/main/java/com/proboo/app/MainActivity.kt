package com.proboo.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proboo.app.ui.*
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: MainModel by viewModels()
    private var destination by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) destination = intent.getStringExtra("route")
        splash.setKeepOnScreenCondition { model.profile.value == null }
        setContent {
            val profile by model.profile.collectAsStateWithLifecycle()
            profile?.let {
                ProTheme { Shell(model, it, destination) { destination = null } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destination = intent.getStringExtra("route")
    }

    override fun onStop() {
        model.pauseDashboard()
        com.proboo.app.widgets.WidgetUpdates.notifyChanged(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }
}
