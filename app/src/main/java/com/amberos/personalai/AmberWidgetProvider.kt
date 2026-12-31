package com.amberos.personalai

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.widget.RemoteViews

class AmberWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_FLASH) {
            toggleTorch(context)
        }
    }

    private fun toggleTorch(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val next = !prefs.getBoolean(KEY_TORCH, false)
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            cm.setTorchMode(camId, next)
            prefs.edit().putBoolean(KEY_TORCH, next).apply()
        } catch (_: Exception) {}
    }

    companion object {
        const val ACTION_WIDGET_FLASH = "com.amberos.personalai.ACTION_WIDGET_FLASH"
        private const val PREFS_NAME = "amber_widget_prefs"
        private const val KEY_TORCH = "torch_on"

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_amber)

            val voiceIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_VOICE, true)
                putExtra(MainActivity.EXTRA_TAB, "home")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val voicePi = PendingIntent.getActivity(
                context, 101, voiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_voice_btn, voicePi)

            val flashIntent = Intent(context, AmberWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_FLASH
            }
            val flashPi = PendingIntent.getBroadcast(
                context, 102, flashIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_flash_btn, flashPi)

            val roomIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_TAB, "room")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val roomPi = PendingIntent.getActivity(
                context, 103, roomIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_room_btn, roomPi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}package com.amberos.personalai
