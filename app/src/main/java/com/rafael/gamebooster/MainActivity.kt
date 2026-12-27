package com.rafael.gamebooster

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

const val JOGO = "com.dts.freefiremax"

private const val ROSA = 0xFFF72585.toInt()
private const val TURQUESA = 0xFF00F5D4.toInt()
private const val FUNDO = 0xFF0B0F1A.toInt()
private const val CARTAO = 0xFF141B2D.toInt()
private const val CINZA = 0xFF9AA4BF.toInt()

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("ajustes", MODE_PRIVATE) }
    private var aba = "JOGOS"
    private var ocupado: String? = null
    private val chegou = Shizuku.OnBinderReceivedListener { desenhar() }
    private val caiu = Shizuku.OnBinderDeadListener { desenhar() }
    private val resposta = Shizuku.OnRequestPermissionResultListener { _, _ -> desenhar() }
    private var rolagem = 0
    private var tela: ScrollView? = null
    private val hz by lazy {
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.supportedModes.maxOf { it.refreshRate }.toInt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs.edit().putInt("hz_max", hz).apply()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
        Shizuku.addBinderReceivedListenerSticky(chegou)
        Shizuku.addBinderDeadListener(caiu)
        Shizuku.addRequestPermissionResultListener(resposta)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.getBoolean("auto", false) || prefs.getBoolean("painel", false) || Audio.ativo(prefs)) motor()
        desenhar()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(chegou)
        Shizuku.removeBinderDeadListener(caiu)
        Shizuku.removeRequestPermissionResultListener(resposta)
        super.onDestroy()
    }

    private fun motor(jogo: String? = null) {
        startForegroundService(Intent(this, Motor::class.java).putExtra("jogo", jogo))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fundo(cor: Int, borda: Int? = null) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = dp(14).toFloat()
        if (borda != null) setStroke(dp(1), borda)
    }

    private fun texto(t: String, cor: Int = -1, tamanho: Float = 14f) = TextView(this).apply {
        text = t
        setTextColor(cor)
        textSize = tamanho
    }

    private fun margem(topo: Int = 10) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(topo) }

    private fun desenhar() {
        rolagem = tela?.scrollY ?: 0
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(32)) }
        lista.addView(texto("GAME BOOSTER", ROSA, 26f).apply { paint.isFakeBoldText = true })
        val pronto = Shell.permitido()
        lista.addView(texto(ocupado?.let { "Aplicando: $it..." } ?: when {
            pronto -> "● Shizuku conectado"
            Shell.ligado() -> "● Toque aqui para autorizar o Shizuku"
            else -> "● Abra o app Shizuku e toque em Iniciar"
        }, if (pronto) TURQUESA else ROSA).apply {
            setOnClickListener { if (Shell.ligado() && !Shell.permitido()) Shizuku.requestPermission(1) }
        })

        val grade = GridLayout(this).apply { columnCount = 4 }
        for (nome in listOf("JOGOS", "BOOSTERS", "GPU", "CPU", "ÁUDIO", "REDE", "VISUAL", "TOQUE")) {
            val chip = texto(nome, if (nome == aba) FUNDO else TURQUESA, 12f).apply {
                gravity = android.view.Gravity.CENTER
                paint.isFakeBoldText = true
                background = fundo(if (nome == aba) TURQUESA else CARTAO)
                setOnClickListener { aba = nome; tela = null; desenhar() }
            }
            grade.addView(chip, GridLayout.LayoutParams().apply {
                width = 0; height = dp(40); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        lista.addView(grade, margem())
        botao(lista, "Resetar todas as funções", CARTAO, ROSA) { resetar() }

        when (aba) {
            "JOGOS" -> jogos(lista)
            "ÁUDIO" -> audio(lista)
            else -> {
                if (aba == "TOQUE") interruptor(lista, "Painel Flutuante", "Troca a resolução por cima do jogo",
                    prefs.getBoolean("painel", false)) { painel(it) }
                val daAba = ajustes(hz).filter { it.aba == aba }
                for (quando in Quando.values()) {
                    val grupo = daAba.filter { it.quando == quando }
                    if (grupo.isEmpty()) continue
                    secao(lista, "${quando.titulo}  ${grupo.count { prefs.getBoolean(it.id, false) }}/${grupo.size}")
                    for (a in grupo) interruptor(lista, a.titulo, a.descricao, prefs.getBoolean(a.id, false), ocupado == null) { alternar(a, it) }
                }
            }
        }
        tela = ScrollView(this).apply { setBackgroundColor(FUNDO); addView(lista) }
        setContentView(tela)
        val y = rolagem
        tela!!.post { tela?.scrollTo(0, y) }
    }

    private fun secao(lista: LinearLayout, nome: String) = lista.addView(texto(nome, CINZA, 12f), margem(20))

    private fun botao(lista: LinearLayout, nome: String, cor: Int, letra: Int, acao: () -> Unit) {
        lista.addView(texto(nome, letra, 15f).apply {
            gravity = android.view.Gravity.CENTER
            paint.isFakeBoldText = true
            background = fundo(cor)
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { acao() }
        }, margem())
    }

    private fun interruptor(lista: LinearLayout, titulo: String, descricao: String, ligado: Boolean,
                            habilitado: Boolean = true, mudar: (Boolean) -> Unit) {
        val cartao = LinearLayout(this).apply {
            background = fundo(CARTAO, if (ligado) TURQUESA else null)
            setPadding(dp(14), dp(12), dp(10), dp(12))
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val nomes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nomes.addView(texto(titulo, -1, 15f))
        nomes.addView(texto(descricao, CINZA, 12f))
        cartao.addView(nomes, LinearLayout.LayoutParams(0, -2, 1f))
        cartao.addView(Switch(this).apply {
            isChecked = ligado
            isEnabled = habilitado
            setOnClickListener { mudar(isChecked) }
        })
        lista.addView(cartao, margem(8))
    }

    private fun alternar(a: Ajuste, ligar: Boolean) {
        if (a.id == "foco" && ligar && !getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) {
            abrir(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return desenhar()
        }
        if (a.quando != Quando.SEMPRE) {
            prefs.edit().putBoolean(a.id, ligar).commit()
            if (!ligar && prefs.getString("sessao", null) != null) executar(a.titulo) { Sessao(this, prefs, a.id, JOGO).desfazer() }
            return desenhar()
        }
        if (!Shell.permitido()) { aviso("Conecte o Shizuku primeiro"); return desenhar() }
        executar(a.titulo) {
            val sessao = Sessao(this, prefs, a.id, JOGO)
            if (ligar) {
                try { a.aplicar(sessao) } catch (e: Exception) { sessao.desfazer(); throw e }
            } else sessao.desfazer()
            prefs.edit().putBoolean(a.id, ligar).commit()
        }
    }

    private fun jogos(lista: LinearLayout) {
        secao(lista, "PERFIL")
        val atual = prefs.getString("perfil", "PERSONALIZADO")!!
        val linha = LinearLayout(this)
        for (nome in PERFIS.keys) {
            linha.addView(texto(nome.take(8), if (nome == atual) FUNDO else -1, 11f).apply {
                gravity = android.view.Gravity.CENTER
                background = fundo(if (nome == atual) ROSA else CARTAO)
                setOnClickListener { perfil(nome) }
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        lista.addView(linha, margem())

        secao(lista, "MEUS JOGOS (toque para jogar, segure para remover)")
        for (pacote in Motor.meusJogos(prefs).sorted()) {
            val info = try { packageManager.getApplicationInfo(pacote, 0) } catch (e: Exception) { null }
            val nome = info?.let { packageManager.getApplicationLabel(it).toString() } ?: "$pacote (não instalado)"
            botao(lista, "⚡ BOOST  •  $nome", TURQUESA, FUNDO) { jogar(pacote) }
            lista.getChildAt(lista.childCount - 1).setOnLongClickListener {
                prefs.edit().putStringSet("jogos", Motor.meusJogos(prefs) - pacote).commit()
                desenhar()
                true
            }
        }
        botao(lista, "+ Adicionar jogo", CARTAO, TURQUESA) { adicionar() }

        secao(lista, "MOTOR INTELIGENTE")
        interruptor(lista, "Detecção Automática", "Turbina o jogo aberto de qualquer lugar", prefs.getBoolean("auto", false)) {
            prefs.edit().putBoolean("auto", it).commit()
            if (it) motor()
            desenhar()
        }
        interruptor(lista, "Painel Flutuante", "Aparece por cima do jogo", prefs.getBoolean("painel", false)) { painel(it) }

        val memoria = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memoria)
        val temperatura = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        lista.addView(texto("RAM livre: %.1f GB  •  Bateria: %.1f °C".format(memoria.availMem / 1e9, temperatura), CINZA), margem(16))
    }

    private fun perfil(nome: String) {
        val editor = prefs.edit().putString("perfil", nome)
        val ligados = PERFIS.getValue(nome)
        if (ligados != null) for (id in PERFIS.values.filterNotNull().flatten().toSet()) editor.putBoolean(id, id in ligados)
        editor.commit()
        aviso(if (ligados == null) "Você escolhe cada função" else "Perfil $nome vale no próximo jogo")
        desenhar()
    }

    private fun jogar(pacote: String) {
        val intent = packageManager.getLaunchIntentForPackage(pacote) ?: return aviso("Jogo não encontrado")
        if (!Shell.permitido()) aviso("Sem Shizuku: abrindo sem boost")
        else motor(pacote)
        abrir(intent)
    }

    private fun adicionar() {
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }.sortedBy { it.first.lowercase() }
        AlertDialog.Builder(this).setTitle("Adicionar jogo")
            .setItems(apps.map { it.first }.toTypedArray()) { _, i ->
                prefs.edit().putStringSet("jogos", Motor.meusJogos(prefs) + apps[i].second).commit()
                desenhar()
            }.show()
    }

    private fun painel(ligar: Boolean) {
        if (ligar && !Settings.canDrawOverlays(this)) {
            abrir(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return desenhar()
        }
        prefs.edit().putBoolean("painel", ligar).commit()
        motor()
        desenhar()
    }

    private fun audio(lista: LinearLayout) {
        secao(lista, "PERFIL DE SOM")
        for (nome in Audio.perfis.keys) {
            val escolhido = nome == Audio.perfil(prefs)
            botao(lista, nome, if (escolhido) TURQUESA else CARTAO, if (escolhido) FUNDO else -1) {
                prefs.edit().putString("perfil_som", nome).commit()
                som()
            }
        }
        secao(lista, "SOM DO JOGO")
        for ((id, titulo, descricao) in Audio.extras) interruptor(lista, titulo, descricao, prefs.getBoolean(id, false)) {
            prefs.edit().putBoolean(id, it).commit()
            som()
        }
    }

    private fun som() {
        try {
            Audio.aplicar(prefs)
            if (Audio.ativo(prefs)) motor()
        } catch (e: Exception) {
            aviso("Seu celular não permite esse efeito de som")
        }
        desenhar()
    }

    private fun resetar() {
        if (ocupado != null) return
        if (!Shell.permitido()) return aviso("Conecte o Shizuku para restaurar")
        stopService(Intent(this, Motor::class.java))
        executar("Resetar tudo") {
            Motor.encerrar(this, prefs)
            for (a in ajustes(hz)) Sessao(this, prefs, a.id, JOGO).desfazer()
            Sessao(this, prefs, "painel", JOGO).desfazer()
            Audio.soltar()
            val jogos = Motor.meusJogos(prefs)
            prefs.edit().clear().putStringSet("jogos", jogos).putInt("hz_max", hz).commit()
        }
    }

    private fun executar(nome: String, tarefa: () -> Unit) {
        ocupado = nome
        desenhar()
        thread {
            val resultado = try {
                tarefa()
                "$nome: feito"
            } catch (e: Exception) {
                "$nome: falhou (${e.cause?.message ?: e.message})"
            }
            runOnUiThread { ocupado = null; desenhar(); aviso(resultado) }
        }
    }

    private fun abrir(intent: Intent) {
        try { startActivity(intent) } catch (e: Exception) { aviso("Seu celular não permite abrir essa tela") }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    companion object {
        /** null = o usuário escolhe tudo. */
        private val PERFIS = linkedMapOf<String, List<String>?>(
            "EXTREMO" to listOf("hz", "fixo", "escala70", "ram", "congelar"),
            "EQUILIBRADO" to listOf("escala90", "congelar"),
            "BATERIA" to listOf("escala70"),
            "PERSONALIZADO" to null,
        )
    }
}
