package br.assistente.voz

import android.Manifest.permission.READ_CALENDAR
import android.Manifest.permission.WRITE_CALENDAR
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class Compromisso(val titulo: String, val inicio: LocalDateTime, val diaInteiro: Boolean)

/** A agenda do próprio celular, que o Android já sincroniza com a do Google. Lê e cria; nunca muda nem apaga. */
object Calendario {
    val PERMISSOES = arrayOf(READ_CALENDAR, WRITE_CALENDAR)
    const val AVISO_MINUTOS = 30

    fun liberado(ctx: Context) = PERMISSOES.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun ver(ctx: Context, de: LocalDate, dias: Int = 1): List<Compromisso> {
        val fim = de.plusDays(dias.toLong())
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, de.atStartOfDay().millis()); ContentUris.appendId(it, fim.atStartOfDay().millis() - 1)
        }.build()
        val colunas = arrayOf(Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.SELF_ATTENDEE_STATUS, Instances.STATUS)
        val lista = mutableListOf<Compromisso>()
        ctx.contentResolver.query(uri, colunas, "${Instances.VISIBLE} = 1", null, Instances.BEGIN)?.use { q ->
            while (q.moveToNext()) {
                if (!q.isNull(4) && q.getInt(4) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                if (!q.isNull(5) && q.getInt(5) == Instances.STATUS_CANCELED) continue
                val titulo = q.getString(0)?.trim().orEmpty().ifEmpty { "Compromisso sem título" }
                if (q.getInt(3) != 0) {
                    // Dia inteiro vem em UTC: converter pelo fuso local cairia no dia anterior.
                    val a = Instant.ofEpochMilli(q.getLong(1)).atZone(ZoneOffset.UTC).toLocalDate()
                    val b = Instant.ofEpochMilli(q.getLong(2)).atZone(ZoneOffset.UTC).toLocalDate()
                    if (a < fim && (b > de || a == de)) lista += Compromisso(titulo, maxOf(a, de).atStartOfDay(), true)
                } else {
                    val a = dataDe(q.getLong(1))
                    lista += if (a.toLocalDate() < de) Compromisso(titulo, de.atStartOfDay(), true) else Compromisso(titulo, a, false)
                }
            }
        }
        return lista.distinct().sortedWith(compareBy({ it.inicio.toLocalDate() }, { !it.diaInteiro }, { it.inicio }))
    }

    /** Marca uma hora na agenda principal. Falso quando o celular não tem uma agenda em que dê para escrever. */
    fun criar(ctx: Context, titulo: String, inicio: LocalDateTime): Boolean {
        val agenda = principal(ctx) ?: return false
        val uri = ctx.contentResolver.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, agenda)
            put(Events.TITLE, titulo)
            put(Events.DTSTART, inicio.millis())
            put(Events.DTEND, inicio.plusHours(1).millis())
            put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }) ?: return false
        runCatching {
            ctx.contentResolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, ContentUris.parseId(uri))
                put(Reminders.MINUTES, AVISO_MINUTOS)
                put(Reminders.METHOD, Reminders.METHOD_ALERT)
            })
        }
        return true
    }

    private fun principal(ctx: Context): Long? {
        val colunas = arrayOf(Calendars._ID, Calendars.ACCOUNT_TYPE, Calendars.ACCOUNT_NAME, Calendars.OWNER_ACCOUNT)
        val filtro = "${Calendars.VISIBLE} = 1 AND ${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}"
        val opcoes = mutableListOf<Pair<Long, Int>>()
        ctx.contentResolver.query(Calendars.CONTENT_URI, colunas, filtro, null, Calendars._ID)?.use { q ->
            while (q.moveToNext()) {
                val google = q.getString(1) == "com.google"
                val dono = q.getString(2) != null && q.getString(2) == q.getString(3)
                opcoes += q.getLong(0) to (if (google) 2 else 0) + (if (dono) 1 else 0)
            }
        }
        return opcoes.maxByOrNull { it.second }?.first
    }
}
