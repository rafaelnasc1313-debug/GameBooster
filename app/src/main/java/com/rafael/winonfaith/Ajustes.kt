package com.rafael.winonfaith

import android.content.SharedPreferences
import org.json.JSONArray

/** Cada mudança guarda o comando que a desfaz, por ajuste. */
class Sessao(private val prefs: SharedPreferences, dono: String) {
    private val chave = "desfazer_$dono"

    fun comando(fazer: String, desfazer: String) {
        val lista = JSONArray(prefs.getString(chave, "[]")).put(desfazer)
        prefs.edit().putString(chave, lista.toString()).commit()
        Shell.rodar(fazer)
    }

    fun config(area: String, nome: String, valor: String) {
        val antes = Shell.rodar("settings get $area $nome")
        if (antes == valor) return
        comando("settings put $area $nome '$valor'",
            if (antes == "null") "settings delete $area $nome" else "settings put $area $nome '$antes'")
        check(Shell.rodar("settings get $area $nome") == valor) { "o celular não aceitou" }
    }

    fun dpi(fator: Double) {
        val texto = Shell.rodar("wm density")
        fun ler(rotulo: String) = Regex("$rotulo density: (\\d+)").find(texto)?.groupValues?.get(1)
        val fisico = ler("Physical")!!.toInt()
        comando("wm density ${(fisico * fator).toInt()}", "wm density ${ler("Override") ?: "reset"}")
    }

    fun desfazer() {
        val lista = JSONArray(prefs.getString(chave, "[]"))
        for (i in lista.length() - 1 downTo 0) Shell.rodar(lista.getString(i))
        prefs.edit().remove(chave).commit()
    }
}

class Ajuste(val id: String, val aba: String, val titulo: String, val descricao: String, val aplicar: Sessao.() -> Unit)

fun ajustes(jogo: String, hz: Int) = listOf(
    Ajuste("hz", "DESEMPENHO", "Hz no máximo", "Pede a tela em $hz Hz") {
        config("system", "peak_refresh_rate", "$hz.0"); config("system", "min_refresh_rate", "$hz.0")
    },
    Ajuste("fixo", "DESEMPENHO", "Desempenho fixo", "Clocks estáveis; pode esquentar") {
        comando("cmd power set-fixed-performance-mode-enabled true", "cmd power set-fixed-performance-mode-enabled false")
    },
    Ajuste("leve", "DESEMPENHO", "GPU mais leve (80%)", "Android 13+: menos pixels no jogo, menos calor") {
        comando("cmd game set --downscale 0.8 $jogo", "cmd game reset $jogo")
    },
    Ajuste("animacoes", "DESEMPENHO", "Animações rápidas", "Deixa o sistema ágil (não muda o FPS)") {
        for (n in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"))
            config("global", n, "0.5")
    },
    Ajuste("dpi", "PRECISÃO", "DPI +15%", "Muda o tamanho da tela e a sensação do arrasto") { dpi(1.15) },
    Ajuste("longo", "PRECISÃO", "Toque longo rápido", "Toque longo do Android em 250 ms") {
        config("secure", "long_press_timeout", "250")
    },
    Ajuste("bordas", "PRECISÃO", "Bordas livres", "Sem gesto de voltar nas laterais") {
        config("secure", "back_gesture_inset_scale_left", "0"); config("secure", "back_gesture_inset_scale_right", "0")
    },
    Ajuste("vibrar", "PRECISÃO", "Sem vibração ao tocar", "Toques do sistema sem vibrar") {
        config("system", "haptic_feedback_enabled", "0")
    },
    Ajuste("dns1", "PING", "DNS Cloudflare", "Use só um DNS por vez") {
        config("global", "private_dns_mode", "hostname"); config("global", "private_dns_specifier", "one.one.one.one")
    },
    Ajuste("dns2", "PING", "DNS Google", "Use só um DNS por vez") {
        config("global", "private_dns_mode", "hostname"); config("global", "private_dns_specifier", "dns.google")
    },
    Ajuste("dados", "PING", "Prioridade de dados", "Bloqueia dados móveis em 2º plano dos outros apps") {
        val uid = Shell.rodar("cmd package list packages -U $jogo").substringAfter("uid:").substringBefore("\n").trim()
        comando("cmd netpolicy add restrict-background-whitelist $uid", "cmd netpolicy remove restrict-background-whitelist $uid")
        comando("cmd netpolicy set restrict-background true", "cmd netpolicy set restrict-background false")
    },
)
