package dev.khushal.sift

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.khushal.sift.notify.BillReminders
import dev.khushal.sift.notify.Notifier
import dev.khushal.sift.ui.App
import dev.khushal.sift.ui.LauncherIcon
import dev.khushal.sift.ui.Sift
import dev.khushal.sift.ui.SiftTheme
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.LaunchedEffect

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            SiftTheme(vm.themeKey, vm.appearance) {
                // Status bar icons follow the app's appearance, not the system's.
                val dark = Sift.colors.dark
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    enableEdgeToEdge(style, style)
                }
                App(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStop() {
        super.onStop()
        // Safe now that the screen isn't visible; see AppViewModel.chooseTheme.
        LauncherIcon.apply(this, if (vm.prefs.themedIcon) vm.prefs.theme else "sift")
    }

    override fun onResume() {
        super.onResume()
        if (vm.hasPermission) vm.syncNow()
    }

    private fun handle(intent: Intent?) {
        intent?.getStringExtra(Notifier.EXTRA_THREAD)?.let {
            vm.openThreadFromNotification(it)
            intent.removeExtra(Notifier.EXTRA_THREAD)
        }
        if (intent?.getBooleanExtra(BillReminders.EXTRA_OPEN_BILLS, false) == true) {
            vm.openBills()
            intent.removeExtra(BillReminders.EXTRA_OPEN_BILLS)
        }
    }
}
