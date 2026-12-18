package com.pstation.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import com.pstation.app.ui.MainScreen
import com.pstation.app.ui.PStationTheme
import com.pstation.app.util.IdParser

class MainActivity : ComponentActivity() {

    private lateinit var vm: PixivViewModel
    private var lastClipRead = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        vm = ViewModelProvider(this)[PixivViewModel::class.java]

        setContent {
            PStationTheme {
                MainScreen(vm)
            }
        }

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 每次读剪贴板系统都会弹提示，切后台回来太频繁就跳过
        val now = System.currentTimeMillis()
        if (now - lastClipRead < 1500L) return
        lastClipRead = now

        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = manager
            ?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
            .orEmpty()
        if (text.isNotEmpty()) {
            vm.onClipboard(text)
        }
    }

    private fun handleIntent(intent: Intent?) {
        val raw = intent?.data?.toString() ?: return
        if (!IdParser.isPixivLike(raw)) return
        vm.onClipboard(raw)
        vm.query()
    }
}