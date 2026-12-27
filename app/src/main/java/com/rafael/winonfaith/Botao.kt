package com.rafael.winonfaith

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import kotlin.concurrent.thread

/** Botão flutuante: tocar libera RAM, arrastar muda de lugar. */
class Botao : Service() {
    private var bola: ImageView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("botao", "Botão flutuante", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "botao").setSmallIcon(R.drawable.aviso)
            .setContentTitle("Win on Faith ativo").build())
        val janelas = getSystemService(WindowManager::class.java)
        val lado = (48 * resources.displayMetrics.density).toInt()
        val lugar = WindowManager.LayoutParams(lado, lado, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        val vista = ImageView(this)
        vista.setImageResource(R.drawable.arte)
        vista.alpha = 0.8f
        var x = 0f
        var y = 0f
        var moveu = false
        vista.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { x = e.rawX; y = e.rawY; moveu = false }
                MotionEvent.ACTION_MOVE -> if (moveu || Math.hypot((e.rawX - x).toDouble(), (e.rawY - y).toDouble()) > 12) {
                    lugar.x += (e.rawX - x).toInt(); lugar.y += (e.rawY - y).toInt()
                    x = e.rawX; y = e.rawY; moveu = true
                    janelas.updateViewLayout(vista, lugar)
                }
                MotionEvent.ACTION_UP -> if (!moveu) thread {
                    val texto = try { Shell.rodar("am kill-all"); "RAM liberada" } catch (ex: Exception) { "Shizuku não conectado" }
                    vista.post { Toast.makeText(this, texto, Toast.LENGTH_SHORT).show() }
                }
            }
            true
        }
        janelas.addView(vista, lugar)
        bola = vista
    }

    override fun onDestroy() {
        bola?.let { getSystemService(WindowManager::class.java).removeView(it) }
        super.onDestroy()
    }
}
