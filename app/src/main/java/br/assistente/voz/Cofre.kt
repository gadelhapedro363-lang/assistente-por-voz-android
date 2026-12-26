package br.assistente.voz

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.time.YearMonth
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Guarda a chave da inteligência e o acesso ao Gmail, cifrados pelo cofre de segurança do celular, e o gasto estimado do mês. */
class Cofre(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("inteligencia", Context.MODE_PRIVATE)

    val temChave get() = prefs.contains("chave")

    fun guardar(chave: String) = cifrar("chave", chave)
    fun ler(): String? = decifrar("chave")
    fun apagar() = prefs.edit().remove("chave").apply()

    val temCorreio get() = prefs.contains("correio")

    fun guardarCorreio(endereco: String, senha: String) = cifrar("correio", "$endereco\n$senha")
    /** Endereço e senha de app do Gmail. */
    fun lerCorreio(): Pair<String, String>? = decifrar("correio")?.let { it.substringBefore('\n') to it.substringAfter('\n') }
    fun apagarCorreio() = prefs.edit().remove("correio").apply()

    private fun cifrar(nome: String, valor: String) {
        val c = Cipher.getInstance(MODO).apply { init(Cipher.ENCRYPT_MODE, segredo()) }
        val dados = c.iv + c.doFinal(valor.toByteArray())
        prefs.edit().putString(nome, Base64.encodeToString(dados, Base64.NO_WRAP)).apply()
    }

    private fun decifrar(nome: String): String? = runCatching {
        val dados = Base64.decode(prefs.getString(nome, null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance(MODO).apply { init(Cipher.DECRYPT_MODE, segredo(), GCMParameterSpec(128, dados, 0, 12)) }
        String(c.doFinal(dados, 12, dados.size - 12))
    }.getOrNull()

    fun somarGasto(dolares: Double) {
        prefs.edit().putString("mes", YearMonth.now().toString()).putFloat("gasto", (gastoDoMes() + dolares).toFloat()).apply()
    }

    fun gastoDoMes(): Double = if (prefs.getString("mes", "") == YearMonth.now().toString()) prefs.getFloat("gasto", 0f).toDouble() else 0.0

    private fun segredo(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(NOME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(NOME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    private companion object { const val NOME = "chave-inteligencia"; const val MODO = "AES/GCM/NoPadding" }
}
