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
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("ajustes", MODE_PRIVATE) }
    private val botoes = mutableListOf<android.view.View>()
    private var ocupado = false
    private val chegou = Shizuku.OnBinderReceivedListener { estadoShizuku() }
    private val caiu = Shizuku.OnBinderDeadListener { estadoShizuku() }
    private val resposta = Shizuku.OnRequestPermissionResultListener { _, _ -> estadoShizuku() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        montarAjustes()
        clique(R.id.conectar) {
            if (!Shell.ligado()) aviso("Abra o app Shizuku e toque em Iniciar")
            else Shizuku.requestPermission(1)
        }
        Shizuku.addBinderReceivedListenerSticky(chegou)
        Shizuku.addBinderDeadListener(caiu)
        Shizuku.addRequestPermissionResultListener(resposta)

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
        estadoShizuku()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(chegou)
        Shizuku.removeBinderDeadListener(caiu)
        Shizuku.removeRequestPermissionResultListener(resposta)
        super.onDestroy()
    }

    private fun montarAjustes() {
        val lista = findViewById<LinearLayout>(R.id.ajustes)
        @Suppress("DEPRECATION")
        val hz = windowManager.defaultDisplay.supportedModes.maxOf { it.refreshRate }.toInt()
        val todos = ajustes(hz)
        for (ajuste in todos) {
            val chave = Switch(this)
            chave.text = "${ajuste.titulo}\n${ajuste.descricao}"
            chave.setTextColor(0xFFFFFFFF.toInt())
            chave.setPadding(0, 32, 0, 0)
            chave.isChecked = prefs.getBoolean(ajuste.id, false)
            chave.setOnClickListener {
                val ligar = chave.isChecked
                executar(ajuste.titulo) {
                    try {
                        // marca antes, para "Restaurar tudo" desfazer mesmo se falhar no meio
                        prefs.edit().putBoolean(ajuste.id, true).commit()
                        if (ligar) ajuste.ligar(prefs) else ajuste.desligar(prefs)
                        prefs.edit().putBoolean(ajuste.id, ligar).commit()
                    } catch (e: Exception) {
                        if (ligar) {
                            ajuste.desligar(prefs)
                            prefs.edit().putBoolean(ajuste.id, false).commit()
                        }
                        throw e
                    } finally {
                        runOnUiThread { chave.isChecked = prefs.getBoolean(ajuste.id, false) }
                    }
                }
            }
            chave.tag = ajuste
            lista.addView(chave)
            botoes.add(chave)
        }
        for ((nome, comando) in acoes) {
            botao(lista, nome) { executar(nome) { Shell.rodar(comando) } }
        }
        botao(lista, "Restaurar tudo") {
            executar("Restaurar tudo") {
                for (ajuste in todos.filter { prefs.getBoolean(it.id, false) }) {
                    ajuste.desligar(prefs)
                    prefs.edit().putBoolean(ajuste.id, false).commit()
                }
                runOnUiThread {
                    botoes.filterIsInstance<Switch>().forEach { it.isChecked = false }
                }
            }
        }
    }

    private fun botao(lista: LinearLayout, nome: String, acao: () -> Unit) {
        val botao = Button(this, null, 0, R.style.Botao)
        botao.text = nome
        botao.gravity = android.view.Gravity.CENTER
        botao.setOnClickListener { acao() }
        val altura = (56 * resources.displayMetrics.density).toInt()
        val medidas = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, altura)
        medidas.topMargin = (12 * resources.displayMetrics.density).toInt()
        lista.addView(botao, medidas)
        botoes.add(botao)
    }

    private fun executar(nome: String, tarefa: () -> Unit) {
        ocupado = true
        estadoShizuku()
        thread {
            val resultado = try {
                tarefa()
                "$nome: feito"
            } catch (e: Exception) {
                "$nome: falhou (${e.cause?.message ?: e.message})"
            }
            runOnUiThread {
                ocupado = false
                estadoShizuku()
                atualizar()
                aviso(resultado)
            }
        }
    }

    private fun estadoShizuku() {
        val pronto = Shell.permitido()
        findViewById<TextView>(R.id.shizuku).text = when {
            ocupado -> "Aplicando, aguarde..."
            pronto -> "Shizuku conectado"
            Shell.ligado() -> "Shizuku aberto: toque em Conectar"
            else -> "Shizuku não está rodando"
        }
        botoes.forEach { it.isEnabled = pronto && !ocupado }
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
