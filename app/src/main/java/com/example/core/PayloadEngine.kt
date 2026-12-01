package com.example.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream

/**
 * Custom HTTP Payload Parser & NetMod-compatible Multi-Request Injection Engine.
 *
 * Supported tags & escapes:
 * - Escape sequences: literal `\r\n`, `\n`, `\r` -> real CRLF / LF / CR
 * - Line breaks: `[crlf*2]`, `[crlf]`, `[lf]`, `[cr]`
 * - Variables: `[host]`, `[port]`, `[host_port]`, `[ssh]`, `[sni]`, `[ua]`, `[protocol]`, `[netData]`, `[raw]`, `[real_raw]`
 * - Packet splitting & delay: `[split]` (100ms), `[instant_split]` (0ms), `[delay_split]` (350ms)
 * - Automatic multi-request splitting when multiple HTTP requests separated by `\r\n\r\n` appear in one payload
 * - Multi-response reading: handles initial 400 / 200 responses (including Content-Length / chunked bodies)
 *   before the final 101 Switching Protocols / 200 OK upgrade response, then hands the PushbackInputStream to SSH.
 */
object PayloadEngine {

    sealed interface PayloadStep {
        data class Send(val bytes: ByteArray) : PayloadStep {
            override fun equals(other: Any?): Boolean =
                other is Send && bytes.contentEquals(other.bytes)

            override fun hashCode(): Int = bytes.hashCode()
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
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val splitRegex = Regex("""(?i)\[(instant_split|delay_split|split)]""")
    private val multiTerminatorRegex = Regex("""(?:\r\n){2,}""")

    fun parseSteps(template: String, context: PayloadContext): List<PayloadStep> {
        if (template.isBlank()) return emptyList()

        val steps = mutableListOf<PayloadStep>()
        var cursor = 0
        for (match in splitRegex.findAll(template)) {
            val chunk = template.substring(cursor, match.range.first)
            if (chunk.isNotEmpty()) {
                val expanded = expandTags(chunk, context)
                appendSplitRequests(expanded, steps)
            }
            val delayMs = when (match.groupValues[1].lowercase()) {
                "instant_split" -> 0L
                "delay_split" -> 350L
                else -> 100L
            }
            steps.add(PayloadStep.Split(delayMs))
            cursor = match.range.last + 1
        }
        if (cursor < template.length) {
            val tail = template.substring(cursor)
            val expandedTail = expandTags(tail, context)
            appendSplitRequests(expandedTail, steps)
        }
        return steps
    }

    /**
     * Splits a single expanded chunk into separate HTTP request sends whenever `\r\n\r\n`
     * separates consecutive requests (e.g. `CONNECT ...\r\n\r\nPATCH ...\r\n\r\n`),
     * so each HTTP request is written and flushed individually to the socket.
     */
    private fun appendSplitRequests(expanded: String, outSteps: MutableList<PayloadStep>) {
        if (expanded.isEmpty()) return

        var start = 0
        val matches = multiTerminatorRegex.findAll(expanded).toList()
        for ((idx, match) in matches.withIndex()) {
            val endOfRequest = match.range.last + 1
            val remainingAfter = expanded.substring(endOfRequest)
            if (remainingAfter.isNotBlank() && idx < matches.lastIndex) {
                // There is another request after this \r\n\r\n boundary -> send this request separately
                val reqPart = expanded.substring(start, endOfRequest)
                if (reqPart.isNotEmpty()) {
                    outSteps.add(PayloadStep.Send(reqPart.toByteArray(Charsets.ISO_8859_1)))
                    outSteps.add(PayloadStep.Split(100L))
                }
                start = endOfRequest
            } else if (remainingAfter.isNotBlank() && idx == matches.lastIndex) {
                // Only one separator found in middle of chunk, followed by a second request without trailing \r\n\r\n yet
                val reqPart = expanded.substring(start, endOfRequest)
                if (reqPart.isNotEmpty()) {
                    outSteps.add(PayloadStep.Send(reqPart.toByteArray(Charsets.ISO_8859_1)))
                    outSteps.add(PayloadStep.Split(100L))
                }
                start = endOfRequest
            }
        }
        if (start < expanded.length) {
            val tail = expanded.substring(start)
            if (tail.isNotEmpty()) {
                outSteps.add(PayloadStep.Send(tail.toByteArray(Charsets.ISO_8859_1)))
            }
        }
    }

    fun countExpectedResponses(steps: List<PayloadStep>): Int {
        val fullPayload = buildString {
            steps.forEach { step ->
                if (step is PayloadStep.Send) {
                    append(String(step.bytes, Charsets.ISO_8859_1))
                }
            }
        }
        if (fullPayload.isBlank()) return 0
        val terminators = multiTerminatorRegex.findAll(fullPayload).count()
        return terminators.coerceAtLeast(1)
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
     * Executes custom HTTP payload injection (with `[split]` delays and automatic multi-request splitting)
     * on [outputStream], then reads one or more HTTP responses on a [PushbackInputStream] wrapper over [inputStream].
     *
     * For Double/Multi-Request payloads (e.g. `CONNECT` + `CF-RAY` / `PATCH` WebSocket Upgrade):
     * - Does NOT abort on an initial `400 Bad Request` or intermediate `200` response.
     * - Drains any `Content-Length` / `chunked` body of intermediate responses.
     * - Continues reading until a `101 Switching Protocols` or subsequent `200 OK` upgrade response
     *   header block ends (`\r\n\r\n`), leaving [PushbackInputStream] aligned at `SSH-2.0-...`.
     */
    fun injectAndAwaitUpgrade(
        outputStream: OutputStream,
        inputStream: InputStream,
        template: String,
        context: PayloadContext
    ): InjectionResult {
        val steps = parseSteps(template, context)
        val expectedResponses = countExpectedResponses(steps)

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

        val pushback = PushbackInputStream(inputStream, 8192)
        var responsesRead = 0
        var lastSuccess: InjectionResult? = null
        var lastRejectedStatus: Int? = null
        val maxAttempts = (expectedResponses + 2).coerceIn(2, 6)

        while (responsesRead < maxAttempts) {
            skipLeadingCrLf(pushback)
            val marker = peekPrefix(pushback, 8)
            if (marker.isEmpty()) {
                if (lastSuccess != null) return lastSuccess
                throw IllegalStateException(
                    lastRejectedStatus?.let { "HTTP handshake rejected (status $it)" }
                        ?: "Remote endpoint closed connection during payload handshake"
                )
            }

            if (marker.startsWith("SSH-", ignoreCase = true)) {
                return lastSuccess ?: InjectionResult(
                    statusCode = null,
                    statusLine = "Direct Stream",
                    bufferedInput = pushback
                )
            }

            if (!marker.startsWith("HTTP/", ignoreCase = true)) {
                // Could be an un-framed HTML error body before the 2nd HTTP response or direct stream
                if (responsesRead == 0 && expectedResponses <= 1) {
                    return InjectionResult(
                        statusCode = null,
                        statusLine = "Direct Stream",
                        bufferedInput = pushback
                    )
                }
                val foundNext = advanceToHttpOrSshMarker(pushback)
                if (!foundNext) {
                    if (lastSuccess != null) return lastSuccess
                    throw IllegalStateException(
                        lastRejectedStatus?.let { "HTTP handshake rejected (status $it)" }
                            ?: "Unexpected response stream during payload handshake"
                    )
                }
                val afterBodyMarker = peekPrefix(pushback, 8)
                if (afterBodyMarker.startsWith("SSH-", ignoreCase = true)) {
                    return lastSuccess ?: InjectionResult(
                        statusCode = null,
                        statusLine = "Direct Stream",
                        bufferedInput = pushback
                    )
                }
            }

            val headerText = readHttpHeaderBlock(pushback)
            val statusLine = headerText.lineSequence().firstOrNull()?.trim().orEmpty()
            val statusCode = Regex("""^HTTP/\S+\s+(\d{3})""")
                .find(statusLine)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()

            responsesRead++

            // 101 Switching Protocols immediately upgrades the socket to WebSocket / SSH
            if (statusCode == 101) {
                return InjectionResult(
                    statusCode = 101,
                    statusLine = statusLine,
                    bufferedInput = pushback
                )
            }

            if (statusCode != null && statusCode in 200..299) {
                val candidate = InjectionResult(
                    statusCode = statusCode,
                    statusLine = statusLine,
                    bufferedInput = pushback
                )
                lastSuccess = candidate

                // Drain HTTP body only if Content-Length / chunked was explicitly sent before a 2nd response
                drainHttpBodyIfFramed(headerText, pushback)

                if (responsesRead >= expectedResponses) {
                    // Check if another HTTP response is already buffered before returning 200
                    if (pushback.available() > 0 && peekPrefix(pushback, 5).startsWith("HTTP/", ignoreCase = true)) {
                        continue
                    }
                    return candidate
                }
                continue
            }

            // Initial/intermediate 4xx/5xx (e.g. 400 Bad Request from first decoy/CONNECT request)
            if (statusCode != null && statusCode >= 400) {
                lastRejectedStatus = statusCode
                drainHttpBodyIfFramed(headerText, pushback)

                if (responsesRead < expectedResponses) {
                    continue
                }
                // Even if expectedResponses == 1, check if a pipelined 2nd HTTP response is already in buffer
                if (pushback.available() > 0 && peekPrefix(pushback, 5).startsWith("HTTP/", ignoreCase = true)) {
                    continue
                }
                break
            }

            // 1xx (other than 101) or 3xx intermediate status: drain and keep reading
            drainHttpBodyIfFramed(headerText, pushback)
        }

        if (lastSuccess != null) {
            return lastSuccess
        }
        throw IllegalStateException("HTTP handshake rejected (status ${lastRejectedStatus ?: "unknown"})")
    }

    private fun peekPrefix(pushback: PushbackInputStream, len: Int): String {
        val buf = ByteArray(len)
        val n = pushback.read(buf)
        if (n <= 0) return ""
        pushback.unread(buf, 0, n)
        return String(buf, 0, n, Charsets.ISO_8859_1)
    }

    private fun skipLeadingCrLf(pushback: PushbackInputStream) {
        while (true) {
            val b = pushback.read()
            if (b < 0) return
            if (b != '\r'.code && b != '\n'.code) {
                pushback.unread(b)
                return
            }
        }
    }

    private fun drainHttpBodyIfFramed(headerText: String, pushback: PushbackInputStream) {
        val contentLength = Regex("""(?im)^Content-Length:\s*(\d+)\s*$""")
            .find(headerText)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()

        if (contentLength != null && contentLength > 0) {
            var remaining = contentLength
            val discardBuf = ByteArray(minOf(remaining, 4096))
            while (remaining > 0) {
                val read = pushback.read(discardBuf, 0, minOf(remaining, discardBuf.size))
                if (read <= 0) break
                remaining -= read
            }
            return
        }

        val isChunked = Regex("""(?im)^Transfer-Encoding:\s*.*chunked""")
            .containsMatchIn(headerText)
        if (isChunked) {
            drainChunkedBody(pushback)
        }
    }

    private fun drainChunkedBody(pushback: PushbackInputStream) {
        while (true) {
            val sizeLine = readAsciiLine(pushback) ?: return
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: return
            if (chunkSize == 0) {
                // Consume trailing CRLF / optional trailers until empty line
                while (true) {
                    val trailer = readAsciiLine(pushback) ?: break
                    if (trailer.isEmpty()) break
                }
                return
            }
            var remaining = chunkSize + 2 // include trailing CRLF
            val discardBuf = ByteArray(minOf(remaining, 4096))
            while (remaining > 0) {
                val read = pushback.read(discardBuf, 0, minOf(remaining, discardBuf.size))
                if (read <= 0) return
                remaining -= read
            }
        }
    }

    private fun advanceToHttpOrSshMarker(pushback: PushbackInputStream): Boolean {
        val window = StringBuilder()
        var scanned = 0
        while (scanned < 16_384) {
            val b = pushback.read()
            if (b < 0) return false
            scanned++
            window.append(b.toChar())
            if (window.length > 16) {
                window.deleteCharAt(0)
            }
            val current = window.toString()
            if (current.endsWith("HTTP/1.", ignoreCase = true) ||
                current.endsWith("HTTP/2", ignoreCase = true)
            ) {
                val marker = if (current.endsWith("HTTP/1.", ignoreCase = true)) "HTTP/1." else "HTTP/2"
                pushback.unread(marker.toByteArray(Charsets.ISO_8859_1))
                return true
            }
            if (current.endsWith("SSH-2.0-", ignoreCase = true)) {
                pushback.unread("SSH-2.0-".toByteArray(Charsets.ISO_8859_1))
                return true
            }
        }
        return false
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (baos.size() < 4096) {
            val b = input.read()
            if (b < 0) return if (baos.size() == 0) null else baos.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(Charsets.ISO_8859_1.name())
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
