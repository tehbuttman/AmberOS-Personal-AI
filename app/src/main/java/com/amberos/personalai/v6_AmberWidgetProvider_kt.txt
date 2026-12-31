package com.amberos.personalai

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.RemoteViews

class AmberWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) updateWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_FLASH -> toggleTorch(context)
            ACTION_WIDGET_PLAY -> dispatchPlayPause(context)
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

    private fun dispatchPlayPause(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
        } catch (_: Exception) {}
    }

    companion object {
        const val ACTION_WIDGET_FLASH = "com.amberos.personalai.ACTION_WIDGET_FLASH"
        const val ACTION_WIDGET_PLAY = "com.amberos.personalai.ACTION_WIDGET_PLAY"
        private const val PREFS_NAME = "amber_widget_prefs"
        private const val KEY_TORCH = "torch_on"

        fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_amber)

            val voicePi = PendingIntent.getActivity(
                context, 201,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_VOICE, true)
                    putExtra(MainActivity.EXTRA_TAB, "home")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_voice_btn, voicePi)

            val flashPi = PendingIntent.getBroadcast(
                context, 202,
                Intent(context, AmberWidgetProvider::class.java).apply { action = ACTION_WIDGET_FLASH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_flash_btn, flashPi)

            val playPi = PendingIntent.getBroadcast(
                context, 203,
                Intent(context, AmberWidgetProvider::class.java).apply { action = ACTION_WIDGET_PLAY },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_play_btn, playPi)

            val roomPi = PendingIntent.getActivity(
                context, 204,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_TAB, "room")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_room_btn, roomPi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
