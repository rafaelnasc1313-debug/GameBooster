package com.rafael.gamebooster

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Executa comandos com a permissão do Shizuku. Não chamar na thread da tela. */
object Shell {
    fun ligado() = Shizuku.pingBinder()

    fun permitido() = ligado() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    fun rodar(comando: String): String {
        val metodo = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        metodo.isAccessible = true
        val processo = metodo.invoke(null, arrayOf("sh", "-c", "($comando) 2>&1"), null, null) as Process
        val saida = processo.inputStream.bufferedReader().readText().trim()
        val codigo = processo.waitFor()
        if (codigo != 0) throw IllegalStateException(saida.ifEmpty { "código $codigo" })
        return saida
    }
}
