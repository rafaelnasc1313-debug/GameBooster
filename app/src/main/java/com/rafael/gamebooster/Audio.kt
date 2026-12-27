package com.rafael.gamebooster

import android.content.SharedPreferences
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

/** Efeitos no som geral (sessão 0). Alguns celulares não permitem. */
object Audio {
    /** Ganho em dB para: graves (<250 Hz), médios (até 1,5 kHz), presença (até 5 kHz), agudos. */
    val perfis = linkedMapOf(
        "Sem efeito" to intArrayOf(0, 0, 0, 0),
        "Passos" to intArrayOf(-4, 0, 6, 3),
        "Tiros pesados" to intArrayOf(6, 2, 0, 0),
        "Tiros nítidos" to intArrayOf(-2, 0, 4, 6),
        "Explosões" to intArrayOf(8, 0, -2, 0),
        "Clareza" to intArrayOf(-3, 2, 4, 3),
        "Equilibrado" to intArrayOf(2, 0, 2, 2),
    )
    val extras = listOf(
        Triple("som_passos", "Passos Altos", "Realça passos e recarga"),
        Triple("som_graves", "Graves Fortes", "Explosões e música mais graves"),
        Triple("som_agudos", "Agudos Cristalinos", "Tiros e passos mais definidos"),
        Triple("som_voz", "Clareza de Voz", "Amigos mais claros no chat"),
        Triple("som_volume", "Volume Extra", "Até +6 dB acima do máximo (cuidado com o ouvido)"),
        Triple("som_limite", "Limitador", "Evita estouro e distorção"),
        Triple("som_compressor", "Compressor", "Sons baixos sobem, estrondos descem"),
    )

    private var equalizador: Equalizer? = null
    private var volume: LoudnessEnhancer? = null
    private var dinamica: DynamicsProcessing? = null

    fun perfil(prefs: SharedPreferences) = prefs.getString("perfil_som", "Sem efeito")!!

    fun ativo(prefs: SharedPreferences) = perfil(prefs) != "Sem efeito" || extras.any { prefs.getBoolean(it.first, false) }

    fun aplicar(prefs: SharedPreferences) {
        soltar()
        if (!ativo(prefs)) return
        val ganho = perfis.getValue(perfil(prefs)).copyOf()
        fun soma(a: Int, b: Int, c: Int, d: Int) = intArrayOf(a, b, c, d).forEachIndexed { i, v -> ganho[i] += v }
        fun ligado(id: String) = prefs.getBoolean(id, false)
        if (ligado("som_passos")) soma(-3, 0, 6, 2)
        if (ligado("som_graves")) soma(6, 0, 0, 0)
        if (ligado("som_agudos")) soma(0, 0, 2, 6)
        if (ligado("som_voz")) soma(-2, 4, 3, 0)

        equalizador = Equalizer(0, 0).apply {
            val (minimo, maximo) = bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            for (banda in 0 until numberOfBands) {
                val hz = getCenterFreq(banda.toShort()) / 1000
                val i = if (hz < 250) 0 else if (hz < 1500) 1 else if (hz < 5000) 2 else 3
                setBandLevel(banda.toShort(), (ganho[i] * 100).coerceIn(minimo, maximo).toShort())
            }
            enabled = true
        }
        if (ligado("som_volume")) volume = LoudnessEnhancer(0).apply { setTargetGain(600); enabled = true }
        if (Build.VERSION.SDK_INT >= 28 && (ligado("som_limite") || ligado("som_compressor"))) {
            dinamica = DynamicsProcessing(0).apply {
                if (ligado("som_compressor")) setInputGainAllChannelsTo(6f)
                setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f,
                    if (ligado("som_compressor")) 8f else 20f, if (ligado("som_compressor")) -18f else -2f, 0f))
                enabled = true
            }
        }
    }

    fun soltar() {
        equalizador?.release(); volume?.release(); dinamica?.release()
        equalizador = null; volume = null; dinamica = null
    }
}
