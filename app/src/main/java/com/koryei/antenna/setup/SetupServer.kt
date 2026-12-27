package com.koryei.antenna.setup

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.settings.isTimezone
import com.koryei.antenna.settings.normalizeMac
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

/** One square per module, with a light border so cameras can find it. */
fun qrMatrix(text: String): BitMatrix =
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2))

/**
 * A one-page web form on the home network, so the details can be typed on a phone. It listens only
 * while the TV shows the code, needs the PIN from the TV screen, gives up after [PIN_TRIES] wrong
 * ones, and closes as soon as it has been used. Traffic is plain HTTP.
 */
class SetupServer(
    address: InetAddress,
    private val pin: String,
    private val current: PortalSettings,
    private val onDone: (Outcome) -> Unit,
    preferredPort: Int = 8765,
    /** How long one request may take to arrive, however it is spaced out. */
    private val requestMs: Long = 10_000,
) : Closeable {
    sealed interface Outcome {
        class Received(val apply: (PortalSettings) -> PortalSettings) : Outcome
        data object LockedOut : Outcome
    }

    private class Input(val name: String, val label: String, val prefill: String = "")

    /** Secrets already on the TV are never put into the page. */
    private val inputs = listOf(
        Input("portalUrl", "Portal address"),
        Input("mac", "MAC address"),
        Input("model", "STB model", current.model),
        Input("timezone", "Timezone", current.timezone),
        Input("language", "Language", current.language),
        Input("serialNumber", "Serial number (optional)"),
        Input("deviceId", "Device ID (optional)"),
        Input("deviceId2", "Device ID 2 (optional)"),
        Input("signature", "Signature (optional)"),
    )

    private val server = open(address, preferredPort)
    private val host = "${address.hostAddress}:${server.localPort}"
    val url = "http://$host/"

    private val workers = Executors.newFixedThreadPool(3)
    private val open = ConcurrentHashMap.newKeySet<Socket>()
    private var wrongPins = 0
    private var finished = false

    init {
        thread(name = "setup-server", isDaemon = true) {
            while (!server.isClosed) {
                try {
                    val client = server.accept()
                    open.add(client)
                    workers.execute { serve(client) }
                } catch (e: IOException) {
                    // Closed, or one connection failed to arrive.
                } catch (e: RejectedExecutionException) {
                    // Closed while accepting.
                }
            }
        }
    }

    private fun open(address: InetAddress, port: Int): ServerSocket = try {
        ServerSocket().apply { bind(InetSocketAddress(address, port)) }
    } catch (e: IOException) {
        ServerSocket().apply { bind(InetSocketAddress(address, 0)) }
    }

    override fun close() {
        server.close()
        workers.shutdown()
        // A read that is waiting is only ended by closing its connection.
        open.forEach { it.close() }
    }

    private fun serve(client: Socket) {
        try {
            client.use {
                it.soTimeout = 5_000
                val stream = BufferedInputStream(it.getInputStream())
                val deadline = System.nanoTime() + requestMs * 1_000_000
                val head = readHead(stream, deadline) ?: return
                val (status, page, outcome) = answer(head, stream, deadline)
                val body = page.encodeToByteArray()
                it.getOutputStream().write(
                    (
                        "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\nCache-Control: no-store\r\n" +
                            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'\r\n" +
                            "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
                        ).encodeToByteArray() + body,
                )
                it.getOutputStream().flush()
                // Told only after the phone has its answer.
                if (outcome != null) {
                    open.remove(it)
                    close()
                    onDone(outcome)
                }
            }
        } catch (e: IOException) {
            // A phone that gave up part way.
        } finally {
            open.remove(client)
        }
    }

    private data class Answer(val status: String, val page: String, val outcome: Outcome? = null)

    private fun readHead(stream: InputStream, deadline: Long): List<String>? {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val byte = stream.read()
            if (byte < 0 || head.length > MAX_HEAD || System.nanoTime() > deadline) return null
            head.append(byte.toChar())
        }
        return head.trim().split("\r\n")
    }

    private fun answer(head: List<String>, stream: InputStream, deadline: Long): Answer {
        val headers = head.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        // Only this address: stops another web page reaching the TV under a name of its own.
        if (headers["host"] != host) return Answer("403 Forbidden", message("Open the address shown on the TV."))
        val (method, path) = head.first().split(' ').let { it.first() to it.getOrElse(1) { "" } }
        if (path != "/") return Answer("404 Not Found", message("Nothing here."))
        if (method == "GET") return Answer("200 OK", form(emptyMap(), null))
        if (method != "POST") return Answer("405 Method Not Allowed", message("Not supported."))

        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length !in 1..MAX_BODY) return Answer("413 Content Too Large", message("That was too much text."))
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = stream.read(bytes, read, length - read)
            if (count < 0 || System.nanoTime() > deadline) {
                return Answer("400 Bad Request", message("The form arrived incomplete."))
            }
            read += count
        }
        return submit(decode(bytes.decodeToString()))
    }

    private fun decode(body: String): Map<String, String> = body.split('&').mapNotNull { pair ->
        val name = pair.substringBefore('=')
        val value = runCatching { URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8") }.getOrNull()
        value?.let { name to it.filterNot(Char::isISOControl).trim().take(MAX_VALUE) }
    }.toMap()

    @Synchronized
    private fun submit(values: Map<String, String>): Answer {
        if (finished) return Answer("410 Gone", message("This code has been used. Start again on the TV."))
        if (!MessageDigest.isEqual(values["pin"].orEmpty().encodeToByteArray(), pin.encodeToByteArray())) {
            wrongPins++
            if (wrongPins >= PIN_TRIES) {
                finished = true
                return Answer("403 Forbidden", message("Too many wrong PINs. Start again on the TV."), Outcome.LockedOut)
            }
            return Answer("403 Forbidden", form(values, "That PIN does not match the one on the TV."))
        }

        fun value(name: String) = values[name].orEmpty()
        val portalUrl = value("portalUrl")
        val mac = value("mac")
        val problem = when {
            portalUrl.isEmpty() && current.portalUrl.isEmpty() -> "Enter the portal address."
            mac.isEmpty() && current.mac.isEmpty() -> "Enter the MAC address."
            portalUrl.isNotEmpty() && PortalUrl.normalize(portalUrl) == null -> "That is not a valid portal address."
            mac.isNotEmpty() && normalizeMac(mac) == null -> "A MAC address has 12 characters, 0-9 and A-F."
            value("timezone").isNotEmpty() && !isTimezone(value("timezone")) ->
                "That timezone is not one the TV knows. Write it like Europe/London."
            else -> null
        }
        if (problem != null) return Answer("422 Unprocessable Content", form(values, problem))

        finished = true
        val apply = { old: PortalSettings ->
            old.copy(
                portalUrl = portalUrl.ifEmpty { old.portalUrl },
                mac = normalizeMac(mac) ?: old.mac,
                model = value("model").ifEmpty { old.model },
                timezone = value("timezone").ifEmpty { old.timezone },
                language = value("language").ifEmpty { old.language },
                serialNumber = value("serialNumber").ifEmpty { old.serialNumber },
                deviceId = value("deviceId").ifEmpty { old.deviceId },
                deviceId2 = value("deviceId2").ifEmpty { old.deviceId2 },
                signature = value("signature").ifEmpty { old.signature },
            )
        }
        return Answer("200 OK", message("Done. Look at your TV."), Outcome.Received(apply))
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(body: String) =
        "<!doctype html><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">" +
            "<title>Antenna setup</title><style>body{font:16px system-ui,sans-serif;background:#141416;color:#fff;" +
            "max-width:28em;margin:0 auto;padding:1.2em}input{box-sizing:border-box;width:100%;font:inherit;" +
            "padding:.6em;margin:.2em 0 .9em;border:0;border-radius:8px}button{font:inherit;font-weight:700;" +
            "width:100%;padding:.8em;border:0;border-radius:2em}p{color:#bbb}.e{color:#ff6b7d}</style>" +
            "<h1>Antenna</h1>$body"

    private fun message(text: String) = page("<p>${escape(text)}</p>")

    private fun form(typed: Map<String, String>, problem: String?) = page(
        buildString {
            if (problem != null) append("<p class=e>${escape(problem)}</p>")
            append("<form method=post action=/ autocomplete=off>")
            append("<label>PIN shown on the TV<input name=pin inputmode=numeric required></label>")
            for (input in inputs) {
                val value = escape(typed[input.name] ?: input.prefill)
                append("<label>${input.label}<input name=${input.name} value=\"$value\" ")
                append("autocapitalize=off autocorrect=off spellcheck=false></label>")
            }
            append("<button>Send to TV</button></form><p>Leave a box empty to keep what the TV has.</p>")
        },
    )

    companion object {
        const val PIN_TRIES = 5
        private const val MAX_HEAD = 8_192
        private const val MAX_BODY = 8_192
        private const val MAX_VALUE = 300
    }
}
