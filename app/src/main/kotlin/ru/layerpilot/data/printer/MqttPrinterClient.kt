package ru.layerpilot.data.printer

import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import ru.layerpilot.data.security.PrinterTls
import java.util.UUID

/**
 * Локальный MQTT-канал принтера. Принтер использует самоподписанный сертификат,
 * поэтому цепочка не проверяется стандартным CA, но сертификат пинится при
 * первом подключении (см. [PrinterTls]) — подмена на лету не пройдёт.
 */
class MqttPrinterClient(
    private val config: PrinterConfig,
    private val onJson: (JSONObject) -> Unit,
    private val onStatus: (ConnectionStatus) -> Unit,
) {
    private val serial = config.serial.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
    private val topicReport = "device/$serial/report"
    private val topicRequest = "device/$serial/request"
    private var client: MqttAsyncClient? = null
    private var sequence = 0L
    private val lock = Any()

    @Volatile
    private var closed = false

    fun connect() {
        closed = false
        if (serial.isBlank()) {
            onStatus(ConnectionStatus.Error("неверный серийный номер"))
            return
        }
        val uri = "ssl://${config.host}:8883"
        try {
            val mqtt = MqttAsyncClient(uri, "layerpilot-${UUID.randomUUID().toString().take(8)}", MemoryPersistence())
            client = mqtt
            mqtt.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    if (closed) return
                    runCatching { mqtt.subscribe(topicReport, 1) }
                    requestPushAll()
                    onStatus(ConnectionStatus.Connected())
                }

                override fun connectionLost(cause: Throwable?) {
                    if (closed) return
                    onStatus(ConnectionStatus.Reconnecting(cause?.message ?: "связь потеряна"))
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    val payload = message?.payload ?: return
                    if (payload.size > 2_000_000) return
                    val text = payload.toString(Charsets.UTF_8)
                    // Данные приходят из локальной сети: битый пакет не должен
                    // ронять поток Paho и всё приложение.
                    runCatching { JSONObject(text) }.onSuccess { json ->
                        runCatching { onJson(json) }
                    }
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            })
            val options = MqttConnectOptions().apply {
                isAutomaticReconnect = true
                isCleanSession = true
                userName = "bblp"
                password = config.accessCode.toCharArray()
                connectionTimeout = 10
                keepAliveInterval = 30
                socketFactory = PrinterTls.sslContext(config.host, 8883).socketFactory
                runCatching { isHttpsHostnameVerificationEnabled = false }
            }
            onStatus(ConnectionStatus.Connecting)
            mqtt.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) = Unit
                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    if (!closed) {
                        onStatus(ConnectionStatus.Error(describe(exception)))
                    }
                }
            })
        } catch (e: Exception) {
            onStatus(ConnectionStatus.Error(describe(e)))
        }
    }

    fun disconnect() {
        closed = true
        val mqtt = client ?: return
        client = null
        // Paho может ждать до 200 мс на disconnectForcibly. Не блокируем
        // главный поток при смене принтера/настроек.
        Thread({
            runCatching { mqtt.disconnectForcibly(200, 200, false) }
            runCatching { mqtt.close() }
        }, "layerpilot-mqtt-close").apply { isDaemon = true }.start()
    }

    fun publish(payload: JSONObject): Boolean {
        val mqtt = client ?: return false
        if (!mqtt.isConnected) return false
        return try {
            val seq = synchronized(lock) { (++sequence).toString() }
            val section = payload.keys().asSequence().firstOrNull() ?: return false
            payload.optJSONObject(section)?.put("sequence_id", seq)
            val message = MqttMessage(payload.toString().toByteArray(Charsets.UTF_8)).apply { qos = 0 }
            mqtt.publish(topicRequest, message)
            true
        } catch (_: MqttException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun requestPushAll() {
        publish(JSONObject().put("pushing", JSONObject()
            .put("command", "pushall")
            .put("version", 1)
            .put("push_target", 1)))
    }

    private fun describe(t: Throwable?): String {
        val chain = generateSequence(t) { it.cause }.toList()
        if (chain.any { it.message?.contains("Сертификат принтера", true) == true } ||
            chain.any { it is java.security.cert.CertificateException }
        ) {
            return "сертификат принтера изменился — пересохраните подключение"
        }
        if (chain.any { it.message?.contains("NOT_AUTHORIZED", true) == true }) {
            return "неверный код доступа"
        }
        if (chain.any { it.message?.contains("timeout", true) == true }) {
            return "принтер не отвечает"
        }
        if (chain.any { it.message?.contains("Connection refused", true) == true }) {
            return "порт 8883 закрыт"
        }
        return chain.firstOrNull { !it.message.isNullOrBlank() }?.message
            ?: t?.javaClass?.simpleName
            ?: "не удалось подключиться"
    }
}
