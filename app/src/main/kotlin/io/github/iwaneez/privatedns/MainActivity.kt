package io.github.iwaneez.privatedns

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.iwaneez.privatedns.ui.App

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        confirmWidget()
        setContent { App(viewModel = viewModel) }
    }

    /**
     * The launcher opens the app as the widget's settings screen (hold the widget, then "Settings").
     * Nothing has to be chosen, so the widget is confirmed straight away.
     */
    private fun confirmWidget() {
        if (intent?.action != AppWidgetManager.ACTION_APPWIDGET_CONFIGURE) return
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    override fun onResume() {
        super.onResume()
        Setup.appVisible = true
        viewModel.refresh(force = true)
    }

    override fun onPause() {
        Setup.appVisible = false
        super.onPause()
    }
}
