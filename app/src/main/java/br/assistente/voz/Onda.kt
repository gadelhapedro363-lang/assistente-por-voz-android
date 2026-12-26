package br.assistente.voz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** A voz desenhada: parada, acompanhando o microfone ou acompanhando a fala do assistente. */
class Onda(ctx: Context, private val grande: Boolean = false) : View(ctx) {
    private enum class Modo { PARADA, OUVINDO, FALANDO }
    private var modo = Modo.PARADA
    private var alvo = 0f
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.papaia) }
    private val barra = ctx.dp(if (grande) 8 else 5).toFloat()
    private val passo = ctx.dp(if (grande) 17 else 11).toFloat()
    private var niveis = FloatArray(0)

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Volume do microfone em dB, como o Android informa (cerca de -2 a 10). */
    fun ouvir(rms: Float) { alvo = ((rms + 2f) / 12f).coerceIn(0f, 1f); mudar(Modo.OUVINDO) }
    fun falar() = mudar(if (ValueAnimator.areAnimatorsEnabled()) Modo.FALANDO else Modo.PARADA)
    fun descansar() = mudar(Modo.PARADA)

    private fun mudar(m: Modo) {
        if (modo == m) return
        modo = m
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // Na tela de voz a onda é translúcida: branca nas pontas, papaia no meio.
        if (grande) tinta.shader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x40FFFFFF, 0xB3FF9A6B.toInt(), 0x40FFFFFF), null, Shader.TileMode.CLAMP)
        niveis = FloatArray(((w + passo - barra) / passo).toInt().coerceAtLeast(1)) { 0f }
        for (i in niveis.indices) niveis[i] = repouso(i)
    }

    /** Desenho fixo com cara de frase falada: três trechos com pausas entre eles. */
    private fun repouso(i: Int): Float {
        if (grande) return 0.05f + 0.16f * centro(i) * (0.6f + 0.4f * abs(sin(i * 1.9)).toFloat())
        val x = i.toFloat() / niveis.size.coerceAtLeast(30)
        val frase = abs(sin(x * PI * 3)).toFloat()
        val detalhe = 0.55f + 0.45f * abs(sin(i * 1.9 + 0.6)).toFloat()
        return 0.08f + 0.86f * frase * detalhe
    }

    /** 1 no meio e perto de 0 nas pontas; na onda pequena, sempre 1. */
    private fun centro(i: Int) = if (grande) sin(PI * (i + 0.5) / niveis.size.coerceAtLeast(1)).toFloat() else 1f

    override fun onDraw(c: Canvas) {
        val n = niveis.size
        val t = System.nanoTime() / 1e9
        val inicio = (width - (n * passo - (passo - barra))) / 2
        var mexendo = modo != Modo.PARADA
        for (i in 0 until n) {
            val meta = when (modo) {
                Modo.PARADA -> repouso(i)
                Modo.OUVINDO -> 0.08f + centro(i) * alvo * (0.35f + 0.6f * abs(sin(i * 1.9 + t * 7)).toFloat())
                Modo.FALANDO -> 0.08f + centro(i) * 0.55f * abs(sin(i * 0.45 - t * 4)).toFloat() * (0.6f + 0.4f * abs(sin(i * 1.7)).toFloat())
            }
            val falta = meta - niveis[i]
            niveis[i] += falta * 0.25f
            if (abs(falta) > 0.005f) mexendo = true
            val h = (height * niveis[i]).coerceAtLeast(barra)
            val x = inicio + i * passo
            c.drawRoundRect(x, (height - h) / 2, x + barra, (height + h) / 2, barra / 2, barra / 2, tinta)
        }
        if (mexendo) postInvalidateOnAnimation()
    }
}
