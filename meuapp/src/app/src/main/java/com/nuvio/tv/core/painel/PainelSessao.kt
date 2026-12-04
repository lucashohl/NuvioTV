package com.nuvio.tv.core.painel

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.local.AppOnboardingDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.domain.repository.AddonRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Endereço do addon do painel guardado no aparelho (null = ainda não ativado). */
fun painelAddonUrl(context: Context): String? =
    context.getSharedPreferences("painel_sessao", Context.MODE_PRIVATE)
        .getString("addon_url", null)
        ?.takeIf { it.isNotBlank() }

/** Situação do acesso deste aparelho no painel. */
sealed class PainelEstado {
    /** Primeira abertura: ainda consultando o painel. */
    data object Verificando : PainelEstado()

    /** Pode usar o app. [aviso] = recado do painel (ex.: "vence em 3 dias"). */
    data class Liberado(val aviso: String) : PainelEstado()

    /**
     * Não pode usar o app.
     * [tipo]: pendente | vencido | bloqueado | erro | rede
     */
    data class Bloqueado(val tipo: String, val mensagem: String) : PainelEstado()
}

/**
 * Faz o login do aparelho no painel (por código do aparelho ou usuário/senha)
 * e instala sozinho o addon com as listas do cliente.
 */
@Singleton
class PainelSessao @Inject constructor(
    @ApplicationContext private val context: Context,
    private val addonRepository: AddonRepository,
    private val addonPreferences: AddonPreferences,
    private val onboarding: AppOnboardingDataStore,
    private val layoutPreferences: LayoutPreferenceDataStore,
    private val experienceMode: ExperienceModeDataStore
) {
    private companion object {
        const val TAG = "PainelSessao"
        const val K_ADDON = "addon_url"
        const val K_VERSAO = "versao"
        const val K_AVISO = "aviso"
        const val K_NOME = "nome"
        const val K_WHATSAPP = "whatsapp"
        const val K_PERMITE_USUARIO = "permite_usuario"
        const val K_USUARIO = "usuario"
        const val K_SENHA = "senha"
        const val CAMINHO_ADDON = "/api/nuvio/a/"
    }

    private val prefs = context.getSharedPreferences("painel_sessao", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()
    private val trava = Mutex()
    private var ultimaVerificacao = 0L

    /** Código fixo deste aparelho, no formato de MAC (é o que o revendedor cadastra). */
    val codigo: String = gerarCodigo()

    private val _estado = MutableStateFlow<PainelEstado>(
        if (prefs.getString(K_ADDON, null) != null) {
            PainelEstado.Liberado(prefs.getString(K_AVISO, "").orEmpty())
        } else {
            PainelEstado.Verificando
        }
    )
    val estado: StateFlow<PainelEstado> = _estado.asStateFlow()

    val nomeApp: String get() = prefs.getString(K_NOME, null)?.takeIf { it.isNotBlank() } ?: PainelConfig.NOME_APP
    val whatsapp: String get() = prefs.getString(K_WHATSAPP, "").orEmpty().filter { it.isDigit() }
    val permiteUsuarioSenha: Boolean get() = prefs.getBoolean(K_PERMITE_USUARIO, true)
    val usandoUsuarioSenha: Boolean get() = !prefs.getString(K_USUARIO, null).isNullOrEmpty()

    /**
     * Consulta o painel. Sem [forcar], ignora chamadas repetidas em menos de 15 s
     * (o app chama ao abrir e ao voltar para a tela).
     */
    suspend fun verificar(forcar: Boolean = false) {
        trava.withLock {
            val agora = System.currentTimeMillis()
            if (!forcar && agora - ultimaVerificacao < 15_000L) return
            ultimaVerificacao = agora
            consultar()
        }
    }

    /** Tenta entrar com usuário e senha. Devolve a mensagem de erro, ou null se deu certo. */
    suspend fun entrarComUsuario(usuario: String, senha: String): String? {
        val anterior = prefs.getString(K_USUARIO, null) to prefs.getString(K_SENHA, null)
        prefs.edit().putString(K_USUARIO, usuario.trim()).putString(K_SENHA, senha).apply()
        verificar(forcar = true)
        val atual = _estado.value
        if (atual is PainelEstado.Bloqueado && (atual.tipo == "erro" || atual.tipo == "pendente")) {
            // Não deu: volta para o login de antes.
            prefs.edit().putString(K_USUARIO, anterior.first).putString(K_SENHA, anterior.second).apply()
            return atual.mensagem
        }
        if (atual is PainelEstado.Bloqueado && atual.tipo == "rede") return atual.mensagem
        return null
    }

    /** Volta a entrar pelo código do aparelho. */
    suspend fun usarCodigoDoAparelho() {
        prefs.edit().remove(K_USUARIO).remove(K_SENHA).apply()
        verificar(forcar = true)
    }

    private suspend fun consultar() = withContext(Dispatchers.IO) {
        val usuario = prefs.getString(K_USUARIO, null)
        val corpo = JSONObject().apply {
            put("mac", codigo)
            put("aparelho", "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80))
            put("versao", BuildConfig.VERSION_NAME)
            if (!usuario.isNullOrEmpty()) {
                put("usuario", usuario)
                put("senha", prefs.getString(K_SENHA, "").orEmpty())
            }
        }

        val resposta: JSONObject? = try {
            val pedido = Request.Builder()
                .url(PainelConfig.URL_PAINEL.trimEnd('/') + "/api/nuvio/login.php")
                .post(corpo.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(pedido).execute().use { r ->
                val texto = r.body?.string().orEmpty()
                if (texto.isBlank()) null else JSONObject(texto)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao consultar o painel", e)
            null
        }

        if (resposta == null) {
            // Sem internet ou painel fora do ar: quem já estava liberado continua usando.
            _estado.value = if (prefs.getString(K_ADDON, null) != null) {
                PainelEstado.Liberado(prefs.getString(K_AVISO, "").orEmpty())
            } else {
                PainelEstado.Bloqueado("rede", "Sem conexão com o servidor. Confira a internet e tente de novo.")
            }
            return@withContext
        }

        resposta.optJSONObject("app")?.let { app ->
            PainelMarca.definir(context, app.optString("logo"))
            prefs.edit()
                .putString(K_NOME, app.optString("nome"))
                .putString(K_WHATSAPP, app.optString("whatsapp"))
                .putBoolean(K_PERMITE_USUARIO, app.optBoolean("login_usuario", true))
                .apply()
        }

        val estado = resposta.optString("estado")
        val mensagem = resposta.optString("mensagem")
        if (estado == "ok") {
            val url = resposta.optString("addon_url").trimEnd('/')
            val versao = resposta.optString("versao")
            if (url.isBlank()) {
                _estado.value = PainelEstado.Bloqueado("erro", "Resposta inválida do painel.")
                return@withContext
            }
            try {
                aplicarAddon(url, versao)
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao instalar o addon", e)
            }
            onboarding.setHasSeenAuthQrOnFirstLaunch(true)
            prepararPrimeiroUso()
            prefs.edit()
                .putString(K_ADDON, url)
                .putString(K_VERSAO, versao)
                .putString(K_AVISO, mensagem)
                .apply()
            _estado.value = PainelEstado.Liberado(mensagem)
        } else {
            // O painel respondeu que não pode: tira a liberação guardada.
            prefs.edit().remove(K_ADDON).remove(K_VERSAO).remove(K_AVISO).apply()
            _estado.value = PainelEstado.Bloqueado(
                estado.ifBlank { "erro" },
                mensagem.ifBlank { "Não foi possível liberar o acesso." }
            )
        }
    }

    /** Deixa instalado só o addon atual do painel (os outros addons do usuário ficam). */
    private suspend fun aplicarAddon(url: String, versao: String) {
        val instalados = addonPreferences.installedAddonUrls.first()
        val iguais = { a: String, b: String -> a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true) }

        // Remove endereços antigos do painel (token anterior) e os addons padrão do Nuvio.
        for (antigo in instalados) {
            val doPainel = antigo.contains(CAMINHO_ADDON)
            val padrao = antigo.contains("v3-cinemeta.strem.io") || antigo.contains("opensubtitles-v3.strem.io")
            if ((doPainel || padrao) && !iguais(antigo, url)) addonRepository.removeAddon(antigo)
        }
        if (instalados.none { iguais(it, url) }) addonRepository.addAddon(url)

        // O nosso fica em primeiro.
        val ordem = addonPreferences.installedAddonUrls.first()
        val nosso = ordem.firstOrNull { iguais(it, url) }
        if (nosso != null && ordem.firstOrNull() != nosso) {
            addonRepository.setAddonOrder(listOf(nosso) + ordem.filterNot { it == nosso })
        }

        // Listas mudaram no painel: recarrega as fileiras.
        if (versao != prefs.getString(K_VERSAO, null) || prefs.getString(K_ADDON, null) != url) {
            addonRepository.fetchAddon(url)
        }
    }

    /** Na primeira liberação, pula as telas de escolha do Nuvio: modo simples e tela inicial moderna. */
    private suspend fun prepararPrimeiroUso() {
        try {
            if (!layoutPreferences.hasChosenLayout.first()) layoutPreferences.setLayout(HomeLayout.MODERN)
            if (experienceMode.mode.first() == null) experienceMode.setMode(ExperienceMode.ESSENTIAL)
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao preparar o primeiro uso", e)
        }
    }

    @SuppressLint("HardwareIds")
    private fun gerarCodigo(): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: prefs.getString("id_reserva", null)
            ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("id_reserva", it).apply() }
        val hash = MessageDigest.getInstance("SHA-256").digest((id + "|" + context.packageName).toByteArray())
        return (0 until 6).joinToString(":") { "%02X".format(hash[it].toInt() and 0xFF) }
    }
}
