package com.nuvio.tv.core.painel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Logo do app vinda do painel (menu Logo). Fica guardada no aparelho,
 * e a tela muda sozinha quando o painel manda uma logo nova.
 */
object PainelMarca {
    private const val PREFS = "painel_sessao"
    private const val K_LOGO = "logo"

    var logo by mutableStateOf<String?>(null)
        private set
    private var iniciado = false

    fun iniciar(context: Context) {
        if (iniciado) return
        iniciado = true
        logo = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(K_LOGO, null)
            ?.takeIf { it.startsWith("http") }
    }

    fun definir(context: Context, url: String?) {
        val limpo = url?.trim()?.takeIf { it.startsWith("http") }
        iniciado = true
        if (limpo == logo) return
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(K_LOGO, limpo)
            .apply()
        logo = limpo
    }
}
