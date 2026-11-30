package com.example.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream

/**
 * Custom HTTP Payload Parser & Injection Engine.
 *
 * Supported tags:
 * - Line breaks: [crlf], \r\n, [lf], [cr], [crlf*2]
 * - Variables: [host], [port], [host_port], [ssh], [sni], [ua], [protocol], [netData], [raw], [real_raw]
 * - Packet splitting & delay: [split], [instant_split], [delay_split]
 * - Arbitrary HTTP methods & headers: CONNECT, GET, POST, PATCH, CF-RAY, Upgrade: websocket, etc.
 */
object PayloadEngine {

    sealed interface PayloadStep {
        data class Send(val bytes: ByteArray) : PayloadStep {
            override fun equals(other: Any?): Boolean =
                other is Send && bytes.contentEquals(other.bytes)

            override fun hashCode(): Int = bytes.contentHashCode()
        }

        data class Split(val delayMs: Long) : PayloadStep
    }

    data class PayloadContext(
        val targetHost: String,
        val targetPort: Int,
        val sni: String = "",
        val hostHeader: String = "",
        val userAgent: String = DEFAULT_UA,
        val httpProtocol: String = "HTTP/1.1"
    )

    data class InjectionResult(
        val statusCode: Int?,
        val statusLine: String,
        val bufferedInput: PushbackInputStream
    )

    const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val splitRegex = Regex("""(?i)\[(instant_split|delay_split|split)]""")

    fun parseSteps(template: String, context: PayloadContext): List<PayloadStep> {
        if (template.isBlank()) return emptyList()

        val steps = mutableListOf<PayloadStep>()
        var cursor = 0
        for (match in splitRegex.findAll(template)) {
            val chunk = template.substring(cursor, match.range.first)
            if (chunk.isNotEmpty()) {
                val expanded = expandTags(chunk, context)
                if (expanded.isNotEmpty()) {
                    steps.add(PayloadStep.Send(expanded.toByteArray(Charsets.ISO_8859_1)))
                }
            }
            val delayMs = when (match.groupValues[1].lowercase()) {
                "instant_split" -> 0L
                "delay_split" -> 350L
                else -> 60L
            }
            steps.add(PayloadStep.Split(delayMs))
            cursor = match.range.last + 1
        }
        if (cursor < template.length) {
            val tail = template.substring(cursor)
            val expandedTail = expandTags(tail, context)
            if (expandedTail.isNotEmpty()) {
                steps.add(PayloadStep.Send(expandedTail.toByteArray(Charsets.ISO_8859_1)))
            }
        }
        return steps
    }

    fun expandTags(rawChunk: String, context: PayloadContext): String {
        val effectiveHost = context.hostHeader.ifBlank { context.targetHost }
        val hostPort = "${context.targetHost}:${context.targetPort}"
        val effectiveSni = context.sni.ifBlank { effectiveHost }
        val proto = context.httpProtocol.ifBlank { "HTTP/1.1" }
        val netData = "CONNECT $hostPort $proto"

        var out = rawChunk
        // Escaped sequences typed into single-line or multiline editors
        out = out.replace("\\r\\n", "\r\n")
            .replace("\\n", "\n")
            .replace("\\r", "\r")

        // Line-break tags
        out = out.replace(Regex("(?i)\\[crlf\\*2]"), "\r\n\r\n")
            .replace(Regex("(?i)\\[crlf]"), "\r\n")
            .replace(Regex("(?i)\\[lf]"), "\n")
            .replace(Regex("(?i)\\[cr]"), "\r")

        // Dynamic variable tags
        out = out.replace(Regex("(?i)\\[host_port]"), hostPort)
            .replace(Regex("(?i)\\[ssh]"), hostPort)
            .replace(Regex("(?i)\\[host]"), effectiveHost)
            .replace(Regex("(?i)\\[port]"), context.targetPort.toString())
            .replace(Regex("(?i)\\[sni]"), effectiveSni)
            .replace(Regex("(?i)\\[ua]"), context.userAgent.ifBlank { DEFAULT_UA })
            .replace(Regex("(?i)\\[protocol]"), proto)
            .replace(Regex("(?i)\\[netData]"), netData)
            .replace(Regex("(?i)\\[real_raw]"), "$netData\r\n\r\n")
            .replace(Regex("(?i)\\[raw]"), "$netData\r\n\r\n")

        return out
    }

    fun defaultPayloadForMode(
        isWebSocket: Boolean,
        isProxy: Boolean
    ): String {
        return when {
            isWebSocket -> {
                "GET / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf]User-Agent: [ua][crlf][crlf]"
            }
            isProxy -> {
                "CONNECT [host_port] [protocol][crlf]Host: [host][crlf]Connection: Keep-Alive[crlf]User-Agent: [ua][crlf][crlf]"
            }
            else -> ""
        }
    }

    /**
     * Executes custom HTTP payload injection (with packet splitting & delays) on [outputStream],
     * then inspects the server response on a [PushbackInputStream] wrapper over [inputStream].
     *
     * - If the remote server responds with `HTTP/...`, reads until `\r\n\r\n` and validates 1xx/2xx status.
     * - If the remote server responds directly with `SSH-2.0-...` (e.g. Direct SSH), pushes the
     *   peeked bytes back so the SSH transport reads the complete banner.
     */
    fun injectAndAwaitUpgrade(
        outputStream: OutputStream,
        inputStream: InputStream,
        template: String,
        context: PayloadContext
    ): InjectionResult {
        val steps = parseSteps(template, context)
        for (step in steps) {
            when (step) {
                is PayloadStep.Send -> {
                    outputStream.write(step.bytes)
                    outputStream.flush()
                }
                is PayloadStep.Split -> {
                    outputStream.flush()
                    if (step.delayMs > 0L) {
                        Thread.sleep(step.delayMs)
                    }
                }
            }
        }

        val pushback = PushbackInputStream(inputStream, 4096)
        val probeBuf = ByteArray(8)
        val peeked = pushback.read(probeBuf)
        if (peeked <= 0) {
            throw IllegalStateException("Remote endpoint closed connection during payload handshake")
        }
        val prefix = String(probeBuf, 0, peeked, Charsets.ISO_8859_1)
        pushback.unread(probeBuf, 0, peeked)

        if (!prefix.startsWith("HTTP/", ignoreCase = true)) {
            // Direct SSH banner or raw binary stream already ready
            return InjectionResult(
                statusCode = null,
                statusLine = "Direct Stream",
                bufferedInput = pushback
            )
        }

        val headerText = readHttpHeaderBlock(pushback)
        val statusLine = headerText.lineSequence().firstOrNull()?.trim().orEmpty()
        val statusCode = Regex("""^HTTP/\S+\s+(\d{3})""")
            .find(statusLine)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()

        if (statusCode != null && statusCode >= 400) {
            throw IllegalStateException("HTTP handshake rejected (status $statusCode)")
        }

        return InjectionResult(
            statusCode = statusCode,
            statusLine = statusLine,
            bufferedInput = pushback
        )
    }

    private fun readHttpHeaderBlock(input: InputStream): String {
        val baos = ByteArrayOutputStream(512)
        var state = 0
        while (baos.size() < 16_384) {
            val b = input.read()
            if (b < 0) break
            baos.write(b)
            when {
                state == 0 && b == '\r'.code -> state = 1
                state == 1 && b == '\n'.code -> state = 2
                state == 2 && b == '\r'.code -> state = 3
                state == 3 && b == '\n'.code -> break
                b == '\n'.code && state == 2 -> break // Handle LF-LF fallback
                else -> state = if (b == '\r'.code) 1 else 0
            }
        }
        return baos.toString(Charsets.ISO_8859_1.name())
    }
}
