package br.assistente.voz

import android.app.Notification
import android.media.AudioAttributes
import android.media.AudioManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Só lê o NOME de quem escreveu. Nunca lê o texto, nunca responde e nunca toca nas ações da notificação. */
class OuvinteNotificacoes : NotificationListenerService() {
    private val ultima = mutableMapOf<String, Long>()
    private val falou = mutableMapOf<String, Long>()
    private var voz: Voz? = null

    /** Ao conectar, registra o que já está na tela sem falar, para não repetir em voz alta. */
    override fun onListenerConnected() {
        val abertas = runCatching { activeNotifications }.getOrNull() ?: return
        abertas.forEach { ultima[it.key] = it.notification.`when` }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val m = mensagem(sbn, Telephony.Sms.getDefaultSmsPackage(this)) ?: return
        // O mesmo aviso é republicado várias vezes; só conta quando o horário da mensagem muda.
        val quando = sbn.notification.`when`
        if (ultima.put(sbn.key, quando) == quando) return
        Dados(this).guardarMensagem(m)
        val agora = System.currentTimeMillis()
        val recente = agora - (falou[m.nome] ?: 0L) < 60_000
        if (recente || !podeFalar()) return
        falou[m.nome] = agora
        val v = voz ?: Voz(this, AudioAttributes.USAGE_NOTIFICATION).also { voz = it }
        v.falar("Mensagem de ${m.nome}")
    }

    private fun podeFalar(): Boolean {
        val am = getSystemService(AudioManager::class.java)
        return Dados(this).falarMensagens && am.ringerMode == AudioManager.RINGER_MODE_NORMAL && am.mode == AudioManager.MODE_NORMAL
    }

    override fun onDestroy() { voz?.fechar(); voz = null; super.onDestroy() }

    companion object {
        private val apps = mapOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram", "org.telegram.messenger.web" to "Telegram",
            "com.instagram.android" to "Instagram", "com.facebook.orca" to "Messenger",
            "com.google.android.apps.messaging" to "SMS"
        )

        fun mensagem(sbn: StatusBarNotification, appSms: String?): Mensagem? {
            val app = apps[sbn.packageName] ?: if (sbn.packageName == appSms) "SMS" else return null
            val n = sbn.notification
            if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return null
            val conversa = n.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MessagingStyle") == true
            if (n.category != Notification.CATEGORY_MESSAGE && !conversa) return null
            val grupo = n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
            val nome = Textos.limparRemetente(n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(), grupo) ?: return null
            return Mensagem(nome, app, dataDe(sbn.postTime))
        }
    }
}
