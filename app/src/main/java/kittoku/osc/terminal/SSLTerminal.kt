package kittoku.osc.terminal

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import kittoku.osc.ControlMessage
import kittoku.osc.R
import kittoku.osc.Result
import kittoku.osc.SharedBridge
import kittoku.osc.Where
import kittoku.osc.activity.BLANK_ACTIVITY_TYPE_SAVE_CERT
import kittoku.osc.activity.BlankActivity
import kittoku.osc.activity.EXTRA_KEY_CERT
import kittoku.osc.activity.EXTRA_KEY_FILENAME
import kittoku.osc.activity.EXTRA_KEY_TYPE
import kittoku.osc.extension.capacityAfterLimit
import kittoku.osc.extension.slide
import kittoku.osc.extension.toIntAsUByte
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.preference.accessor.getIntPrefValue
import kittoku.osc.preference.accessor.getSetPrefValue
import kittoku.osc.preference.accessor.getStringPrefValue
import kittoku.osc.preference.accessor.getURIPrefValue
import kittoku.osc.service.NOTIFICATION_CERTIFICATE_CHANNEL
import kittoku.osc.service.NOTIFICATION_CERTIFICATE_ID
import kittoku.osc.ui.locale.AppLanguageManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.cert.CertPathValidatorException
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory


private const val HTTP_DELIMITER = "\r\n"
private const val HTTP_SUFFIX = "\r\n\r\n"
private const val MAX_HTTP_RESPONSE_BYTES = 16_384
private const val MAX_TLS_INBOUND_BUFFER_BYTES = 262_144

internal const val SSL_REQUEST_INTERVAL = 10_000L

internal class SSLTerminal(private val bridge: SharedBridge) {
    private val mutex = Mutex()

    private var socket: Socket? = null
    private lateinit var socketInputStream: InputStream
    private lateinit var socketOutputStream: OutputStream
    private lateinit var inboundBuffer: ByteBuffer
    private lateinit var outboundBuffer: ByteBuffer

    private lateinit var engine: SSLEngine

    private var jobInitialize: Job? = null

    private val doUseProxy = getBooleanPrefValue(OscPrefKey.PROXY_DO_USE_PROXY, bridge.prefs)
    private val sslHostname = getStringPrefValue(OscPrefKey.HOME_HOSTNAME, bridge.prefs).trim()
    private val sslPort = getIntPrefValue(OscPrefKey.SSL_PORT, bridge.prefs)
    private val sslTimeout = getIntPrefValue(OscPrefKey.SSL_TIMEOUT, bridge.prefs) * 1000
    private val selectedVersion = getStringPrefValue(OscPrefKey.SSL_VERSION, bridge.prefs)
    private val enabledSuites = getSetPrefValue(OscPrefKey.SSL_SUITES, bridge.prefs)

    @Volatile
    internal var currentStage: String = "INIT"
        private set

    @Volatile
    internal var lastStageDetail: String = ""
        private set

    private fun updateStage(stage: String, detail: String) {
        currentStage = stage
        lastStageDetail = detail
        bridge.service.logWriter?.write("SSL [$stage]: $detail")
    }

    internal fun initialize() {
        jobInitialize = bridge.service.scope.launch(bridge.handler) {
            if (!establishSSL()) return@launch

            if (!establishHttp()) return@launch

            bridge.controlMailbox.send(ControlMessage(Where.SSL, Result.PROCEEDED))
        }
    }

    private suspend fun createTrustManagers(): Array<TrustManager>? {
        val certDirUri = getURIPrefValue(OscPrefKey.SSL_CERT_DIR, bridge.prefs)
        val document = certDirUri?.let { DocumentFile.fromTreeUri(bridge.service, it) }
        if (document == null || !document.canRead()) {
            bridge.controlMailbox.send(
                ControlMessage(Where.CERT, Result.ERR_PARSING_FAILED, "Certificate directory is unavailable or permission was revoked")
            )
            return null
        }

        val certFactory = CertificateFactory.getInstance("X.509")
        val keyStore = KeyStore.getDefaultType().let {
            KeyStore.getInstance(it)
        }
        keyStore.load(null, null)

        for (file in document.listFiles()) {
            if (file.isFile) {
                val rawStream = bridge.service.contentResolver.openInputStream(file.uri) ?: continue
                val ca: X509Certificate = try {
                    BufferedInputStream(rawStream).use { stream ->
                        certFactory.generateCertificate(stream) as X509Certificate
                    }
                } catch (e: CertificateException) {
                    bridge.controlMailbox.send(
                        ControlMessage(Where.CERT, Result.ERR_PARSING_FAILED, generateParsingCertLog(file.name, e))
                    )
                    return null
                }

                keyStore.setCertificateEntry(file.name ?: file.uri.toString(), ca)
            }
        }

        val tmFactory = TrustManagerFactory.getDefaultAlgorithm().let {
            TrustManagerFactory.getInstance(it)
        }
        tmFactory.init(keyStore)

        return tmFactory.trustManagers
    }

    private suspend fun establishSSL(): Boolean {
        val sslContext = if (getBooleanPrefValue(OscPrefKey.SSL_DO_SPECIFY_CERT, bridge.prefs)) {
            val managers = createTrustManagers() ?: return false

            SSLContext.getInstance(selectedVersion).also {
                it.init(null, managers, null)
            }
        } else {
            SSLContext.getDefault()
        }

        engine = sslContext.createSSLEngine(sslHostname, sslPort)
        engine.useClientMode = true

        if (selectedVersion != "DEFAULT") {
            engine.enabledProtocols = arrayOf(selectedVersion)
        }

        if (getBooleanPrefValue(OscPrefKey.SSL_DO_SELECT_SUITES, bridge.prefs)) {
            val sortedSuites = engine.supportedCipherSuites.filter {
                enabledSuites.contains(it)
            }

            engine.enabledCipherSuites = sortedSuites.toTypedArray()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val sniHost = if (getBooleanPrefValue(OscPrefKey.SSL_DO_USE_CUSTOM_SNI, bridge.prefs)) {
                getStringPrefValue(OscPrefKey.SSL_CUSTOM_SNI, bridge.prefs).trim()
            } else {
                sslHostname
            }
            if (isValidSniHostname(sniHost)) {
                engine.sslParameters = engine.sslParameters.also {
                    it.serverNames = listOf(SNIHostName(sniHost))
                }
            }
        }

        val socketHostname = if (doUseProxy) {
            getStringPrefValue(OscPrefKey.PROXY_HOSTNAME, bridge.prefs).trim()
        } else {
            sslHostname
        }
        val socketPort = if (doUseProxy) getIntPrefValue(OscPrefKey.PROXY_PORT, bridge.prefs) else sslPort
        socket = connectSocket(socketHostname, socketPort).also {
            bridge.service.protect(it)
            socketInputStream = it.getInputStream()
            socketOutputStream = it.getOutputStream()
        }

        if (doUseProxy) {
            updateStage("HTTP_PROXY", "Establishing HTTP CONNECT tunnel via $socketHostname:$socketPort")
            if (!establishProxy()) {
                return false
            }
        }

        val packetBufSize = engine.session.packetBufferSize.coerceAtLeast(32_768)
        inboundBuffer = ByteBuffer.allocate(packetBufSize).also { it.limit(0) }
        outboundBuffer = ByteBuffer.allocate(packetBufSize)

        try {
            val protocols = engine.enabledProtocols.joinToString(",")
            val sniLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                engine.sslParameters.serverNames?.joinToString(",") ?: "none"
            } else {
                "n/a"
            }
            updateStage("TLS_HANDSHAKE", "Starting TLS handshake (protocols=[$protocols], sni=$sniLabel)")
            startSSLHandshake()
            updateStage(
                "TLS_HANDSHAKE_DONE",
                "Negotiated ${engine.session.protocol} / ${engine.session.cipherSuite}"
            )
        } catch (e: CertificateException) {
            val cause = e.cause
            if (cause is CertPathValidatorException) {
                notifyUntrustedCertificate(cause.certPath.certificates[0])

                bridge.controlMailbox.send(ControlMessage(Where.CERT_PATH, Result.ERR_VERIFICATION_FAILED, generateCertPathLog(cause)))

                return false
            } else {
                throw e
            }
        }

        if (getBooleanPrefValue(OscPrefKey.SSL_DO_VERIFY, bridge.prefs)) {
            updateStage("HOSTNAME_VERIFY", "Verifying hostname $sslHostname")
            HttpsURLConnection.getDefaultHostnameVerifier().also {
                if (!it.verify(sslHostname, engine.session)) {
                    bridge.controlMailbox.send(ControlMessage(Where.SSL, Result.ERR_VERIFICATION_FAILED))
                    return false
                }
            }
        }

        return true
    }

    private fun connectSocket(hostname: String, port: Int): Socket {
        updateStage("DNS_RESOLVE", "Resolving $hostname:$port")
        val resolved = InetAddress.getAllByName(hostname)
        if (resolved.isEmpty()) {
            throw IOException("No IP addresses resolved for $hostname")
        }

        val ordered = resolved.sortedBy { if (it is Inet4Address) 0 else 1 }
        bridge.service.logWriter?.write(
            "SSL: Resolved $hostname -> ${ordered.joinToString { it.hostAddress ?: it.toString() }}"
        )

        val perAttemptTimeout = if (ordered.size == 1) {
            sslTimeout
        } else {
            (sslTimeout / ordered.size).coerceAtLeast(3_000)
        }

        var lastException: IOException? = null
        for (address in ordered) {
            val ip = address.hostAddress ?: address.toString()
            updateStage("TCP_CONNECT", "Connecting to $ip:$port (timeout=${perAttemptTimeout}ms)")
            val candidate = Socket()
            try {
                candidate.connect(InetSocketAddress(address, port), perAttemptTimeout)
                candidate.soTimeout = sslTimeout
                bridge.service.logWriter?.write("SSL: TCP connected to $ip:$port")
                return candidate
            } catch (e: IOException) {
                bridge.service.logWriter?.write(
                    "SSL: TCP connect failed for $ip:$port (${e.javaClass.simpleName}: ${e.message})"
                )
                lastException = e
                try {
                    candidate.close()
                } catch (_: IOException) { }
            }
        }

        throw lastException ?: IOException("Failed to connect to $hostname:$port")
    }

    private fun isValidSniHostname(host: String): Boolean {
        if (host.isEmpty() || !host.contains('.')) return false
        if (host.contains(':')) return false // IPv6 literal
        val ipv4Pattern = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        if (ipv4Pattern.matches(host)) return false
        return try {
            SNIHostName(host)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private suspend fun startSSLHandshake() {
        val appBuffer = ByteBuffer.allocate(engine.session.applicationBufferSize.coerceAtLeast(16_384))
        var wrapStep = 0
        var unwrapStep = 0

        engine.beginHandshake()

        while (true) {
            yield()

            when (engine.handshakeStatus) {
                SSLEngineResult.HandshakeStatus.NEED_WRAP -> {
                    appBuffer.clear()
                    appBuffer.limit(0)
                    val result = send(appBuffer)
                    wrapStep += 1
                    updateStage(
                        "TLS_HANDSHAKE",
                        "Sent TLS record #$wrapStep (${result.bytesProduced()}B), next=${result.handshakeStatus}"
                    )
                    if (result.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) {
                        break
                    }
                }

                SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> {
                    appBuffer.clear()
                    appBuffer.limit(0)
                    val result = receive(appBuffer)
                    unwrapStep += 1
                    updateStage(
                        "TLS_HANDSHAKE",
                        "Unwrapped TLS record #$unwrapStep (${result.bytesConsumed()}B), next=${result.handshakeStatus}"
                    )
                    if (result.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) {
                        break
                    }
                }

                SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                    while (true) {
                        val task = engine.delegatedTask ?: break
                        task.run()
                    }
                }

                SSLEngineResult.HandshakeStatus.FINISHED,
                SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING -> {
                    break
                }
            }
        }
    }

    private fun containsHeaderInjection(value: String): Boolean {
        return value.any { it == '\r' || it == '\n' }
    }

    private suspend fun establishProxy(): Boolean {
        if (containsHeaderInjection(sslHostname)) {
            bridge.controlMailbox.send(ControlMessage(Where.PROXY, Result.ERR_UNEXPECTED_MESSAGE, "Invalid hostname characters"))
            return false
        }

        val username = getStringPrefValue(OscPrefKey.PROXY_USERNAME, bridge.prefs)
        val password = getStringPrefValue(OscPrefKey.PROXY_PASSWORD, bridge.prefs)

        val request = mutableListOf(
            "CONNECT ${sslHostname}:${sslPort} HTTP/1.1",
            "Host: ${sslHostname}:${sslPort}",
            "SSTPVERSION: 1.0"
        ).also {
            if (username.isNotEmpty() || password.isNotEmpty()) {
                val encoded = Base64.encode(
                    "$username:$password".toByteArray(Charsets.US_ASCII),
                    Base64.NO_WRAP
                ).toString(Charsets.US_ASCII)

                it.add("Proxy-Authorization: Basic $encoded")
            }
        }.joinToString(separator = HTTP_DELIMITER, postfix = HTTP_SUFFIX).toByteArray(Charsets.US_ASCII)

        socketOutputStream.write(request)
        socketOutputStream.flush()

        val responseBuilder = StringBuilder()
        while (true) {
            val b = socketInputStream.read()
            if (b < 0) {
                throw EOFException("HTTP proxy closed connection before sending response headers")
            }
            responseBuilder.append(b.toChar())

            if (responseBuilder.length > MAX_HTTP_RESPONSE_BYTES) {
                bridge.controlMailbox.send(ControlMessage(Where.PROXY, Result.ERR_UNEXPECTED_MESSAGE, "Proxy response header too large"))
                return false
            }

            if (responseBuilder.endsWith(HTTP_SUFFIX)) {
                break
            }
        }

        val responseHeader = responseBuilder.toString().split(HTTP_DELIMITER).firstOrNull().orEmpty()

        if (responseHeader.contains(" 407") || responseHeader.contains(" 403")) {
            bridge.controlMailbox.send(ControlMessage(Where.PROXY, Result.ERR_AUTHENTICATION_FAILED, responseHeader))
            return false
        }

        if (!responseHeader.contains(" 200")) {
            bridge.controlMailbox.send(ControlMessage(Where.PROXY, Result.ERR_UNEXPECTED_MESSAGE, responseHeader))
            return false
        }

        return true
    }

    private suspend fun establishHttp(): Boolean {
        if (containsHeaderInjection(sslHostname)) {
            bridge.controlMailbox.send(ControlMessage(Where.SSL, Result.ERR_UNEXPECTED_MESSAGE, "Invalid hostname characters"))
            return false
        }

        val buffer = ByteBuffer.allocate(getApplicationBufferSize().coerceAtLeast(16_384))
        val hostHeader = if (sslPort == 443) sslHostname else "$sslHostname:$sslPort"

        val request = arrayOf(
            "SSTP_DUPLEX_POST /sra_{BA195980-CD49-458b-9E23-C84EE0ADCD75}/ HTTP/1.1",
            "Content-Length: 18446744073709551615",
            "Host: $hostHeader",
            "SSTPCORRELATIONID: {${bridge.guid}}"
        ).joinToString(separator = HTTP_DELIMITER, postfix = HTTP_SUFFIX).toByteArray(Charsets.US_ASCII)

        updateStage("SSTP_HTTP_REQUEST", "Sending SSTP_DUPLEX_POST (Host: $hostHeader)")
        buffer.put(request)
        buffer.flip()

        send(buffer)

        buffer.position(0)
        buffer.limit(0)

        updateStage("SSTP_HTTP_RESPONSE", "Waiting for SSTP HTTP 200 response")
        val responseBuilder = StringBuilder()
        outer@ while (true) {
            receive(buffer)

            for (i in 0 until buffer.remaining()) {
                responseBuilder.append(buffer.get().toIntAsUByte().toChar())

                if (responseBuilder.length > MAX_HTTP_RESPONSE_BYTES) {
                    bridge.controlMailbox.send(ControlMessage(Where.SSL, Result.ERR_UNEXPECTED_MESSAGE, "SSTP HTTP response header too large"))
                    return false
                }

                if (responseBuilder.endsWith(HTTP_SUFFIX)) {
                    break@outer
                }
            }
        }

        val statusLine = responseBuilder.toString().split(HTTP_DELIMITER).firstOrNull().orEmpty()
        updateStage("SSTP_HTTP_DONE", "Response: $statusLine")
        if (!statusLine.contains(" 200")) {
            bridge.controlMailbox.send(ControlMessage(Where.SSL, Result.ERR_UNEXPECTED_MESSAGE, statusLine))
            return false
        }


        socket?.soTimeout = 1_000
        socket?.let { bridge.service.protect(it) }
        return true
    }

    private fun generateParsingCertLog(filename: String?, exception: CertificateException): String {
        var log = "[FAILED FILE]\n$filename\n\n"

        log += "[STACK TRACE]\n${exception.stackTraceToString()}"

        return log
    }

    private fun generateCertPathLog(exception: CertPathValidatorException): String {
        var log = "[MESSAGE]\n${exception.message}\n\n"

        if (Build.VERSION.SDK_INT >= 24) {
            log += "[REASON]\n${exception.reason}\n\n"
        }

        log += "[CERT PATH]\n"
        exception.certPath.certificates.forEachIndexed { i, cert ->
            log += "-----CERT at $i-----\n"
            log += "$cert\n"
            log += "-----END CERT-----\n\n"
        }

        log += "[FAILED CERT INDEX]\n"
        log += if (exception.index == -1) "NOT DEFINED" else exception.index.toString()
        log += "\n\n"

        log += "[STACK TRACE]\n${exception.stackTraceToString()}"

        return log
    }

    private fun notifyUntrustedCertificate(cert: Certificate) {
        val basename = if (cert is X509Certificate) {
            cert.subjectX500Principal.name
        } else {
            "server"
        }

        val saveIntent = Intent(bridge.service, BlankActivity::class.java).also {
            it.putExtra(EXTRA_KEY_TYPE, BLANK_ACTIVITY_TYPE_SAVE_CERT)
            it.putExtra(EXTRA_KEY_CERT, cert.encoded)
            it.putExtra(EXTRA_KEY_FILENAME, "$basename.crt")
        }

        val pendingIntent = PendingIntent.getActivity(
            bridge.service,
            0,
            saveIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )

        val loc = AppLanguageManager.localizedContext(bridge.service)
        NotificationCompat.Builder(bridge.service, NOTIFICATION_CERTIFICATE_CHANNEL).also {
            it.priority = NotificationCompat.PRIORITY_LOW
            it.setSilent(true)
            it.setSmallIcon(R.drawable.ic_baseline_vpn_lock_24)
            it.setAutoCancel(true)
            it.setContentTitle(loc.getString(R.string.notif_cert_title))
            it.setContentText(loc.getString(R.string.notif_cert_text))
            it.setStyle(NotificationCompat.BigTextStyle())
            it.setContentIntent(pendingIntent)
        }.build().also {
            bridge.service.tryNotify(it, NOTIFICATION_CERTIFICATE_ID)
        }
    }

    internal fun getSession(): SSLSession {
        return engine.session
    }

    internal fun getSessionOrNull(): SSLSession? {
        return if (::engine.isInitialized) engine.session else null
    }

    internal fun getServerCertificate(): ByteArray {
        val certs = engine.session.peerCertificates
        if (certs.isNullOrEmpty()) {
            throw IOException("Peer did not present an X.509 certificate")
        }
        return certs[0].encoded
    }

    internal fun getApplicationBufferSize(): Int {
        return engine.session.applicationBufferSize
    }

    internal fun receive(buffer: ByteBuffer): SSLEngineResult {
        var startPayload: Int
        var result: SSLEngineResult

        while (true) {
            startPayload = buffer.position()
            buffer.position(buffer.limit())
            buffer.limit(buffer.capacity())

            result = engine.unwrap(inboundBuffer, buffer)

            when (result.status) {
                SSLEngineResult.Status.OK -> {
                    break
                }

                SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                    buffer.limit(buffer.position())
                    buffer.position(startPayload)

                    buffer.slide()
                }

                SSLEngineResult.Status.BUFFER_UNDERFLOW -> {
                    buffer.limit(buffer.position())
                    buffer.position(startPayload)

                    inboundBuffer.slide()
                    if (inboundBuffer.capacityAfterLimit == 0) {
                        val nextCapacity = inboundBuffer.capacity() * 2
                        if (nextCapacity > MAX_TLS_INBOUND_BUFFER_BYTES) {
                            throw IOException("TLS inbound record exceeds max buffer size ($MAX_TLS_INBOUND_BUFFER_BYTES bytes)")
                        }
                        val grown = ByteBuffer.allocate(nextCapacity)
                        grown.put(inboundBuffer)
                        grown.flip()
                        inboundBuffer = grown
                    }

                    try {
                        val readSize = socketInputStream.read(
                            inboundBuffer.array(),
                            inboundBuffer.limit(),
                            inboundBuffer.capacityAfterLimit
                        )

                        if (readSize < 0) {
                            throw EOFException("SSL peer closed connection during $currentStage")
                        }

                        inboundBuffer.limit(inboundBuffer.limit() + readSize)
                    } catch (_: SocketTimeoutException) { }
                }

                SSLEngineResult.Status.CLOSED -> {
                    throw EOFException("SSLEngine closed during $currentStage")
                }

                else -> {
                    throw NotImplementedError(result.status.name)
                }
            }
        }

        buffer.limit(buffer.position())
        buffer.position(startPayload)

        return result
    }

    internal suspend fun send(buffer: ByteBuffer): SSLEngineResult {
        mutex.withLock {
            var result: SSLEngineResult

            while (true) {
                outboundBuffer.clear()

                result = engine.wrap(buffer, outboundBuffer)
                when (result.status) {
                    SSLEngineResult.Status.OK -> {
                        socketOutputStream.write(
                            outboundBuffer.array(),
                            0,
                            outboundBuffer.position()
                        )
                        if (!buffer.hasRemaining()) {
                            socketOutputStream.flush()
                            break
                        }
                    }

                    SSLEngineResult.Status.BUFFER_OVERFLOW -> {
                        val nextSize = maxOf(
                            engine.session.packetBufferSize,
                            outboundBuffer.capacity() * 2
                        ).coerceAtMost(MAX_TLS_INBOUND_BUFFER_BYTES)
                        if (nextSize <= outboundBuffer.capacity()) {
                            throw IOException("TLS outbound buffer overflow")
                        }
                        outboundBuffer = ByteBuffer.allocate(nextSize)
                    }

                    SSLEngineResult.Status.CLOSED -> {
                        throw EOFException("SSLEngine closed while sending during $currentStage")
                    }

                    else -> {
                        throw NotImplementedError(result.status.name)
                    }
                }
            }

            return result
        }
    }

    internal fun close() {
        jobInitialize?.cancel()
        try {
            socket?.close()
        } catch (_: IOException) { }
    }
}
