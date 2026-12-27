package com.rafael.gamebooster

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray

/** SEMPRE: vale assim que liga. ANTES: roda ao abrir o jogo. DURANTE: liga com o jogo e desfaz ao sair. */
enum class Quando(val titulo: String) { ANTES("ANTES DE JOGAR"), DURANTE("DURANTE O JOGO"), SEMPRE("SEMPRE ATIVO") }

class Ajuste(
    val id: String, val aba: String, val quando: Quando, val titulo: String, val descricao: String,
    val aplicar: Sessao.() -> Unit,
)

/**
 * Faz mudanças e anota como desfazer cada uma, para restaurar mesmo se o app for fechado.
 * A anotação é uma lista [tipo, dados...] guardada por ajuste.
 */
class Sessao(val app: Context, val prefs: SharedPreferences, private val dono: String, val jogo: String) {
    private val chave = "desfazer_$dono"

    private fun anotar(vararg passo: String) {
        val lista = JSONArray(prefs.getString(chave, "[]"))
        lista.put(JSONArray(passo.toList()))
        prefs.edit().putString(chave, lista.toString()).commit()
    }

    /** Roda um comando e guarda o comando que desfaz. */
    fun comando(fazer: String, desfazer: String? = null) {
        if (desfazer != null) anotar("sh", desfazer)
        Shell.rodar(fazer)
    }

    fun config(area: String, nome: String, valor: String) {
        val antes = Shell.rodar("settings get $area $nome")
        if (antes == valor) return
        anotar("sh", if (antes == "null") "settings delete $area $nome" else "settings put $area $nome '$antes'")
        Shell.rodar("settings put $area $nome '$valor'")
        check(Shell.rodar("settings get $area $nome") == valor) { "o celular não aceitou o ajuste" }
    }

    fun tela(escala: Double) {
        val tamanho = Shell.rodar("wm size")
        val densidade = Shell.rodar("wm density")
        val (largura, altura) = numero(tamanho, "Physical")!!.split("x").map { it.toInt() }
        val dpi = numero(densidade, "Physical")!!.toInt()
        val antesTamanho = numero(tamanho, "Override") ?: "reset"
        val antesDpi = numero(densidade, "Override") ?: "reset"
        anotar("sh", "wm size $antesTamanho; wm density $antesDpi")
        Shell.rodar("wm size ${(largura * escala).toInt()}x${(altura * escala).toInt()} && wm density ${(dpi * escala).toInt()}")
    }

    fun densidade(fator: Double) {
        val texto = Shell.rodar("wm density")
        val atual = (numero(texto, "Override") ?: numero(texto, "Physical"))!!.toInt()
        anotar("sh", "wm density ${numero(texto, "Override") ?: "reset"}")
        Shell.rodar("wm density ${(atual * fator).toInt()}")
    }

    private fun numero(texto: String, rotulo: String) =
        Regex("$rotulo[^:]*: (\\d+(x\\d+)?)").find(texto)?.groupValues?.get(1)

    fun naoPerturbe() {
        val avisos = app.getSystemService(NotificationManager::class.java)
        check(avisos.isNotificationPolicyAccessGranted) { "libere o acesso ao Não Perturbe" }
        anotar("dnd", avisos.currentInterruptionFilter.toString())
        avisos.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
    }

    fun semSync() {
        if (!ContentResolver.getMasterSyncAutomatically()) return
        anotar("sync")
        ContentResolver.setMasterSyncAutomatically(false)
    }

    fun noWifi(): Boolean {
        val rede = app.getSystemService(ConnectivityManager::class.java)
        return rede.getNetworkCapabilities(rede.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun semFoneBluetooth(): Boolean {
        val saida = Shell.rodar("dumpsys bluetooth_manager | grep -iE 'mActiveDevice|ConnectionState' || true")
        return !saida.contains("STATE_CONNECTED") && !Regex("mActiveDevice: *[0-9A-FX]{2}:").containsMatchIn(saida)
    }

    /** Apps pesados instalados (lista fixa; o WhatsApp fica de fora). */
    fun pesados(): List<String> = PESADOS.filter { instalado(it) && it != jogo }

    fun instalado(pacote: String) = app.packageManager.getLaunchIntentForPackage(pacote) != null

    fun uid(pacote: String) = app.packageManager.getApplicationInfo(pacote, 0).uid

    fun appop(pacote: String, op: String) =
        comando("cmd appops set $pacote $op ignore", "cmd appops set $pacote $op default")

    fun desfazer() {
        val lista = JSONArray(prefs.getString(chave, "[]"))
        for (i in lista.length() - 1 downTo 0) {
            val passo = lista.getJSONArray(i)
            try {
                when (passo.getString(0)) {
                    "sh" -> Shell.rodar(passo.getString(1))
                    "dnd" -> app.getSystemService(NotificationManager::class.java)
                        .setInterruptionFilter(passo.getString(1).toInt())
                    "sync" -> ContentResolver.setMasterSyncAutomatically(true)
                }
            } catch (_: Exception) {
            }
        }
        prefs.edit().remove(chave).commit()
    }
}

private val PESADOS = listOf(
    "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.facebook.katana",
    "com.google.android.youtube", "com.kwai.video", "com.snapchat.android", "com.twitter.android",
    "com.netflix.mediaclient", "com.spotify.music",
)

fun compilar(pacote: String) = Shell.rodar("cmd package compile -m speed -f $pacote")

fun ajustes(hz: Int): List<Ajuste> {
    val antes = Quando.ANTES
    val durante = Quando.DURANTE
    val sempre = Quando.SEMPRE
    fun a(id: String, aba: String, q: Quando, t: String, d: String, f: Sessao.() -> Unit) = Ajuste(id, aba, q, t, d, f)
    return listOf(
        a("compilar", "BOOSTERS", antes, "Anti-Travadas", "Pré-compila o jogo ao abrir (a 1ª vez demora)") { compilar(jogo) },
        a("abertura", "BOOSTERS", antes, "Boost de Abertura", "Desempenho fixo no 1º minuto") {
            Shell.rodar("cmd power set-fixed-performance-mode-enabled true")
            Thread.sleep(60_000)
            if (!prefs.getBoolean("fixo", false)) Shell.rodar("cmd power set-fixed-performance-mode-enabled false")
        },
        a("hz", "BOOSTERS", antes, "Hz Máximo", "Pede a tela em $hz Hz durante o jogo") {
            config("system", "peak_refresh_rate", "$hz.0")
            config("system", "min_refresh_rate", "$hz.0")
        },
        a("autocompilar", "BOOSTERS", antes, "Anti-Travadas Automático", "Jogo atualizou? Otimiza sozinho") {
            val versao = app.packageManager.getPackageInfo(jogo, 0).lastUpdateTime
            if (prefs.getLong("versao_$jogo", 0) != versao) {
                compilar(jogo)
                prefs.edit().putLong("versao_$jogo", versao).commit()
            }
        },
        a("ram", "BOOSTERS", antes, "Espremer RAM", "Libera RAM de apps em segundo plano") { Shell.rodar("am kill-all") },
        a("compactar", "BOOSTERS", antes, "Compactar Memória", "Comprime a memória dos apps pesados") {
            for (p in pesados()) try { Shell.rodar("am compact full $p") } catch (_: Exception) {}
        },
        a("congelar", "BOOSTERS", durante, "Congelar 2º Plano", "Fecha redes sociais e apps de vídeo") {
            for (p in pesados()) Shell.rodar("am force-stop $p")
        },
        a("sync", "BOOSTERS", durante, "Pausar Sync e Busca", "Sem sincronização nem busca em 2º plano") {
            semSync()
            Shell.rodar("am force-stop com.google.android.googlequicksearchbox")
        },
        a("foco", "BOOSTERS", durante, "Foco no Jogo", "Não Perturbe ligado") { naoPerturbe() },

        a("escala90", "GPU", durante, "Resolução do Jogo 90%", "Android 13+: menos pixels só no jogo") {
            comando("cmd game set --downscale 0.9 $jogo", "cmd game reset $jogo")
        },
        a("escala70", "GPU", durante, "Resolução do Jogo 70%", "Android 13+: imagem menos nítida, mais FPS") {
            comando("cmd game set --downscale 0.7 $jogo", "cmd game reset $jogo")
        },
        a("tela", "GPU", durante, "Tela em Baixa Resolução", "Reduz a tela toda para 2/3") { tela(2.0 / 3) },
        a("fixo", "GPU", durante, "Desempenho Fixo", "Clocks estáveis; pode esquentar") {
            comando("cmd power set-fixed-performance-mode-enabled true", "cmd power set-fixed-performance-mode-enabled false")
        },

        a("backup", "CPU", durante, "Pausar Backup", "Sem backup do Google no jogo") {
            if (Shell.rodar("bmgr enabled").contains("enabled")) comando("bmgr enable false", "bmgr enable true")
        },
        a("alarmes", "CPU", durante, "Bloqueio de Alarmes", "Apps pesados sem tarefas agendadas") {
            for (p in pesados()) appop(p, "SCHEDULE_EXACT_ALARM")
        },
        a("dexopt", "CPU", durante, "Pausar Compilação", "Android 14+: não otimiza apps na partida") {
            comando("pm bg-dexopt-job --disable", "pm bg-dexopt-job --enable")
        },
        a("despertar", "CPU", durante, "Bloqueio de Despertar", "Apps pesados não acordam a CPU") {
            for (p in pesados()) appop(p, "WAKE_LOCK")
        },
        a("loja", "CPU", durante, "Pausar Loja", "Play Store sem rodar em 2º plano") {
            appop("com.android.vending", "RUN_ANY_IN_BACKGROUND")
            Shell.rodar("am force-stop com.android.vending")
        },
        a("noturna", "CPU", sempre, "Otimização de Apps", "Roda agora; deixe carregando (demora)") {
            Shell.rodar("cmd package bg-dexopt-job")
        },
        a("trim", "CPU", sempre, "Armazenamento Rápido", "Organiza o espaço livre (fstrim)") { Shell.rodar("sm fstrim") },
        a("cache", "CPU", sempre, "Limpar Cache Geral", "Apaga o cache de todos os apps agora") { Shell.rodar("pm trim-caches 999G") },

        a("portal", "REDE", durante, "Sem Teste de Wi-Fi", "O Wi-Fi não cai por engano") {
            config("global", "captive_portal_mode", "0")
        },
        a("wifi", "REDE", durante, "Travar no Wi-Fi", "Desliga dados móveis se estiver no Wi-Fi") {
            if (noWifi()) comando("svc data disable", "svc data enable")
        },
        a("troca", "REDE", durante, "Sem Troca de Rede", "Fica no Wi-Fi quando ele oscila") {
            config("global", "network_avoid_bad_wifi", "0")
        },
        a("cortar", "REDE", durante, "Internet pro Jogo", "Corta dados móveis em 2º plano dos apps pesados") {
            for (p in pesados()) comando("cmd netpolicy add restrict-background-blacklist ${uid(p)}",
                "cmd netpolicy remove restrict-background-blacklist ${uid(p)}")
        },
        a("economia", "REDE", durante, "Economia Só pro Jogo", "Economia de dados em tudo, menos no jogo") {
            comando("cmd netpolicy add restrict-background-whitelist ${uid(jogo)}",
                "cmd netpolicy remove restrict-background-whitelist ${uid(jogo)}")
            comando("cmd netpolicy set restrict-background true", "cmd netpolicy set restrict-background false")
        },
        a("nuvem", "REDE", durante, "Pausar Nuvem", "Sem backup de fotos no jogo") {
            for (p in listOf("com.google.android.apps.photos", "com.google.android.apps.docs"))
                if (instalado(p)) appop(p, "RUN_ANY_IN_BACKGROUND")
        },
        a("bluetooth", "REDE", durante, "Bluetooth Off no Jogo", "Só quando não há fone conectado") {
            if (Shell.rodar("settings get global bluetooth_on") == "1" && semFoneBluetooth())
                comando("svc bluetooth disable", "svc bluetooth enable")
        },
        a("nfc", "REDE", durante, "NFC Off no Jogo", "Um rádio a menos ligado") {
            if (Shell.rodar("dumpsys nfc | grep -m1 mState || true").contains("on"))
                comando("svc nfc disable", "svc nfc enable")
        },
        a("dns", "REDE", sempre, "DNS da Cloudflare", "Pode ajudar a conectar; não garante ping menor") {
            config("global", "private_dns_mode", "hostname")
            config("global", "private_dns_specifier", "one.one.one.one")
        },

        a("animacoes", "VISUAL", sempre, "Animações Rápidas", "Sistema mais ágil (não muda o FPS do jogo)") {
            for (n in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"))
                config("global", n, "0.5")
        },
        a("desfoque", "VISUAL", sempre, "Sem Desfoque", "Poupa a parte gráfica") { config("global", "disable_window_blurs", "1") },
        a("brilho", "VISUAL", durante, "Brilho Travado", "A tela não escurece na partida") {
            config("system", "screen_brightness_mode", "0")
        },

        a("toque", "TOQUE", durante, "Toque Rápido", "Toque longo em 250 ms") { config("secure", "long_press_timeout", "250") },
        a("duplo", "TOQUE", durante, "Toque Duplo Rápido", "Toques múltiplos mais rápidos") {
            config("secure", "multi_press_timeout", "200")
        },
        a("bordas", "TOQUE", durante, "Bordas Livres", "Sem gesto de voltar nas laterais") {
            config("secure", "back_gesture_inset_scale_left", "0")
            config("secure", "back_gesture_inset_scale_right", "0")
        },
        a("botoes", "TOQUE", durante, "Navegação Fixa", "3 botões durante o jogo") {
            if (Shell.rodar("settings get secure navigation_mode") == "2") comando(
                "cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton",
                "cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
        },
        a("rotacao", "TOQUE", durante, "Rotação Travada", "A tela não gira na partida") {
            config("system", "user_rotation", "1")
            config("system", "accelerometer_rotation", "0")
        },
        a("vibracao", "TOQUE", durante, "Sem Vibração", "Toques sem vibrar") { config("system", "haptic_feedback_enabled", "0") },
        a("dpi", "TOQUE", durante, "DPI no Jogo", "DPI 10% maior só durante o jogo") { densidade(1.1) },
    )
}
