@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import com.nuvio.tv.ui.components.LoadingIndicator
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.painel.PainelFonte
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.painel.PainelConfig
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.core.painel.PainelSessao
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.painel.painelAddonUrl
import com.nuvio.tv.core.painel.painelToken
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

data class PainelListaConta(
    val id: Int,
    val nome: String,
    val status: String,
    val vence: String,
    val ativa: Boolean,
    val podeUsar: Boolean
)

@HiltViewModel
class PainelContaViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessao: PainelSessao
) : ViewModel() {

    var carregando by mutableStateOf(true)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var aviso by mutableStateOf("")
        private set
    var identificacao by mutableStateOf("")
        private set
    var rotuloIdentificacao by mutableStateOf("Código do aparelho")
        private set
    var vencimento by mutableStateOf("")
        private set
    var listas by mutableStateOf<List<PainelListaConta>>(emptyList())
        private set
    var trocando by mutableStateOf<Int?>(null)
        private set
    /** Nome da lista que está sendo carregada (mostra a tela de carregamento). */
    var carregandoLista by mutableStateOf<String?>(null)
        private set
    var erroTroca by mutableStateOf<String?>(null)
        private set
    /** Lista nova pronta: o app reabre na tela inicial já com ela. */
    var pronto by mutableStateOf(false)
        private set
    var suporteQr by mutableStateOf("")
        private set
    var suporteTelefone by mutableStateOf("")
        private set

    private fun endereco(): String = PainelConfig.URL_PAINEL.trimEnd('/') + "/api/nuvio/conta.php"

    fun carregar() {
        viewModelScope.launch {
            val token = painelToken(context)
            if (token == null) {
                erro = "Aparelho ainda não ativado."
                carregando = false
                return@launch
            }
            carregando = listas.isEmpty()
            val r = PainelRede.pegar(endereco() + "?t=" + token)
            aplicar(r)
            carregando = false
        }
    }

    fun escolher(lista: PainelListaConta) {
        if (lista.ativa || !lista.podeUsar || trocando != null) return
        val token = painelToken(context) ?: return
        trocando = lista.id
        aviso = ""
        erroTroca = null
        carregandoLista = lista.nome
        viewModelScope.launch {
            val r = PainelRede.enviar(endereco(), JSONObject().put("t", token).put("lista", lista.id))
            if (r == null || r.optString("estado") == "erro") {
                erroTroca = r?.optString("mensagem")?.takeIf { it.isNotBlank() } ?: "Não foi possível trocar a lista. Tente de novo."
                trocando = null
                return@launch
            }
            aplicar(r)
            // Atualiza o app para a lista nova e espera o conteúdo dela carregar.
            sessao.verificar(forcar = true)
            val base = painelAddonUrl(context)
            val catalogos = base?.let { PainelRede.pegar("$it/manifest.json") }?.optJSONArray("catalogs")
            if (base == null || catalogos == null || catalogos.length() == 0) {
                erroTroca = "A lista \"${lista.nome}\" não trouxe conteúdo agora. Confira essa lista no painel ou tente de novo em alguns minutos."
                trocando = null
                return@launch
            }
            // O servidor baixa a lista na primeira vez: abre a primeira página de cada fileira.
            for (i in 0 until minOf(catalogos.length(), 3)) {
                val c = catalogos.optJSONObject(i) ?: continue
                PainelRede.pegar("$base/catalog/${c.optString("type")}/${PainelRede.codificar(c.optString("id"))}.json")
            }
            trocando = null
            pronto = true
        }
    }

    fun fecharErroTroca() {
        erroTroca = null
        carregandoLista = null
    }

    private fun aplicar(r: JSONObject?) {
        if (r == null) {
            if (listas.isEmpty()) erro = "Não foi possível carregar sua conta. Confira a internet."
            return
        }
        if (r.optString("estado") == "erro" && !r.has("listas")) {
            erro = r.optString("mensagem").ifBlank { "Não foi possível carregar sua conta." }
            return
        }
        erro = null
        val codigo = r.optString("codigo")
        if (codigo.isNotBlank()) {
            identificacao = codigo
            rotuloIdentificacao = "Código do aparelho"
        } else {
            identificacao = r.optString("usuario")
            rotuloIdentificacao = "Usuário"
        }
        val vence = r.optString("vence")
        val dias = if (r.isNull("dias")) null else r.optInt("dias")
        vencimento = when {
            vence.isBlank() -> "Sem data de vencimento"
            dias == null -> "Até $vence"
            dias < 0 -> "Venceu em $vence"
            dias == 0 -> "Vence hoje ($vence)"
            dias == 1 -> "Vence amanhã ($vence)"
            else -> "Até $vence ($dias dias)"
        }
        val arr = r.optJSONArray("listas")
        val novas = mutableListOf<PainelListaConta>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val l = arr.optJSONObject(i) ?: continue
                novas.add(
                    PainelListaConta(
                        id = l.optInt("id"),
                        nome = l.optString("nome"),
                        status = l.optString("status"),
                        vence = l.optString("vence"),
                        ativa = l.optBoolean("ativa"),
                        podeUsar = l.optBoolean("pode_usar")
                    )
                )
            }
        }
        listas = novas
        val suporte = r.optJSONObject("suporte")
        if (suporte != null) {
            suporteQr = suporte.optString("qr")
            suporteTelefone = suporte.optString("telefone")
        }
    }
}

/** Menu "Conta": dados do acesso, escolha da lista em uso e contato do suporte. */
@Composable
fun PainelContaScreen(viewModel: PainelContaViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { viewModel.carregar() }
    val context = LocalContext.current

    // Lista nova carregada: reabre o app na tela inicial já com ela.
    LaunchedEffect(viewModel.pronto) {
        if (viewModel.pronto) {
            val abrir = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (abrir != null) {
                abrir.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                context.startActivity(abrir)
            }
            context.acharActivity()?.finish()
        }
    }

    val carregandoLista = viewModel.carregandoLista
    if (carregandoLista != null) {
        TelaTrocandoLista(
            nome = carregandoLista,
            erro = viewModel.erroTroca,
            onVoltar = viewModel::fecharErroTroca
        )
        return
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(start = 32.dp, top = 24.dp, end = 32.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Conta",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary
            )
            Spacer(modifier = Modifier.height(16.dp))

            val erro = viewModel.erro
            when {
                viewModel.carregando -> PainelAviso(texto = "Carregando…")
                erro != null -> PainelAviso(texto = erro, acao = "Tentar de novo", onAcao = viewModel::carregar)
                else -> LazyColumn(
                    modifier = Modifier.widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    item(key = "dados") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(12.dp))
                                .padding(18.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = viewModel.rotuloIdentificacao,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NuvioTheme.colors.TextSecondary
                                )
                                Text(
                                    text = viewModel.identificacao,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = NuvioTheme.colors.TextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Assinatura",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NuvioTheme.colors.TextSecondary
                                )
                                Text(
                                    text = viewModel.vencimento,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = NuvioTheme.colors.TextPrimary
                                )
                            }
                        }
                    }
                    item(key = "titulo-listas") {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            Text(
                                text = if (viewModel.listas.size > 1) "Suas listas (escolha qual usar)" else "Sua lista",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NuvioTheme.colors.TextPrimary
                            )
                            Text(
                                text = if (viewModel.listas.size > 1) {
                                    "Filmes, Séries e Canais mostram só a lista em uso. As listas nunca se misturam."
                                } else {
                                    "Para adicionar outra lista, fale com o seu revendedor."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = NuvioTheme.colors.TextSecondary
                            )
                        }
                    }
                    items(viewModel.listas, key = { "l${it.id}" }) { lista ->
                        ListaConta(
                            lista = lista,
                            trocando = viewModel.trocando == lista.id,
                            onClick = { viewModel.escolher(lista) }
                        )
                    }
                    item(key = "fonte") {
                        TamanhoDaLetra()
                    }
                    if (viewModel.aviso.isNotBlank()) {
                        item(key = "aviso") {
                            Text(
                                text = viewModel.aviso,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NuvioTheme.colors.TextPrimary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (viewModel.suporteQr.isNotBlank() || viewModel.suporteTelefone.isNotBlank()) {
            Spacer(modifier = Modifier.width(28.dp))
            CartaoSuporte(qr = viewModel.suporteQr, telefone = viewModel.suporteTelefone)
        }
    }
}

@Composable
private fun CartaoSuporte(qr: String, telefone: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(250.dp)
            .padding(top = 58.dp)
            .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(12.dp))
            .padding(18.dp)
    ) {
        Text(
            text = "Suporte e dúvidas",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = NuvioTheme.colors.TextPrimary
        )
        if (qr.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            val imagem = remember(qr) { runCatching { QrCodeGenerator.generate(qr, 512).asImageBitmap() }.getOrNull() }
            if (imagem != null) {
                Image(
                    bitmap = imagem,
                    contentDescription = "QR Code do suporte",
                    modifier = Modifier
                        .size(180.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(6.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Aponte a câmera do celular",
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )
        }
        if (telefone.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "WhatsApp",
                style = MaterialTheme.typography.labelMedium,
                color = NuvioTheme.colors.TextSecondary
            )
            Text(
                text = telefone,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary
            )
        }
    }
}

@Composable
private fun TelaTrocandoLista(nome: String, erro: String?, onVoltar: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (erro == null) {
            LoadingIndicator(color = NuvioTheme.colors.FocusRing)
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Carregando a lista \"$nome\"…",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Na primeira vez pode levar até um minuto. O app volta sozinho para a tela inicial.",
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary
            )
        } else {
            PainelAviso(texto = erro, acao = "Voltar", onAcao = onVoltar)
        }
    }
}

private fun Context.acharActivity(): Activity? {
    var atual: Context? = this
    while (atual is ContextWrapper) {
        if (atual is Activity) return atual
        atual = atual.baseContext
    }
    return null
}

@Composable
private fun ListaConta(lista: PainelListaConta, trocando: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(
            border = if (lista.ativa) {
                Border(border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing), shape = RoundedCornerShape(12.dp))
            } else {
                Border.None
            },
            focusedBorder = Border(
                border = BorderStroke(3.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(12.dp)
            )
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lista.nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = NuvioTheme.colors.TextPrimary
                )
                Text(
                    text = lista.status + if (lista.vence.isNotBlank()) " · até ${lista.vence}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (lista.podeUsar) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.Error
                )
            }
            Text(
                text = when {
                    trocando -> "Trocando…"
                    lista.ativa -> "Em uso"
                    lista.podeUsar -> "Usar esta"
                    else -> "Indisponível"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (lista.ativa) Color.White else NuvioTheme.colors.TextSecondary,
                modifier = if (lista.ativa) {
                    Modifier
                        .background(NuvioTheme.colors.FocusRing, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                } else {
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                }
            )
        }
    }
}

@Composable
private fun TamanhoDaLetra() {
    val context = LocalContext.current
    val densidade = LocalDensity.current
    val escolhido = PainelFonte.nivel
    Column(modifier = Modifier.padding(top = 14.dp)) {
        Text(
            text = "Tamanho da letra",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = NuvioTheme.colors.TextPrimary
        )
        Text(
            text = "Escolha o tamanho mais confortável. Muda na hora, no app todo.",
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PainelFonte.opcoes.forEachIndexed { indice, opcao ->
                val ativo = indice == escolhido
                Card(
                    onClick = { PainelFonte.definir(context, indice) },
                    modifier = Modifier
                        .weight(1f)
                        .height(104.dp),
                    colors = CardDefaults.colors(
                        containerColor = if (ativo) NuvioTheme.colors.FocusRing else NuvioTheme.colors.BackgroundElevated,
                        focusedContainerColor = if (ativo) NuvioTheme.colors.FocusRing else NuvioTheme.colors.BackgroundElevated
                    ),
                    border = CardDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(3.dp, Color.White),
                            shape = RoundedCornerShape(12.dp)
                        )
                    ),
                    shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.05f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // "Aa" desenhado no tamanho real de cada opção (não muda com a escolha atual).
                        Text(
                            text = "Aa",
                            fontSize = with(densidade) { (22.dp * opcao.escala).toSp() },
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = opcao.nome,
                            fontSize = with(densidade) { 12.dp.toSp() },
                            lineHeight = with(densidade) { 14.dp.toSp() },
                            color = if (ativo) Color.White else NuvioTheme.colors.TextSecondary,
                            maxLines = 2,
                            textAlign = TextAlign.Center
                        )
                        if (ativo) {
                            Text(
                                text = "✓ em uso",
                                fontSize = with(densidade) { 11.dp.toSp() },
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
