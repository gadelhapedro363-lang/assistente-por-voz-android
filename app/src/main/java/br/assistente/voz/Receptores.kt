package br.assistente.voz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

class LembreteReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val l = Dados(ctx).removerLembrete(intent.getIntExtra("id", 0)) ?: return
        Avisos.mostrar(ctx, Avisos.LEMBRETES, 1000 + l.id, "Lembrete", l.texto, null)
    }
}

class ResumoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Agenda.resumo(ctx)
        fun mostrar(emails: String?) = Avisos.mostrar(ctx, Avisos.RESUMO, 1, "Bom dia! Seu resumo", textoResumo(ctx, emails = emails), VozActivity.intentResumo(ctx))
        mostrar(null)
        if (!Cofre(ctx).temCorreio) return
        // O resumo já saiu; os e-mails entram nele em seguida, sem tocar de novo.
        val espera = goAsync()
        Thread { try { mostrar(textoEmails(ctx)) } finally { espera?.finish() } }.start()
    }
}

class ReinicioReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Agenda.tudo(ctx)
}

object Avisos {
    const val LEMBRETES = "lembretes"
    const val RESUMO = "resumo"

    fun mostrar(ctx: Context, canal: String, id: Int, titulo: String, texto: String, ouvir: Intent?) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val nome = if (canal == LEMBRETES) "Lembretes" else "Resumo das 7h"
        nm.createNotificationChannel(NotificationChannel(canal, nome, NotificationManager.IMPORTANCE_HIGH))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val b = Notification.Builder(ctx, canal)
            .setSmallIcon(R.drawable.ic_mic)
            .setColor(ctx.getColor(R.color.petroleo))
            .setContentTitle(titulo).setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java), flags))
        if (ouvir != null) {
            val pi = PendingIntent.getActivity(ctx, 2, ouvir, flags)
            b.addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_mic), "Ouvir", pi).build())
        }
        nm.notify(id, b.build())
    }
}
