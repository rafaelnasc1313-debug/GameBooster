package com.rafael.gamebooster

import android.content.SharedPreferences

const val JOGO = "com.dts.freefiremax"

class Ajuste(
    val id: String,
    val titulo: String,
    val descricao: String,
    val ligar: (SharedPreferences) -> Unit,
    val desligar: (SharedPreferences) -> Unit,
)

/** Muda configurações do Android e guarda o valor original para restaurar. */
private fun config(id: String, titulo: String, descricao: String, vararg itens: Triple<String, String, String>) =
    Ajuste(id, titulo, descricao,
        ligar = { prefs ->
            for ((area, chave, valor) in itens) {
                val original = "original_${area}_$chave"
                if (!prefs.contains(original)) {
                    prefs.edit().putString(original, Shell.rodar("settings get $area $chave")).commit()
                }
                Shell.rodar("settings put $area $chave $valor")
                check(Shell.rodar("settings get $area $chave") == valor) { "o celular não aceitou o ajuste" }
            }
        },
        desligar = { prefs ->
            for ((area, chave, _) in itens) {
                val original = "original_${area}_$chave"
                val valor = prefs.getString(original, null) ?: continue
                if (valor == "null") Shell.rodar("settings delete $area $chave")
                else Shell.rodar("settings put $area $chave '$valor'")
                prefs.edit().remove(original).commit()
            }
        })

private fun numeros(texto: String, rotulo: String) =
    Regex("$rotulo[^:]*: (\\d+(x\\d+)?)").find(texto)?.groupValues?.get(1)

private val resolucao = Ajuste("resolucao", "Resolução 720p",
    "A tela desenha menos pixels. A imagem fica menos nítida.",
    ligar = { prefs ->
        val tamanho = Shell.rodar("wm size")
        val densidade = Shell.rodar("wm density")
        val (largura, altura) = numeros(tamanho, "Physical")!!.split("x").map { it.toInt() }
        val dpi = numeros(densidade, "Physical")!!.toInt()
        check(largura > 720) { "a tela já é 720p ou menor" }
        if (!prefs.contains("tamanho")) {
            prefs.edit()
                .putString("tamanho", numeros(tamanho, "Override") ?: "reset")
                .putString("densidade", numeros(densidade, "Override") ?: "reset")
                .commit()
        }
        Shell.rodar("wm size 720x${altura * 720 / largura} && wm density ${dpi * 720 / largura}")
    },
    desligar = { prefs ->
        val tamanho = prefs.getString("tamanho", "reset")
        val densidade = prefs.getString("densidade", "reset")
        Shell.rodar("wm size $tamanho && wm density $densidade")
        prefs.edit().remove("tamanho").remove("densidade").commit()
    })

fun ajustes(hz: Int) = listOf(
    config("hz", "Tela em $hz Hz", "Pede a maior taxa de atualização da tela.",
        Triple("system", "peak_refresh_rate", "$hz.0"), Triple("system", "min_refresh_rate", "$hz.0")),
    config("bateria", "Economia de bateria desligada", "Evita que a economia limite o jogo.",
        Triple("global", "low_power", "0"), Triple("global", "low_power_trigger_level", "0")),
    config("animacoes", "Animações mais rápidas", "Deixa o sistema mais ágil (não muda o FPS do jogo).",
        Triple("global", "window_animation_scale", "0.5"),
        Triple("global", "transition_animation_scale", "0.5"),
        Triple("global", "animator_duration_scale", "0.5")),
    config("desfoque", "Sem desfoque nas janelas", "Poupa um pouco a parte gráfica.",
        Triple("global", "disable_window_blurs", "1")),
    config("brilho", "Brilho automático desligado", "A tela não escurece no meio da partida.",
        Triple("system", "screen_brightness_mode", "0")),
    config("dns", "DNS da Cloudflare", "Pode ajudar a conectar. Não garante ping menor.",
        Triple("global", "private_dns_mode", "hostname"),
        Triple("global", "private_dns_specifier", "one.one.one.one")),
    resolucao,
    Ajuste("fixo", "Desempenho fixo", "Clocks estáveis. Pode esquentar; desligue se piorar.",
        { Shell.rodar("cmd power set-fixed-performance-mode-enabled true") },
        { Shell.rodar("cmd power set-fixed-performance-mode-enabled false") }),
)

val acoes = listOf(
    "Otimizar Free Fire MAX (pode demorar)" to "cmd package compile -m speed -f $JOGO",
    "Liberar RAM" to "am kill-all",
    "Limpar cache de todos os apps" to "pm trim-caches 999G",
)
