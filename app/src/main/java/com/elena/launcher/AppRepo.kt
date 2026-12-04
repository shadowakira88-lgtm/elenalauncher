package com.elena.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

object AppRepo {
    class App(val label: String, val pkg: String, val cls: String, val icon: Drawable)

    fun load(pm: PackageManager, self: String): List<App> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .filter { it.activityInfo.packageName != self }
            .map {
                App(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    it.activityInfo.name,
                    it.loadIcon(pm)
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
