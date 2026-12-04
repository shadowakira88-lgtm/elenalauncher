package com.elena.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/** Terima keputusan PackageInstaller (minta pengesahan, berjaya, gagal). */
class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        ctx.startActivity(confirm)
                        Updater.listener?.invoke("Confirm the update in the system prompt.")
                    } catch (e: Exception) {
                        Updater.listener?.invoke("Could not open the install prompt: " + (e.message ?: ""))
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS ->
                Updater.listener?.invoke("Installed. Elena Launcher will restart.")
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                Updater.listener?.invoke("Install cancelled.")
            else ->
                Updater.listener?.invoke("Install failed (code $status): $msg")
        }
    }
}

/** Buka launcher semula selepas ia dikemas kini. */
class ReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
        }
    }
}
