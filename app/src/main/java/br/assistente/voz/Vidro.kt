package br.assistente.voz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.widget.FrameLayout

/** Vidro simples, para usar sobre um fundo que já está desfocado. */
fun Context.vidro(raio: Int, cor: Int = 0x24FFFFFF) = GradientDrawable().apply {
    setColor(cor)
    cornerRadius = dp(raio).toFloat()
    setStroke(dp(1), 0x3DFFFFFF)
}

/**
 * Botão de vidro: desfoca de verdade o que está atrás dele ([fonte], que não pode conter este botão).
 * Antes do Android 12 fica só a cor translúcida.
 */
class Vidro(ctx: Context, private val fonte: View, private val raio: Int, private val cor: Int) : FrameLayout(ctx) {
    private val no: Any? = if (Build.VERSION.SDK_INT >= 31) RenderNode("vidro") else null
    private val contorno = Path()
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aqui = IntArray(2)
    private val la = IntArray(2)

    init {
        setWillNotDraw(false)
        foreground = toque(GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = ctx.dp(raio).toFloat() })
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val r = context.dp(raio).toFloat().coerceAtMost(minOf(w, h) / 2f)
        contorno.reset()
        contorno.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, Path.Direction.CW)
    }

    override fun onDraw(c: Canvas) {
        c.save()
        c.clipPath(contorno)
        if (Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated) {
            val n = no as RenderNode
            getLocationInWindow(aqui); fonte.getLocationInWindow(la)
            n.setPosition(0, 0, width, height)
            val rc = n.beginRecording()
            rc.translate((la[0] - aqui[0]).toFloat(), (la[1] - aqui[1]).toFloat())
            fonte.draw(rc)
            n.endRecording()
            val d = context.dp(10).toFloat()
            n.setRenderEffect(RenderEffect.createBlurEffect(d, d, Shader.TileMode.CLAMP))
            c.drawRenderNode(n)
        }
        c.drawColor(cor)
        c.restore()
        tinta.style = Paint.Style.STROKE; tinta.strokeWidth = context.dp(1) * 2f; tinta.color = 0x4DFFFFFF
        c.save(); c.clipPath(contorno); c.drawPath(contorno, tinta); c.restore()
    }
}

/** Fundo do painel: petróleo com duas luzes suaves, para o vidro ter o que desfocar. */
class Luzes(ctx: Context) : View(ctx) {
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        c.drawColor(context.getColor(R.color.petroleo))
        luz(c, width * 0.95f, height * 0.62f, width * 0.85f, 0xB3258590.toInt())
        luz(c, width * 0.05f, height * 1.02f, width * 0.75f, 0x80FF9A6B.toInt())
    }

    private fun luz(c: Canvas, x: Float, y: Float, r: Float, cor: Int) {
        if (r <= 0) return
        tinta.shader = RadialGradient(x, y, r, cor, cor and 0xFFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tinta)
    }
}
