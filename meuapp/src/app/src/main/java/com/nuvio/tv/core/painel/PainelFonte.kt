package com.nuvio.tv.core.painel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Tamanho da letra do app (tela Conta). Vale para o app todo e fica guardado no aparelho.
 */
object PainelFonte {
    class Opcao(val nome: String, val escala: Float)

    val opcoes = listOf(
        Opcao("Muito pequena", 0.85f),
        Opcao("Pequena", 0.92f),
        Opcao("Normal", 1.0f),
        Opcao("Grande", 1.12f),
        Opcao("Muito grande", 1.25f)
    )
    const val NORMAL = 2

    private const val PREFS = "painel_fonte"
    private const val K_NIVEL = "nivel"

    var nivel by mutableIntStateOf(NORMAL)
        private set

    val escala: Float get() = opcoes[nivel.coerceIn(0, opcoes.lastIndex)].escala

    fun iniciar(context: Context) {
        nivel = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(K_NIVEL, NORMAL)
            .coerceIn(0, opcoes.lastIndex)
    }

    fun definir(context: Context, novo: Int) {
        nivel = novo.coerceIn(0, opcoes.lastIndex)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(K_NIVEL, nivel).apply()
    }
}
