package br.assistente.voz

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDateTime

object Agenda {
    const val HORA_RESUMO = 7

    fun lembrete(ctx: Context, l: Lembrete) = marcar(ctx, l.quando.millis(), intentLembrete(ctx, l.id))

    fun cancelar(ctx: Context, id: Int) = gerente(ctx).cancel(intentLembrete(ctx, id))

    fun resumo(ctx: Context, agora: LocalDateTime = LocalDateTime.now()) {
        val hoje = agora.toLocalDate().atTime(HORA_RESUMO, 0)
        val proximo = if (hoje > agora) hoje else hoje.plusDays(1)
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ResumoReceiver::class.java), FLAGS)
        marcar(ctx, proximo.millis(), pi)
    }

    /** O Android apaga os agendamentos ao reiniciar; lembretes que venceram desligado tocam logo em seguida. */
    fun tudo(ctx: Context) {
        Dados(ctx).lembretes().forEach { lembrete(ctx, it) }
        resumo(ctx)
    }

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun intentLembrete(ctx: Context, id: Int) =
        PendingIntent.getBroadcast(ctx, id, Intent(ctx, LembreteReceiver::class.java).putExtra("id", id), FLAGS)

    private fun gerente(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    private fun marcar(ctx: Context, quando: Long, pi: PendingIntent) {
        val g = gerente(ctx)
        if (Build.VERSION.SDK_INT < 31 || g.canScheduleExactAlarms())
            g.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pi)
        else g.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pi)
    }
}
