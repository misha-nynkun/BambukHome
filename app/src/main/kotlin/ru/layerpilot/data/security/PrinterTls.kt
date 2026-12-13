package ru.layerpilot.data.security

import android.annotation.SuppressLint
import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * TLS для локального принтера.
 *
 * Bambu использует самоподписанный сертификат, поэтому обычная проверка
 * цепочки невозможна. Вместо полного отключения проверки запоминаем
 * SHA-256 сертификата при первом подключении (TOFU) и дальше принимаем
 * только его. При смене сертификата соединение блокируется до явного
 * пересохранения подключения пользователем.
 */
object PrinterTls {
    private const val PREFS = "tls_pins"
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    @SuppressLint("CustomX509TrustManager")
    fun sslContext(host: String, port: Int): SSLContext {
        check(::appContext.isInitialized) { "PrinterTls не инициализирован" }
        val manager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Принтер не прислал сертификат")
                val actual = fingerprint(leaf)
                val key = pinKey(host, port)
                synchronized(this@PrinterTls) {
                    val prefs = preferences()
                    val stored = prefs.getString(key, null)
                    if (stored == null) {
                        if (!prefs.edit().putString(key, actual).commit()) {
                            throw CertificateException("Не удалось сохранить сертификат принтера")
                        }
                    } else if (!stored.equals(actual, ignoreCase = true)) {
                        throw CertificateException(
                            "Сертификат принтера изменился. Пересохраните подключение, " +
                                "чтобы доверять новому сертификату.",
                        )
                    }
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(manager), SecureRandom())
        }
    }

    /** Сбрасывает доверие для всех портов указанного принтера. */
    fun forget(host: String) {
        val normalized = normalize(host)
        if (normalized.isBlank() || !::appContext.isInitialized) return
        synchronized(this) {
            val prefs = preferences()
            val prefix = "$normalized:"
            val editor = prefs.edit()
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach(editor::remove)
            editor.apply()
        }
    }

    fun forgetAll() {
        if (!::appContext.isInitialized) return
        synchronized(this) { preferences().edit().clear().apply() }
    }

    private fun preferences() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun pinKey(host: String, port: Int): String = "${normalize(host)}:$port"

    private fun normalize(host: String): String = host.trim().lowercase(Locale.US)

    private fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
