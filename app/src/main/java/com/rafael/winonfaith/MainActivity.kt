package com.rafael.winonfaith

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.random.Random

private const val BRANCO = 0xFFFFFFFF.toInt()
private const val PRETO = 0xFF000000.toInt()
private const val CARTAO = 0xFF121212.toInt()
private const val CINZA = 0xFF8A8A8A.toInt()

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("wof", MODE_PRIVATE) }
    private var aba = "INÍCIO"
    private var ocupado = false
    private var ping = "Toque para medir"
    private val chegou = Shizuku.OnBinderReceivedListener { desenhar() }
    private val caiu = Shizuku.OnBinderDeadListener { desenhar() }
    private val resposta = Shizuku.OnRequestPermissionResultListener { _, _ -> desenhar() }

    private val jogo get() = prefs.getString("jogo", "com.dts.freefiremax")!!
    private val hz by lazy {
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.supportedModes.maxOf { it.refreshRate }.toInt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
        Shizuku.addBinderReceivedListenerSticky(chegou)
        Shizuku.addBinderDeadListener(caiu)
        Shizuku.addRequestPermissionResultListener(resposta)
    }

    override fun onResume() { super.onResume(); desenhar() }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(chegou)
        Shizuku.removeBinderDeadListener(caiu)
        Shizuku.removeRequestPermissionResultListener(resposta)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fundo(cor: Int, borda: Int = 0xFF2A2A2A.toInt()) = GradientDrawable().apply {
        setColor(cor); cornerRadius = dp(6).toFloat(); setStroke(dp(1), borda)
    }

    private fun texto(t: String, cor: Int = BRANCO, tamanho: Float = 14f) = TextView(this).apply {
        text = t; setTextColor(cor); textSize = tamanho
    }

    private fun margem(topo: Int = 10) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(topo) }

    private fun botao(lista: LinearLayout, nome: String, forte: Boolean = false, acao: () -> Unit) {
        lista.addView(texto(nome, if (forte) PRETO else BRANCO, 15f).apply {
            gravity = Gravity.CENTER
            paint.isFakeBoldText = true
            background = fundo(if (forte) BRANCO else CARTAO)
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { acao() }
        }, margem())
    }

    private fun interruptor(lista: LinearLayout, titulo: String, descricao: String, ligado: Boolean, mudar: (Boolean) -> Unit) {
        val cartao = LinearLayout(this).apply {
            background = fundo(CARTAO, if (ligado) BRANCO else 0xFF2A2A2A.toInt())
            setPadding(dp(14), dp(12), dp(10), dp(12))
            gravity = Gravity.CENTER_VERTICAL
        }
        val nomes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nomes.addView(texto(titulo, tamanho = 15f))
        nomes.addView(texto(descricao, CINZA, 12f))
        cartao.addView(nomes, LinearLayout.LayoutParams(0, -2, 1f))
        cartao.addView(Switch(this).apply {
            isChecked = ligado; isEnabled = !ocupado
            setOnClickListener { mudar(isChecked) }
        })
        lista.addView(cartao, margem(8))
    }

    private fun desenhar() {
        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(PRETO) }
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(24)) }
        if (aba == "INÍCIO") lista.addView(ImageView(this).apply {
            setImageResource(R.drawable.topo); adjustViewBounds = true
        })
        lista.addView(texto("WIN ON FAITH", tamanho = 28f).apply { letterSpacing = 0.2f; gravity = Gravity.CENTER }, margem())
        val pronto = Shell.permitido()
        lista.addView(texto(when {
            ocupado -> "Aplicando..."
            pronto -> "Shizuku conectado"
            Shell.ligado() -> "Toque aqui para autorizar o Shizuku"
            else -> "Abra o app Shizuku e toque em Iniciar"
        }, CINZA, 12f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { if (Shell.ligado() && !Shell.permitido()) Shizuku.requestPermission(1) }
        }, margem(4))

        when (aba) {
            "INÍCIO" -> inicio(lista)
            "SENSI" -> sensi(lista)
            "HUD" -> hud(lista)
            else -> {
                if (aba == "PING") botao(lista, "Ping: $ping", true) { medir() }
                for (a in ajustes(jogo, hz).filter { it.aba == aba })
                    interruptor(lista, a.titulo, a.descricao, prefs.getBoolean(a.id, false)) { alternar(a, it) }
            }
        }
        raiz.addView(ScrollView(this).apply { addView(lista) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val barra = LinearLayout(this)
        for (nome in listOf("INÍCIO", "SENSI", "DESEMPENHO", "PRECISÃO", "PING", "HUD")) {
            barra.addView(texto(nome, if (nome == aba) BRANCO else CINZA, 9f).apply {
                gravity = Gravity.CENTER
                if (nome == aba) paint.isFakeBoldText = true
                setOnClickListener { aba = nome; desenhar() }
            }, LinearLayout.LayoutParams(0, dp(56), 1f))
        }
        raiz.addView(barra)
        setContentView(raiz)
    }

    private fun inicio(lista: LinearLayout) {
        val jogos = linkedMapOf("com.dts.freefiremax" to "Free Fire MAX", "com.dts.freefireth" to "Free Fire")
        for ((pacote, nome) in jogos) botao(lista, nome, pacote == jogo) {
            if (pacote != jogo && ajustes(jogo, hz).any { prefs.getBoolean(it.id, false) }) aviso("Restaure tudo antes de trocar de jogo")
            else { prefs.edit().putString("jogo", pacote).commit(); desenhar() }
        }
        botao(lista, "JOGAR COM BOOST", true) {
            val abrirJogo = packageManager.getLaunchIntentForPackage(jogo)
            if (abrirJogo == null) aviso("Jogo não instalado")
            else if (!Shell.permitido()) startActivity(abrirJogo)
            else executar { Shell.rodar("am kill-all"); startActivity(abrirJogo) }
        }
        botao(lista, "Resfriar (fecha apps pesados)") {
            executar {
                for (p in listOf("com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
                    "com.google.android.youtube", "com.facebook.katana", "com.kwai.video")) Shell.rodar("am force-stop $p")
                Shell.rodar("am kill-all")
            }
        }
        botao(lista, "Otimizar o jogo (demora)") { executar { Shell.rodar("cmd package compile -m speed -f $jogo") } }
        interruptor(lista, "Botão flutuante", "Toque nele durante a partida para liberar RAM", prefs.getBoolean("botao", false)) {
            if (it && !Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                prefs.edit().putBoolean("botao", it).commit()
                if (it) startForegroundService(Intent(this, Botao::class.java)) else stopService(Intent(this, Botao::class.java))
            }
            desenhar()
        }
        botao(lista, "Restaurar tudo") {
            executar {
                for (a in ajustes(jogo, hz)) { Sessao(prefs, a.id).desfazer(); prefs.edit().putBoolean(a.id, false).commit() }
            }
        }
        val temperatura = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        lista.addView(texto("Bateria: %.1f °C".format(temperatura), CINZA), margem(16))
    }

    private fun sensi(lista: LinearLayout) {
        val memoria = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memoria)
        val gb = memoria.totalMem / 1e9
        val estilos = mapOf("Suave" to 120, "Média" to 150, "Rápida" to 175)
        for ((nome, base) in estilos) botao(lista, "Gerar sensi $nome") {
            val ajuste = base + (if (gb < 4.5) 10 else 0)
            val campos = listOf("Geral" to 10, "Ponto vermelho" to 0, "Mira 2x" to -8, "Mira 4x" to -16, "Mira AWM" to -60, "Olhadinha" to -20)
            val sensi = campos.joinToString("\n") { (campo, d) -> "$campo: ${(ajuste + d + Random.nextInt(-5, 6)).coerceIn(0, 200)}" }
            prefs.edit().putString("sensi", "$nome\n$sensi").commit()
            desenhar()
        }
        val atual = prefs.getString("sensi", null) ?: return
        lista.addView(texto(atual, tamanho = 18f).apply { background = fundo(CARTAO); setPadding(dp(16), dp(16), dp(16), dp(16)) }, margem())
        botao(lista, "Copiar") {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sensi", atual))
            aviso("Copiado")
        }
        lista.addView(texto("É um ponto de partida: coloque no jogo, teste no treino e ajuste ao seu gosto.", CINZA, 12f), margem())
    }

    private fun hud(lista: LinearLayout) {
        val dedos = prefs.getInt("dedos", 2)
        for (n in 2..4) botao(lista, "$n dedos", n == dedos) { prefs.edit().putInt("dedos", n).commit(); desenhar() }
        lista.addView(Hud(this, dedos), LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(16) })
        lista.addView(texto("Modelo de posições. Arrume os botões assim dentro do próprio jogo.", CINZA, 12f), margem())
    }

    private fun alternar(a: Ajuste, ligar: Boolean) {
        if (!Shell.permitido()) { aviso("Conecte o Shizuku primeiro"); return desenhar() }
        val outroDns = if (a.id == "dns1") "dns2" else if (a.id == "dns2") "dns1" else null
        if (ligar && outroDns != null && prefs.getBoolean(outroDns, false)) { aviso("Desligue o outro DNS antes"); return desenhar() }
        executar {
            val sessao = Sessao(prefs, a.id)
            if (ligar) {
                try { a.aplicar(sessao) } catch (e: Exception) { sessao.desfazer(); throw e }
            } else sessao.desfazer()
            prefs.edit().putBoolean(a.id, ligar).commit()
        }
    }

    private fun medir() {
        ping = "medindo..."
        desenhar()
        thread {
            ping = try {
                val inicio = System.nanoTime()
                Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 3000) }
                "${(System.nanoTime() - inicio) / 1_000_000} ms (até a internet, não até o servidor do jogo)"
            } catch (e: Exception) { "sem resposta" }
            runOnUiThread { desenhar() }
        }
    }

    private fun executar(tarefa: () -> Unit) {
        if (ocupado) return
        if (!Shell.permitido()) return aviso("Conecte o Shizuku primeiro")
        ocupado = true
        desenhar()
        thread {
            val resultado = try { tarefa(); "Feito" } catch (e: Exception) { "Falhou: ${e.cause?.message ?: e.message}" }
            runOnUiThread { ocupado = false; desenhar(); aviso(resultado) }
        }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}

/** Desenho de onde colocar os botões no jogo. */
class Hud(context: android.content.Context, private val dedos: Int) : View(context) {
    override fun onDraw(tela: Canvas) {
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
        tinta.color = CARTAO
        tela.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tinta)
        val botoes = mutableListOf(Triple(.14f, .72f, "Andar"), Triple(.86f, .66f, "Atirar"), Triple(.74f, .84f, "Agachar"),
            Triple(.90f, .40f, "Pular"), Triple(.66f, .60f, "Mira"))
        if (dedos >= 3) botoes.add(Triple(.14f, .20f, "Atirar 2"))
        if (dedos >= 4) botoes.add(Triple(.84f, .16f, "Gelo"))
        tinta.textAlign = Paint.Align.CENTER
        tinta.textSize = height * .06f
        for ((x, y, nome) in botoes) {
            tinta.color = 0x44FFFFFF
            tela.drawCircle(x * width, y * height, height * .11f, tinta)
            tinta.color = BRANCO
            tela.drawText(nome, x * width, y * height + tinta.textSize / 3, tinta)
        }
    }
}
