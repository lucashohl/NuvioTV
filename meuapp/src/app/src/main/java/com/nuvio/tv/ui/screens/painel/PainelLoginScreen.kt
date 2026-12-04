@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.painel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.painel.PainelEstado
import com.nuvio.tv.core.painel.PainelSessao
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * Tela de ativação: mostra o código do aparelho (que o revendedor cadastra no painel)
 * e confere sozinha até o acesso ser liberado.
 */
@Composable
fun PainelLoginScreen(
    sessao: PainelSessao,
    onSair: () -> Unit
) {
    val estado by sessao.estado.collectAsState()
    val escopo = rememberCoroutineScope()
    var mostrandoLogin by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }
    val focoPrincipal = remember { FocusRequester() }

    BackHandler {
        if (mostrandoLogin) mostrandoLogin = false else onSair()
    }

    // Confere sozinho enquanto o aparelho não for liberado.
    LaunchedEffect(Unit) {
        sessao.verificar()
        while (true) {
            delay(10_000L)
            if (!mostrandoLogin && sessao.estado.value !is PainelEstado.Liberado) {
                sessao.verificar(forcar = true)
            }
        }
    }

    LaunchedEffect(mostrandoLogin) {
        if (!mostrandoLogin) {
            delay(150L)
            runCatching { focoPrincipal.requestFocus() }
        }
    }

    val atual = estado
    val titulo = when (atual) {
        is PainelEstado.Verificando -> "Conectando…"
        is PainelEstado.Liberado -> "Tudo certo!"
        is PainelEstado.Bloqueado -> when (atual.tipo) {
            "pendente" -> "Ative seu aparelho"
            "vencido" -> "Assinatura vencida"
            "bloqueado" -> "Acesso bloqueado"
            "rede" -> "Sem conexão"
            else -> "Não foi possível entrar"
        }
    }
    val mensagem = when (atual) {
        is PainelEstado.Verificando -> "Consultando o servidor…"
        is PainelEstado.Liberado -> atual.aviso
        is PainelEstado.Bloqueado -> atual.mensagem
    }
    val mensagemDeErro = atual is PainelEstado.Bloqueado && atual.tipo != "pendente"

    val zap = sessao.whatsapp
    val conteudoQr = if (zap.isNotEmpty()) {
        val texto = "Olá! Quero ativar meu aparelho no ${sessao.nomeApp}. Código: ${sessao.codigo}"
        "https://wa.me/$zap?text=" + URLEncoder.encode(texto, "UTF-8").replace("+", "%20")
    } else {
        sessao.codigo
    }
    val qr = remember(conteudoQr) { QrCodeGenerator.generate(conteudoQr, 512).asImageBitmap() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background),
        contentAlignment = Alignment.Center
    ) {
        // Celular deitado tem pouca altura: tudo fica menor e a tela rola.
        val compacto = maxHeight < 520.dp || maxWidth < 840.dp
        Row(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(
                    horizontal = if (compacto) 24.dp else 64.dp,
                    vertical = if (compacto) 12.dp else 40.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(if (compacto) 24.dp else 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                BrandWordmark(
                    contentDescription = sessao.nomeApp,
                    modifier = Modifier.height(if (compacto) 30.dp else 44.dp)
                )
                Spacer(modifier = Modifier.height(if (compacto) 10.dp else 28.dp))
                Text(
                    text = titulo,
                    style = if (compacto) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = NuvioTheme.colors.TextPrimary
                )
                Spacer(modifier = Modifier.height(if (compacto) 8.dp else 18.dp))

                if (mostrandoLogin) {
                    FormularioLogin(sessao = sessao, onVoltar = { mostrandoLogin = false })
                } else {
                    Text(
                        text = "CÓDIGO DO APARELHO",
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(14.dp))
                            .border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(14.dp))
                            .padding(horizontal = if (compacto) 18.dp else 26.dp, vertical = if (compacto) 8.dp else 14.dp)
                    ) {
                        Text(
                            text = sessao.codigo,
                            fontSize = if (compacto) 28.sp else 40.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp,
                            color = NuvioTheme.colors.TextPrimary
                        )
                    }
                    if (sessao.usandoUsuarioSenha) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Entrando com usuário e senha.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(if (compacto) 8.dp else 16.dp))
                    if (mensagem.isNotBlank()) {
                        Text(
                            text = mensagem,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (mensagemDeErro) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(
                        text = "A liberação é conferida sozinha a cada 10 segundos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextTertiary
                    )
                    Spacer(modifier = Modifier.height(if (compacto) 12.dp else 26.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                escopo.launch {
                                    ocupado = true
                                    sessao.verificar(forcar = true)
                                    ocupado = false
                                }
                            },
                            enabled = !ocupado,
                            modifier = Modifier.focusRequester(focoPrincipal)
                        ) {
                            Text(text = if (ocupado) "Verificando…" else "Verificar agora")
                        }
                        if (sessao.usandoUsuarioSenha) {
                            Button(onClick = { escopo.launch { sessao.usarCodigoDoAparelho() } }) {
                                Text(text = "Usar código do aparelho")
                            }
                        } else if (sessao.permiteUsuarioSenha) {
                            Button(onClick = { mostrandoLogin = true }) {
                                Text(text = "Usuário e senha")
                            }
                        }
                        Button(onClick = onSair) {
                            Text(text = "Sair")
                        }
                    }
                }
            }

            if (!mostrandoLogin) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bitmap = qr,
                        contentDescription = null,
                        modifier = Modifier.size(if (compacto) 130.dp else 220.dp)
                    )
                    Spacer(modifier = Modifier.height(if (compacto) 6.dp else 12.dp))
                    Text(
                        text = if (zap.isNotEmpty()) "Aponte a câmera do celular\npara falar com o suporte" else "Código do aparelho",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun FormularioLogin(
    sessao: PainelSessao,
    onVoltar: () -> Unit
) {
    var usuario by remember { mutableStateOf("") }
    var senha by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf("") }
    var enviando by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()
    val focoUsuario = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150L)
        runCatching { focoUsuario.requestFocus() }
    }

    Column(
        modifier = Modifier.widthIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Entre com o usuário e a senha que o seu revendedor passou.",
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextSecondary
        )
        Campo(
            valor = usuario,
            aoMudar = { usuario = it },
            rotulo = "Usuário",
            ehSenha = false,
            modifier = Modifier.focusRequester(focoUsuario)
        )
        Campo(
            valor = senha,
            aoMudar = { senha = it },
            rotulo = "Senha",
            ehSenha = true
        )
        if (erro.isNotBlank()) {
            Text(
                text = erro,
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.Error
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    escopo.launch {
                        enviando = true
                        erro = ""
                        val resultado = sessao.entrarComUsuario(usuario, senha)
                        enviando = false
                        if (resultado != null) erro = resultado
                    }
                },
                enabled = !enviando && usuario.isNotBlank() && senha.isNotBlank()
            ) {
                Text(text = if (enviando) "Entrando…" else "Entrar")
            }
            Button(onClick = onVoltar) {
                Text(text = "Voltar")
            }
        }
    }
}

@Composable
private fun Campo(
    valor: String,
    aoMudar: (String) -> Unit,
    rotulo: String,
    ehSenha: Boolean,
    modifier: Modifier = Modifier
) {
    var focado by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = rotulo,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextSecondary
        )
        BasicTextField(
            value = valor,
            onValueChange = aoMudar,
            singleLine = true,
            visualTransformation = if (ehSenha) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (ehSenha) KeyboardType.Password else KeyboardType.Text,
                imeAction = if (ehSenha) ImeAction.Done else ImeAction.Next
            ),
            textStyle = TextStyle(color = NuvioTheme.colors.TextPrimary, fontSize = 20.sp),
            cursorBrush = SolidColor(NuvioTheme.colors.TextPrimary),
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { focado = it.isFocused }
                .border(
                    width = if (focado) 3.dp else 1.dp,
                    color = if (focado) NuvioTheme.colors.FocusRing else NuvioTheme.colors.Border,
                    shape = RoundedCornerShape(12.dp)
                )
                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}
