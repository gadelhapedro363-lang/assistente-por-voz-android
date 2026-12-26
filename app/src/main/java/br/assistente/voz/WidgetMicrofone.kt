package br.assistente.voz

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews

class WidgetMicrofone : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        val pi = PendingIntent.getActivity(
            ctx, 0, VozActivity.intentOuvir(ctx), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun visual(layout: Int) = RemoteViews(ctx.packageName, layout).apply { setOnClickPendingIntent(R.id.widget_raiz, pi) }
        // Pequeno: só o símbolo. Esticado para os lados (Android 12+): barra com texto e onda.
        val v = if (Build.VERSION.SDK_INT >= 31) RemoteViews(mapOf(
            SizeF(40f, 40f) to visual(R.layout.widget), SizeF(230f, 40f) to visual(R.layout.widget_largo)
        )) else visual(R.layout.widget)
        manager.updateAppWidget(ids, v)
    }
}
