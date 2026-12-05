package dev.khushal.sift.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches the app icon by enabling the launcher alias for one theme (see AndroidManifest.xml).
 * Some launchers drop the home-screen shortcut when the enabled alias changes; the app drawer
 * always shows the new icon.
 */
object LauncherIcon {
    fun apply(context: Context, themeKey: String) {
        val pm = context.packageManager
        for (p in listOf(Themes.MATERIAL) + Themes.all.map { it.key }) {
            val component = ComponentName(context.packageName, "${context.packageName}.Launcher_$p")
            val want = if (p == themeKey) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (pm.getComponentEnabledSetting(component) != want) {
                pm.setComponentEnabledSetting(component, want, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
