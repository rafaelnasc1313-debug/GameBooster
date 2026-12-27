package com.rafael.gamebooster

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

private const val JOGO = "com.dts.freefiremax"

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        clique(R.id.naoPerturbe) { alternarNaoPerturbe() }
        clique(R.id.cache) {
            abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$JOGO")))
        }
        clique(R.id.armazenamento) { abrir(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
        clique(R.id.bateria) { abrir(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        clique(R.id.jogar) { abrir(packageManager.getLaunchIntentForPackage(JOGO)) }
    }

    override fun onResume() {
        super.onResume()
        atualizar()
    }

    private fun clique(id: Int, acao: () -> Unit) {
        findViewById<Button>(id).setOnClickListener { acao() }
    }

    private fun atualizar() {
        val memoria = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memoria)
        val disco = StatFs(Environment.getDataDirectory().path)
        val bateria = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temperatura = (bateria?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val gb = 1024.0 * 1024.0 * 1024.0

        findViewById<TextView>(R.id.status).text = buildString {
            appendLine("RAM livre: %.1f de %.1f GB".format(memoria.availMem / gb, memoria.totalMem / gb))
            appendLine("Espaço livre: %.1f GB".format(disco.availableBytes / gb))
            append("Temperatura da bateria: %.1f °C".format(temperatura))
            if (temperatura >= 40) append("\nCelular quente: deixe esfriar antes de jogar.")
        }
    }

    private fun alternarNaoPerturbe() {
        val avisos = getSystemService(NotificationManager::class.java)
        if (!avisos.isNotificationPolicyAccessGranted) {
            abrir(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        val ligar = avisos.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        avisos.setInterruptionFilter(
            if (ligar) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        aviso(if (ligar) "Não Perturbe ligado" else "Não Perturbe desligado")
    }

    private fun abrir(intent: Intent?) {
        if (intent == null) return aviso("Free Fire MAX não encontrado")
        try {
            startActivity(intent)
        } catch (e: Exception) {
            aviso("Seu celular não permite abrir essa tela")
        }
    }

    private fun aviso(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_SHORT).show()
}
