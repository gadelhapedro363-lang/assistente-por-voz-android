package br.assistente.voz

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.rotulo(t: String, tamanho: Float, cor: Int, forte: Boolean = false) = TextView(this).apply {
    text = t
    textSize = tamanho
    typeface = resources.getFont(if (forte) R.font.gabarito_forte else R.font.gabarito_regular)
    setTextColor(getColor(cor))
}

fun Context.forma(cor: Int, raio: Int, borda: Int? = null) = GradientDrawable().apply {
    setColor(getColor(cor))
    cornerRadius = dp(raio).toFloat()
    if (borda != null) setStroke(dp(1), getColor(borda))
}

/** Resposta visual ao toque, por cima da forma. */
fun toque(base: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x33808080), base, null)

fun largura() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
