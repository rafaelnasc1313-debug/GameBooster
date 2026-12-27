package com.rafael.gamebooster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

/** Serviço que vigia o jogo: liga os ajustes quando ele abre, desfaz quando fecha, e mostra o painel. */
class Motor : Service() {
    private val prefs by lazy { getSharedPreferences("ajustes", MODE_PRIVATE) }
    @Volatile private var rodando = false
    private var painel: LinearLayout? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val canal = NotificationChannel("motor", "Motor do jogo", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "motor").setSmallIcon(R.drawable.icon)
            .setContentTitle("Game Booster ativo").setContentIntent(abrir).build())
        try { Audio.aplicar(prefs) } catch (_: Exception) {}
        if (prefs.getBoolean("painel", false)) mostrarPainel() else esconderPainel()
        val boost = intent?.getStringExtra("jogo")
        if (boost != null) thread { iniciar(boost) }
        if (!rodando) {
            rodando = true
            thread { vigiar() }
        }
        return START_STICKY
    }

    private fun vigiar() {
        var fora = 0
        while (rodando) {
            Thread.sleep(3000)
            if (!Shell.permitido()) continue
            try {
                val topo = Shell.rodar("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true")
                val aberto = prefs.getString("sessao", null)
                if (aberto != null) {
                    // espera 3 leituras fora do jogo, para não desfazer numa troca rápida de tela
                    fora = if (topo.contains("$aberto/")) 0 else fora + 1
                    if (fora >= 3) { encerrar(this, prefs); fora = 0 }
                } else if (prefs.getBoolean("auto", false)) {
                    meusJogos(prefs).firstOrNull { topo.contains("$it/") }?.let { jogo -> thread { iniciar(jogo) } }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun iniciar(jogo: String) {
        synchronized(Motor::class.java) {
            if (prefs.getString("sessao", null) != null) return
            prefs.edit().putString("sessao", jogo).commit()
        }
        val hz = prefs.getInt("hz_max", 60)
        for (ajuste in ajustes(hz).filter { it.quando != Quando.SEMPRE && prefs.getBoolean(it.id, false) }.sortedBy { it.id == "abertura" }) {
            try { ajuste.aplicar(Sessao(this, prefs, ajuste.id, jogo)) } catch (_: Exception) {}
        }
    }

    private fun mostrarPainel() {
        if (painel != null || !Settings.canDrawOverlays(this)) return
        val janelas = getSystemService(WindowManager::class.java)
        val caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xDD0B0F1A.toInt()) }
        val opcoes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE }
        fun item(texto: String, lista: LinearLayout, acao: () -> Unit) = lista.addView(TextView(this).apply {
            text = texto
            setTextColor(0xFF00F5D4.toInt())
            setPadding(28, 20, 28, 20)
            setOnClickListener { acao() }
        })
        item("⚡", caixa) {
            opcoes.visibility = if (opcoes.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE
        }
        for ((nome, escala) in listOf("Tela 100%" to 1.0, "Tela 85%" to 0.85, "Tela 70%" to 0.7)) item(nome, opcoes) {
            thread {
                try {
                    val s = Sessao(this, prefs, "painel", prefs.getString("sessao", JOGO)!!)
                    s.desfazer()
                    if (escala < 1) s.tela(escala)
                } catch (_: Exception) {}
            }
        }
        caixa.addView(opcoes)
        janelas.addView(caixa, WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        painel = caixa
    }

    private fun esconderPainel() {
        painel?.let { getSystemService(WindowManager::class.java).removeView(it) }
        painel = null
    }

    override fun onDestroy() {
        rodando = false
        esconderPainel()
        Audio.soltar()
        super.onDestroy()
    }

    companion object {
        fun meusJogos(prefs: android.content.SharedPreferences): Set<String> = prefs.getStringSet("jogos", setOf(JOGO))!!

        fun encerrar(app: Context, prefs: android.content.SharedPreferences) {
            val jogo = prefs.getString("sessao", null) ?: return
            val hz = prefs.getInt("hz_max", 60)
            for (id in ajustes(hz).filter { it.quando != Quando.SEMPRE }.map { it.id } + "painel")
                Sessao(app, prefs, id, jogo).desfazer()
            prefs.edit().remove("sessao").commit()
        }
    }
}
