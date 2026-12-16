package com.andsi.airlyrics.app

import android.content.Intent
import android.os.Bundle
import android.content.res.Configuration
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.andsi.airlyrics.app.viewmodel.MainViewModel
import com.andsi.airlyrics.core.model.AppEntryExtras
import com.andsi.airlyrics.ui.navigation.Page

class MainActivity : AppCompatActivity() {
    internal val mainViewModel: MainViewModel by viewModels {
        MainViewModel.factory(applicationContext)
    }
    internal lateinit var graph: MainGraph
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only on a fresh start: after a recreation the user may have moved on to another page.
        if (savedInstanceState == null) consumeOpenRequest(intent)
        graph = MainGraph(this, mainViewModel)
        graph.onCreate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeOpenRequest(intent)
    }

    /** Handles a request from the floating window's toolbar to open the floating settings page. */
    private fun consumeOpenRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(AppEntryExtras.OPEN_FLOATING_PAGE, false) != true) return
        intent.removeExtra(AppEntryExtras.OPEN_FLOATING_PAGE)
        mainViewModel.selectPage(Page.FLOATING)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::graph.isInitialized) graph.uiHost.onNightModeChanged()
    }

    override fun onNightModeChanged(mode: Int) {
        super.onNightModeChanged(mode)
        if (::graph.isInitialized) graph.uiHost.onNightModeChanged()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::graph.isInitialized) graph.uiHost.interactionUi.capture()
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        graph.onStart()
    }

    override fun onResume() {
        super.onResume()
        graph.onResume()
    }

    override fun onStop() {
        if (::graph.isInitialized) {
            graph.onStop()
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (::graph.isInitialized) {
            graph.onDestroy()
        }
        super.onDestroy()
    }
}
