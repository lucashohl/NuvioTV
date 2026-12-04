package com.nuvio.tv.core.painel

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Chamadas simples ao painel/addon usadas pelas telas Filmes, Séries, Canais e Conta. */
object PainelRede {
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .build()

    fun codificar(valor: String): String = URLEncoder.encode(valor, "UTF-8").replace("+", "%20")

    suspend fun pegar(url: String): JSONObject? = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val texto = r.body?.string().orEmpty()
                if (texto.isBlank()) null else JSONObject(texto)
            }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun enviar(url: String, corpo: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val pedido = Request.Builder()
                .url(url)
                .post(corpo.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(pedido).execute().use { r ->
                val texto = r.body?.string().orEmpty()
                if (texto.isBlank()) null else JSONObject(texto)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Primeiro endereço de vídeo que o addon devolve para um item (filme, episódio ou canal). */
    suspend fun enderecoDoVideo(base: String, tipo: String, id: String): String? {
        val r = pegar("$base/stream/$tipo/${codificar(id)}.json") ?: return null
        val lista = r.optJSONArray("streams") ?: return null
        for (i in 0 until lista.length()) {
            val url = lista.optJSONObject(i)?.optString("url").orEmpty()
            if (url.startsWith("http")) return url
        }
        return null
    }
}

/** Versão das listas guardada no aparelho: muda quando o cliente troca de lista no menu Conta. */
fun painelVersao(context: Context): String =
    context.getSharedPreferences("painel_sessao", Context.MODE_PRIVATE).getString("versao", "").orEmpty()

/** Código de acesso do aparelho (o fim do endereço do addon). */
fun painelToken(context: Context): String? =
    painelAddonUrl(context)?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.length == 32 }
