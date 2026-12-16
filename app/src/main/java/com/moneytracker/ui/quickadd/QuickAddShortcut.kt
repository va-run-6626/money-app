package com.moneytracker.ui.quickadd

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.moneytracker.R

/**
 * Quick add in the menu that opens when the app icon is long-pressed. It is a dynamic shortcut
 * rather than one declared in the manifest, because only a dynamic one can be taken away again
 * when Settings switches it off.
 */
object QuickAddShortcut {

    private const val ID = "quick_add"

    fun apply(context: Context, on: Boolean) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        // A launcher that refuses (rate limits, a locked user) costs the shortcut, not the app.
        runCatching {
            if (on) {
                // Already there and enabled: leave it, so a background start costs no launcher call.
                if (manager.dynamicShortcuts.any { it.id == ID && it.isEnabled }) return@runCatching
                val intent = Intent(context, QuickAddActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                val shortcut = ShortcutInfo.Builder(context, ID)
                    .setShortLabel(context.getString(R.string.quick_add_short))
                    .setLongLabel(context.getString(R.string.quick_add_long))
                    .setIcon(Icon.createWithResource(context, R.drawable.ic_notification))
                    .setIntent(intent)
                    .build()
                // First bring back a home-screen copy that switching off disabled: Android will
                // not set a shortcut whose id is disabled.
                runCatching { manager.enableShortcuts(listOf(ID)) }
                manager.dynamicShortcuts = listOf(shortcut)
            } else {
                manager.removeDynamicShortcuts(listOf(ID))
                // A copy dragged onto the home screen stays until it is disabled as well.
                manager.disableShortcuts(listOf(ID), context.getString(R.string.quick_add_off))
            }
        }
    }
}
