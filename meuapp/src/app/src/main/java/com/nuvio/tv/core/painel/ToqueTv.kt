package com.nuvio.tv.core.painel

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogWindowProvider
import java.lang.ref.WeakReference
import kotlin.math.hypot

/**
 * Toque na tela (celular e tablet).
 *
 * O app foi feito para controle remoto: os botões e capas da TV só respondem ao "OK" do controle.
 * Aqui um toque rápido vira um "OK" no item tocado (e um toque segurado vira o "OK longo").
 * Arrastar continua rolando as listas normalmente.
 */
object ToqueTv {

    /** Liga o toque numa janela (a do app e a dos diálogos). Pode chamar mais de uma vez. */
    fun instalar(janela: Window) {
        val atual = janela.callback ?: return
        if (atual is Interceptador) return
        janela.callback = Interceptador(atual, janela)
    }

    /** Para usar dentro de um Dialog do Compose: liga o toque na janela do diálogo. */
    @Composable
    fun Janela() {
        val view = LocalView.current
        DisposableEffect(view) {
            var v: Any? = view
            while (v is View) {
                if (v is DialogWindowProvider) {
                    instalar(v.window)
                    break
                }
                v = v.parent
            }
            onDispose { }
        }
    }

    /** Marca um item como "não tocável" (ex.: algo invisível por cima de outro). */
    fun semToque(desligado: Boolean): Modifier =
        if (desligado) Modifier.semantics { disabled() } else Modifier

    /** Área que fecha algo ao ser tocada, sem receber o foco do controle remoto. */
    fun areaQueFecha(aoTocar: () -> Unit): Modifier =
        Modifier
            .focusProperties { canFocus = false }
            .clickable(interactionSource = null, indication = null, onClick = aoTocar)

    private const val TOQUE_LONGO_MS = 500L

    /** Áreas com toque próprio (ex.: o vídeo do player): o toque passa direto para elas. */
    const val TAG_TOQUE_PROPRIO = "painel-toque-proprio"

    private class Alvo(val clique: List<SemanticsNode>, val foco: SemanticsNode?, val proprio: Boolean)

    private class Interceptador(
        private val base: Window.Callback,
        janela: Window
    ) : Window.Callback by base {

        private val janela = WeakReference(janela)
        private val folga = ViewConfiguration.get(janela.context).scaledTouchSlop.toFloat()
        private var x0 = 0f
        private var y0 = 0f
        private var t0 = 0L
        private var toque = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = event.x
                    y0 = event.y
                    t0 = event.eventTime
                    toque = true
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> toque = false
                MotionEvent.ACTION_MOVE -> {
                    if (toque && hypot(event.x - x0, event.y - y0) > folga) toque = false
                }
                MotionEvent.ACTION_UP -> if (toque) {
                    toque = false
                    val longo = event.eventTime - t0 >= TOQUE_LONGO_MS
                    if (tratarToque(event, longo)) return true
                }
            }
            return base.dispatchTouchEvent(event)
        }

        private fun tratarToque(event: MotionEvent, longo: Boolean): Boolean {
            val w = janela.get() ?: return false
            val decor = w.peekDecorView() ?: return false
            val raiz = acharCompose(decor) ?: return false
            val alvo = runCatching { procurar(raiz, x0, y0, decor) }.getOrNull() ?: return false
            if (alvo.clique.isEmpty() && (alvo.proprio || alvo.foco == null)) return false

            // O item da TV recebe o toque como um "OK": cancela o toque comum para não clicar duas vezes.
            val cancelar = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            base.dispatchTouchEvent(cancelar)
            cancelar.recycle()

            decor.post {
                runCatching { executar(alvo, longo) }
            }
            return true
        }

        private fun executar(alvo: Alvo, longo: Boolean) {
            // Do item mais de cima para o de baixo (ex.: o campo de busca e a barra em volta dele).
            for (no in alvo.clique.asReversed()) {
                val cfg = no.config
                val ehCampo = cfg.getOrNull(SemanticsActions.SetText) != null
                val focou = cfg.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
                if (ehCampo && focou == false) continue
                val acao = if (longo) {
                    cfg.getOrNull(SemanticsActions.OnLongClick)?.action ?: cfg.getOrNull(SemanticsActions.OnClick)?.action
                } else {
                    cfg.getOrNull(SemanticsActions.OnClick)?.action
                }
                if (acao != null) {
                    acao.invoke()
                    return
                }
            }
            // Nada clicável (ex.: o vídeo do player): foca a tela e manda um "OK", como no controle.
            val foco = alvo.foco ?: return
            val focou = foco.config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() ?: false
            if (focou) {
                base.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
                base.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
            }
        }
    }

    private fun acharCompose(v: View): ViewRootForTest? {
        if (v is ViewRootForTest) return v
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                val filho = v.getChildAt(i)
                if (filho.visibility != View.VISIBLE) continue
                acharCompose(filho)?.let { return it }
            }
        }
        return null
    }

    private fun procurar(raiz: ViewRootForTest, x: Float, y: Float, decor: View): Alvo {
        // Coordenadas do toque (na janela) para as do Compose.
        val posDecor = IntArray(2).also { decor.getLocationInWindow(it) }
        val ponto = Offset(x + posDecor[0], y + posDecor[1])
        val areaJanela = decor.width.toFloat() * decor.height.toFloat()
        val clique = ArrayList<SemanticsNode>()
        var foco: SemanticsNode? = null
        var proprio = false

        fun visitar(no: SemanticsNode) {
            val r = runCatching { no.boundsInWindow }.getOrNull()
            if (r != null && r.contains(ponto)) {
                val cfg = no.config
                val desligado = cfg.contains(SemanticsProperties.Disabled)
                if (cfg.getOrNull(SemanticsProperties.TestTag) == TAG_TOQUE_PROPRIO) proprio = true
                if (!desligado && cfg.getOrNull(SemanticsActions.OnClick) != null) {
                    // Só guarda a "linha" do item tocado: o de cima e os que estão por baixo dele.
                    if (clique.isNotEmpty() && !contem(clique.last(), no)) clique.clear()
                    clique.add(no)
                } else if (!desligado && cfg.getOrNull(SemanticsActions.RequestFocus) != null &&
                    r.width * r.height >= areaJanela * 0.6f
                ) {
                    foco = no
                }
            }
            for (filho in no.children) visitar(filho)
        }
        visitar(raiz.semanticsOwner.unmergedRootSemanticsNode)
        return Alvo(clique, if (clique.isEmpty()) foco else null, proprio)
    }

    /** O nó [pai] é ancestral de [filho]? */
    private fun contem(pai: SemanticsNode, filho: SemanticsNode): Boolean {
        var p = filho.parent
        while (p != null) {
            if (p.id == pai.id) return true
            p = p.parent
        }
        return false
    }
}

/**
 * Toque no vídeo do player (celular/tablet):
 * 1 toque mostra/esconde os controles; 2 toques do lado direito avançam 10 s e do esquerdo voltam 10 s.
 */
@Composable
fun ToquePlayer(
    ativo: Boolean,
    onToque: () -> Unit,
    onPular: (frente: Boolean) -> Unit
) {
    if (!ativo) return
    var aviso by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    val toqueAtual by rememberUpdatedState(onToque)
    val pularAtual by rememberUpdatedState(onPular)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag(ToqueTv.TAG_TOQUE_PROPRIO)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { toqueAtual() },
                    onDoubleTap = { posicao ->
                        val frente = posicao.x > size.width / 2f
                        pularAtual(frente)
                        aviso = frente to System.currentTimeMillis()
                    }
                )
            }
    ) {
        val atual = aviso
        if (atual != null) {
            LaunchedEffect(atual) {
                delay(700L)
                if (aviso == atual) aviso = null
            }
            Text(
                text = if (atual.first) "10 s  ⏩" else "⏪  10 s",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(if (atual.first) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 64.dp)
                    .background(Color(0x99000000), RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            )
        }
    }
}
