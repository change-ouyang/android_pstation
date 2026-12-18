package com.pstation.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import coil.compose.LocalImageLoader
import com.pstation.app.ui.MainScreen
import com.pstation.app.ui.PStationTheme
import com.pstation.app.util.CoilSetup
import com.pstation.app.util.IdParser

class MainActivity : ComponentActivity() {

    private lateinit var vm: PixivViewModel

    /** Android 9 及以下才需要外部存储写权限 */
    private val storagePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 结果无所谓，保存失败会有提示 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        vm = ViewModelProvider(this)[PixivViewModel::class.java]

        val imageLoader = CoilSetup.build(this)
        setContent {
            CompositionLocalProvider(LocalImageLoader provides imageLoader) {
                PStationTheme {
                    MainScreen(vm)
                }
            }
        }

        ensureLegacyStoragePermission()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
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

    private fun ensureLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    private fun handleIntent(intent: Intent?) {
        val raw = intent?.data?.toString() ?: return
        if (!IdParser.isPixivLike(raw)) return
        vm.onClipboard(raw)
        vm.query()
    }
}