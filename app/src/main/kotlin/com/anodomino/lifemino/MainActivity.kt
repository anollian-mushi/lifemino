package com.anodomino.lifemino

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import com.anodomino.lifemino.ui.AppContent
import com.anodomino.lifemino.work.Links

class MainActivity : FragmentActivity() {
    /** A page asked for by a notification or widget. */
    val asked = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) asked.value = route(intent)
        setContent { AppContent(App.of(this).core, asked) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); asked.value = route(intent) }

    private fun route(intent: Intent?) = intent?.getStringExtra(Links.ROUTE)?.takeIf { it.length < 200 }

    /** Keeps a page out of screenshots and the list of recent apps. */
    fun protect(on: Boolean) = if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
}
