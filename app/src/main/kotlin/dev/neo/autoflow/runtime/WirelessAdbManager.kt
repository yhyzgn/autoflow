package dev.neo.autoflow.runtime

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

enum class WirelessAdbState {
    UNPAIRED,
    DISCONNECTED,
    PAIRING,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class WirelessAdbSnapshot(
    val state: WirelessAdbState = WirelessAdbState.UNPAIRED,
    val paired: Boolean = false,
    val endpoint: String? = null,
    val lastMessage: String? = null,
    val lastVerifiedUid: String? = null,
)

internal object WirelessAdbManager {
    private const val PREFS_NAME = "autoflow_wireless_adb"
    private const val KEY_PAIRED = "paired"
    private const val KEY_LAST_HOST = "last_host"
    private const val KEY_LAST_PORT = "last_port"
    private const val KEY_DIR_NAME = "wireless_adb"
    private const val PRIVATE_KEY_FILE = "adb_private_key.pk8"
    private const val CERT_FILE = "adb_cert.der"
    private const val MAX_SHELL_OUTPUT_BYTES = 65_536
    private const val RC_MARKER_PREFIX = "__AF_RC__:"
    private const val ALIVE_MARKER_PREFIX = "__AF_ALIVE__:"
    private val rcMarkerRegex = Regex("""__AF_RC__:(\d+)""")
    private val aliveMarkerRegex = Regex("""__AF_ALIVE__:([^\r\n]+)""")

    private val safePackageRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    private val sixDigitCodeRegex = Regex("^\\d{6}$")
    private val mutex = Mutex()

    @Volatile private var connectionManager: AutoFlowAdbConnectionManager? = null

    private val _status = MutableStateFlow(WirelessAdbSnapshot())
    val status: StateFlow<WirelessAdbSnapshot> = _status.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isNativePairingSupported(): Boolean = Build.VERSION.SDK_INT >= 30

    fun isPaired(context: Context): Boolean = prefs(context).getBoolean(KEY_PAIRED, false)

    fun isPairedOrConnected(context: Context): Boolean {
        if (isPaired(context)) return true
        return connectionManager?.let { runCatching { it.isConnected }.getOrDefault(false) } == true
    }

    fun refreshStatus(context: Context) {
        val p = prefs(context)
        val paired = p.getBoolean(KEY_PAIRED, false)
        val host = p.getString(KEY_LAST_HOST, null)
        val port = p.getInt(KEY_LAST_PORT, -1).takeIf { it in 1..65535 }
        val connected = connectionManager?.let { runCatching { it.isConnected }.getOrDefault(false) } == true
        val current = _status.value
        val nextState = when {
            connected -> WirelessAdbState.CONNECTED
            current.state == WirelessAdbState.PAIRING || current.state == WirelessAdbState.CONNECTING -> current.state
            current.state == WirelessAdbState.ERROR && !paired -> WirelessAdbState.ERROR
            paired -> WirelessAdbState.DISCONNECTED
            else -> WirelessAdbState.UNPAIRED
        }
        val endpoint = if (host != null && port != null) "$host:$port" else current.endpoint
        _status.value = current.copy(
            state = nextState,
            paired = paired || connected,
            endpoint = endpoint,
        )
    }

    private fun ensureManager(context: Context): AutoFlowAdbConnectionManager {
        connectionManager?.let { return it }
        val appContext = context.applicationContext
        val (privateKey, cert) = loadOrCreateKeyAndCert(appContext)
        val mgr = AutoFlowAdbConnectionManager(privateKey, cert)
        connectionManager = mgr
        return mgr
    }

    private fun keyDir(context: Context): File =
        File(context.noBackupFilesDir, KEY_DIR_NAME).apply { mkdirs() }

    private fun legacyKeyDir(context: Context): File =
        File(context.filesDir, KEY_DIR_NAME)

    private fun loadOrCreateKeyAndCert(context: Context): Pair<PrivateKey, Certificate> {
        val dir = keyDir(context)
        val keyFile = AtomicFile(File(dir, PRIVATE_KEY_FILE))
        val certFile = AtomicFile(File(dir, CERT_FILE))
        // Seamlessly migrate any pre-existing keypair from filesDir into noBackupFilesDir.
        val legacyDir = legacyKeyDir(context)
        val legacyKey = File(legacyDir, PRIVATE_KEY_FILE)
        val legacyCert = File(legacyDir, CERT_FILE)
        if (!keyFile.baseFile.exists() && legacyKey.exists() && legacyCert.exists()) {
            runCatching {
                legacyKey.copyTo(keyFile.baseFile, overwrite = true)
                legacyCert.copyTo(certFile.baseFile, overwrite = true)
                legacyKey.delete()
                legacyCert.delete()
                legacyDir.delete()
            }
        }
        if (keyFile.baseFile.exists() && certFile.baseFile.exists()) {
            val loaded = runCatching {
                val keyBytes = keyFile.readFully()
                val certBytes = certFile.readFully()
                val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyBytes))
                val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certBytes))
                key to cert
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, SecureRandom())
        val pair = generator.generateKeyPair()
        val now = System.currentTimeMillis()
        val subject = X500Name("CN=AutoFlow")
        val serial = BigInteger.valueOf(now).abs().add(BigInteger.ONE)
        val notBefore = Date(now - 86_400_000L)
        val notAfter = Date(now + 10L * 365L * 86_400_000L)
        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            pair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(pair.private)
        val holder = builder.build(signer)
        val cert = JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider())
            .getCertificate(holder)

        writeAtomic(keyFile, pair.private.encoded)
        writeAtomic(certFile, cert.encoded)
        return pair.private to cert
    }

    private fun writeAtomic(file: AtomicFile, bytes: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    private suspend fun discoverMdnsEndpoint(
        context: Context,
        serviceType: String,
        timeoutMillis: Long,
    ): Pair<InetAddress, Int>? {
        val found = CompletableDeferred<Pair<InetAddress, Int>>()
        val mdns = AdbMdns(context.applicationContext, serviceType) { host, port ->
            if (host != null && port in 1..65535 && !found.isCompleted) {
                found.complete(host to port)
            }
        }
        return try {
            withContext(Dispatchers.Main.immediate) { mdns.start() }
            withTimeoutOrNull(timeoutMillis) { found.await() }
        } finally {
            runCatching { withContext(Dispatchers.Main.immediate) { mdns.stop() } }
        }
    }

    private fun saveEndpoint(appContext: Context, host: String, port: Int) {
        if (host.isBlank() || port !in 1..65535) return
        prefs(appContext).edit().apply {
            putBoolean(KEY_PAIRED, true)
            putString(KEY_LAST_HOST, host)
            putInt(KEY_LAST_PORT, port)
        }.apply()
    }

    private fun savedEndpoint(appContext: Context): Pair<String, Int>? {
        val p = prefs(appContext)
        val host = p.getString(KEY_LAST_HOST, null)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val port = p.getInt(KEY_LAST_PORT, -1).takeIf { it in 1..65535 } ?: return null
        return host to port
    }

    private suspend fun tryDirectConnect(
        manager: AutoFlowAdbConnectionManager,
        host: String,
        port: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        runInterruptible {
            runCatching {
                manager.disconnectQuietly()
                manager.setHostAddress(host)
                manager.connect(host, port)
            }.getOrDefault(false)
        }
    }

    suspend fun pair(
        context: Context,
        rawCode: String,
        manualHost: String? = null,
        manualPort: Int? = null,
        discoveryTimeoutMillis: Long = 15_000L,
    ): Result<String> = mutex.withLock {
        val appContext = context.applicationContext
        val code = rawCode.filter { it.isDigit() }
        if (!sixDigitCodeRegex.matches(code)) {
            return@withLock Result.failure(IllegalArgumentException("配对码须为 6 位数字"))
        }
        _status.value = _status.value.copy(
            state = WirelessAdbState.PAIRING,
            lastMessage = if (manualPort == null) "正在自动发现无线调试配对端口…" else "正在配对 $manualHost:$manualPort…",
        )
        try {
            val targetHost: String
            val targetPort: Int
            if (manualPort != null && manualPort in 1..65535) {
                targetHost = manualHost?.trim().takeUnless { it.isNullOrEmpty() } ?: "127.0.0.1"
                targetPort = manualPort
            } else {
                val discovered = discoverMdnsEndpoint(appContext, AdbMdns.SERVICE_TYPE_TLS_PAIRING, discoveryTimeoutMillis)
                    ?: run {
                        val msg = "未发现无线调试配对服务：请确认已连接 Wi-Fi 并保持「使用配对码配对设备」弹窗打开"
                        _status.value = _status.value.copy(state = WirelessAdbState.ERROR, lastMessage = msg)
                        return@withLock Result.failure(IllegalStateException(msg))
                    }
                targetHost = discovered.first.hostAddress ?: "127.0.0.1"
                targetPort = discovered.second
            }

            _status.value = _status.value.copy(
                state = WirelessAdbState.PAIRING,
                endpoint = "$targetHost:$targetPort",
                lastMessage = "正在与 $targetHost:$targetPort 执行配对握手…",
            )
            val manager = withContext(Dispatchers.IO) { ensureManager(appContext) }
            val paired = withContext(Dispatchers.IO) {
                runInterruptible {
                    manager.setHostAddress(targetHost)
                    manager.pair(targetHost, targetPort, code)
                }
            }
            if (!paired) {
                val msg = "配对失败：请核对 6 位配对码与端口（弹窗关闭后旧配对码会立即失效）"
                _status.value = _status.value.copy(state = WirelessAdbState.ERROR, lastMessage = msg)
                return@withLock Result.failure(IllegalStateException(msg))
            }
            prefs(appContext).edit().putBoolean(KEY_PAIRED, true).apply()
            _status.value = _status.value.copy(
                state = WirelessAdbState.DISCONNECTED,
                paired = true,
                lastMessage = "配对成功，正在自动建立连接…",
            )
            // After pairing closes the pairing port, Android adbd can take ~0.5-1.5s to advertise the connect port.
            var lastConnectResult: Result<String> = Result.failure(IllegalStateException("等待连接端口超时"))
            for (attempt in 1..3) {
                lastConnectResult = connectLocked(
                    appContext = appContext,
                    manualHost = null,
                    manualPort = null,
                    timeoutMillis = 6_000L,
                    forceReconnect = true,
                )
                if (lastConnectResult.isSuccess) break
                if (attempt < 3) delay(800L)
            }
            PowerMonitorService.refreshNotification(appContext)
            if (lastConnectResult.isSuccess) {
                Result.success("配对并连接成功（${_status.value.endpoint ?: targetHost}）")
            } else {
                Result.success("配对成功，但暂未连上无线调试端口：${lastConnectResult.exceptionOrNull()?.message ?: "请确认无线调试保持开启"}")
            }
        } catch (cancelled: CancellationException) {
            _status.value = _status.value.copy(
                state = if (isPaired(appContext)) WirelessAdbState.DISCONNECTED else WirelessAdbState.UNPAIRED,
                lastMessage = "配对已取消",
            )
            throw cancelled
        } catch (failure: Exception) {
            val detail = failure.message?.take(120)?.ifBlank { failure.javaClass.simpleName } ?: "未知错误"
            val msg = "配对失败：$detail"
            _status.value = _status.value.copy(state = WirelessAdbState.ERROR, lastMessage = msg)
            Result.failure(IllegalStateException(msg))
        }
    }

    suspend fun autoReconnectIfPaired(context: Context) {
        val appContext = context.applicationContext
        refreshStatus(appContext)
        if (!isPaired(appContext)) return
        if (connectionManager?.let { runCatching { it.isConnected }.getOrDefault(false) } == true) {
            PowerMonitorService.refreshNotification(appContext)
            return
        }
        if (!mutex.tryLock()) return
        try {
            if (!isPaired(appContext)) return
            val manager = withContext(Dispatchers.IO) { ensureManager(appContext) }
            if (runCatching { manager.isConnected }.getOrDefault(false)) {
                _status.value = _status.value.copy(state = WirelessAdbState.CONNECTED, paired = true)
                PowerMonitorService.refreshNotification(appContext)
                return
            }
            val saved = savedEndpoint(appContext)
            var connected = false
            var endpointLabel: String? = saved?.let { "${it.first}:${it.second}" }
            var resolvedHost: String? = null
            var resolvedPort: Int? = null
            if (saved != null) {
                val (lastHost, lastPort) = saved
                if (tryDirectConnect(manager, lastHost, lastPort)) {
                    connected = true
                    resolvedHost = lastHost
                    resolvedPort = lastPort
                    endpointLabel = "$lastHost:$lastPort"
                } else if (lastHost != "127.0.0.1" && tryDirectConnect(manager, "127.0.0.1", lastPort)) {
                    connected = true
                    resolvedHost = "127.0.0.1"
                    resolvedPort = lastPort
                    endpointLabel = "127.0.0.1:$lastPort"
                }
            }
            if (!connected) {
                val discovered = discoverMdnsEndpoint(appContext, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 3_000L)
                if (discovered != null) {
                    val host = discovered.first.hostAddress ?: "127.0.0.1"
                    val port = discovered.second
                    if (tryDirectConnect(manager, host, port)) {
                        connected = true
                        resolvedHost = host
                        resolvedPort = port
                        endpointLabel = "$host:$port"
                    } else if (host != "127.0.0.1" && tryDirectConnect(manager, "127.0.0.1", port)) {
                        connected = true
                        resolvedHost = "127.0.0.1"
                        resolvedPort = port
                        endpointLabel = "127.0.0.1:$port"
                    }
                }
            }
            if (connected) {
                if (resolvedHost != null && resolvedPort != null) saveEndpoint(appContext, resolvedHost, resolvedPort)
                val uidHint = runCatching { execShellLocked(manager, "id", 4_000L) }.getOrNull()
                    ?.lineSequence()?.firstOrNull()?.take(80)
                _status.value = _status.value.copy(
                    state = WirelessAdbState.CONNECTED,
                    paired = true,
                    endpoint = endpointLabel,
                    lastVerifiedUid = uidHint ?: _status.value.lastVerifiedUid,
                    lastMessage = if (uidHint != null) "已自动重连（$uidHint）" else "已自动重连无线调试",
                )
            } else {
                _status.value = _status.value.copy(
                    state = WirelessAdbState.DISCONNECTED,
                    paired = true,
                    endpoint = endpointLabel ?: _status.value.endpoint,
                )
            }
            PowerMonitorService.refreshNotification(appContext)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AdbPairingRequiredException) {
            prefs(appContext).edit().putBoolean(KEY_PAIRED, false).apply()
            _status.value = _status.value.copy(
                state = WirelessAdbState.UNPAIRED,
                paired = false,
                lastVerifiedUid = null,
                lastMessage = "配对凭据已失效，请重新配对",
            )
            PowerMonitorService.refreshNotification(appContext)
        } catch (_: Exception) {
            // Silent background reconnect must not disturb normal app startup.
            _status.value = _status.value.copy(
                state = if (isPaired(appContext)) WirelessAdbState.DISCONNECTED else WirelessAdbState.UNPAIRED,
            )
            PowerMonitorService.refreshNotification(appContext)
        } finally {
            mutex.unlock()
        }
    }

    suspend fun connect(
        context: Context,
        manualHost: String? = null,
        manualPort: Int? = null,
        timeoutMillis: Long = 6_000L,
    ): Result<String> = mutex.withLock {
        connectLocked(
            appContext = context.applicationContext,
            manualHost = manualHost,
            manualPort = manualPort,
            timeoutMillis = timeoutMillis,
            forceReconnect = manualPort != null,
        )
    }

    private suspend fun connectLocked(
        appContext: Context,
        manualHost: String?,
        manualPort: Int?,
        timeoutMillis: Long,
        forceReconnect: Boolean = false,
    ): Result<String> {
        val manager = withContext(Dispatchers.IO) { ensureManager(appContext) }
        if (!forceReconnect && manualPort == null && runCatching { manager.isConnected }.getOrDefault(false)) {
            _status.value = _status.value.copy(
                state = WirelessAdbState.CONNECTED,
                paired = true,
            )
            return Result.success("无线调试已连接")
        }
        _status.value = _status.value.copy(
            state = WirelessAdbState.CONNECTING,
            lastMessage = if (manualPort == null) "正在连接无线调试…" else "正在连接 ${manualHost ?: "127.0.0.1"}:$manualPort…",
        )
        return try {
            var connected = false
            var endpointLabel = "自动发现"
            var resolvedHost: String? = null
            var resolvedPort: Int? = null

            if (manualPort != null && manualPort in 1..65535) {
                val host = manualHost?.trim().takeUnless { it.isNullOrEmpty() } ?: "127.0.0.1"
                resolvedHost = host
                resolvedPort = manualPort
                endpointLabel = "$host:$manualPort"
                connected = tryDirectConnect(manager, host, manualPort)
            } else {
                // 1) Fast path: retry last known connect endpoint before starting mDNS discovery.
                val saved = savedEndpoint(appContext)
                if (saved != null) {
                    val (lastHost, lastPort) = saved
                    if (tryDirectConnect(manager, lastHost, lastPort)) {
                        connected = true
                        resolvedHost = lastHost
                        resolvedPort = lastPort
                        endpointLabel = "$lastHost:$lastPort"
                    } else if (lastHost != "127.0.0.1" && tryDirectConnect(manager, "127.0.0.1", lastPort)) {
                        connected = true
                        resolvedHost = "127.0.0.1"
                        resolvedPort = lastPort
                        endpointLabel = "127.0.0.1:$lastPort"
                    }
                }
                // 2) Fresh mDNS TLS connect port discovery (handles port rotation on Android 11+).
                if (!connected) {
                    val discovered = discoverMdnsEndpoint(appContext, AdbMdns.SERVICE_TYPE_TLS_CONNECT, timeoutMillis)
                    if (discovered != null) {
                        val host = discovered.first.hostAddress ?: "127.0.0.1"
                        val port = discovered.second
                        if (tryDirectConnect(manager, host, port)) {
                            connected = true
                            resolvedHost = host
                            resolvedPort = port
                            endpointLabel = "$host:$port"
                        } else if (host != "127.0.0.1" && tryDirectConnect(manager, "127.0.0.1", port)) {
                            connected = true
                            resolvedHost = "127.0.0.1"
                            resolvedPort = port
                            endpointLabel = "127.0.0.1:$port"
                        }
                    }
                }
                // 3) Final fallback: libadb built-in autoConnect.
                if (!connected) {
                    connected = withContext(Dispatchers.IO) {
                        runInterruptible {
                            runCatching {
                                manager.disconnectQuietly()
                                manager.autoConnect(appContext, timeoutMillis)
                            }.getOrElse { failure ->
                                if (failure is AdbPairingRequiredException) throw failure
                                false
                            }
                        }
                    }
                    if (connected) {
                        endpointLabel = saved?.let { "${it.first}:${it.second}" } ?: "自动发现"
                    }
                }
            }

            if (!connected) {
                val msg = "未连上无线调试：请确认已连接 Wi-Fi 且「开发者选项 → 无线调试」已开启"
                _status.value = _status.value.copy(
                    state = if (isPaired(appContext)) WirelessAdbState.DISCONNECTED else WirelessAdbState.ERROR,
                    lastMessage = msg,
                )
                PowerMonitorService.refreshNotification(appContext)
                return Result.failure(IllegalStateException(msg))
            }
            if (resolvedHost != null && resolvedPort != null) {
                saveEndpoint(appContext, resolvedHost, resolvedPort)
            } else {
                prefs(appContext).edit().putBoolean(KEY_PAIRED, true).apply()
            }
            val uidHint = runCatching { execShellLocked(manager, "id", 4_000L) }.getOrNull()
                ?.lineSequence()?.firstOrNull()?.take(80)
            _status.value = _status.value.copy(
                state = WirelessAdbState.CONNECTED,
                paired = true,
                endpoint = endpointLabel,
                lastVerifiedUid = uidHint ?: _status.value.lastVerifiedUid,
                lastMessage = if (uidHint != null) "已连接（$uidHint）" else "已连接无线调试",
            )
            PowerMonitorService.refreshNotification(appContext)
            Result.success(_status.value.lastMessage ?: "已连接无线调试")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AdbPairingRequiredException) {
            prefs(appContext).edit().putBoolean(KEY_PAIRED, false).apply()
            val msg = "配对凭据已失效或未配对，请重新通过配对码完成配对"
            _status.value = _status.value.copy(
                state = WirelessAdbState.UNPAIRED,
                paired = false,
                lastVerifiedUid = null,
                lastMessage = msg,
            )
            PowerMonitorService.refreshNotification(appContext)
            Result.failure(IllegalStateException(msg))
        } catch (failure: Exception) {
            val detail = failure.message?.take(120)?.ifBlank { failure.javaClass.simpleName } ?: "连接失败"
            val msg = "无线调试连接失败：$detail"
            _status.value = _status.value.copy(
                state = WirelessAdbState.ERROR,
                lastMessage = msg,
            )
            PowerMonitorService.refreshNotification(appContext)
            Result.failure(IllegalStateException(msg))
        }
    }

    private suspend fun runShellWithReconnectLocked(
        appContext: Context,
        command: String,
        timeoutMillis: Long,
        requireResultMarker: Boolean = false,
    ): Result<String> {
        val firstConnect = connectLocked(appContext, null, null, 6_000L, forceReconnect = false)
        if (firstConnect.isFailure) return firstConnect

        var lastError: Throwable? = null
        for (attempt in 1..2) {
            val manager = withContext(Dispatchers.IO) { ensureManager(appContext) }
            try {
                val rawOutput = execShellLocked(manager, command, timeoutMillis).trim()
                val hasMarker = rawOutput.contains(RC_MARKER_PREFIX) || rawOutput.contains(ALIVE_MARKER_PREFIX)
                if (requireResultMarker && !hasMarker) {
                    // Empty / truncated stream likely indicates a stale TLS socket rather than command success.
                    if (attempt == 1 && rawOutput.isEmpty()) {
                        manager.disconnectQuietly()
                        val reconnect = connectLocked(appContext, null, null, 6_000L, forceReconnect = true)
                        if (reconnect.isFailure) return reconnect
                        continue
                    }
                    return Result.failure(IllegalStateException(rawOutput.ifBlank { "命令未返回执行状态" }.take(160)))
                }
                _status.value = _status.value.copy(state = WirelessAdbState.CONNECTED, paired = true)
                return Result.success(rawOutput)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastError = failure
                manager.disconnectQuietly()
                if (attempt == 1) {
                    val reconnect = connectLocked(appContext, null, null, 6_000L, forceReconnect = true)
                    if (reconnect.isFailure) return reconnect
                    continue
                }
            }
        }
        val msg = "无线调试通道已断开：${lastError?.message?.take(120) ?: "请确认无线调试保持开启"}"
        _status.value = _status.value.copy(
            state = if (isPaired(appContext)) WirelessAdbState.DISCONNECTED else WirelessAdbState.ERROR,
            lastMessage = msg,
        )
        PowerMonitorService.refreshNotification(appContext)
        return Result.failure(IllegalStateException(msg))
    }

    suspend fun verifyIdentity(context: Context): Result<String> = mutex.withLock {
        val appContext = context.applicationContext
        val result = runShellWithReconnectLocked(appContext, "id", 5_000L, requireResultMarker = false)
        if (result.isSuccess) {
            val output = result.getOrDefault("").trim()
            _status.value = _status.value.copy(
                state = WirelessAdbState.CONNECTED,
                lastVerifiedUid = output.take(80),
                lastMessage = "权限测试成功：$output",
            )
            PowerMonitorService.refreshNotification(appContext)
            Result.success(output)
        } else {
            val msg = "权限测试失败：${result.exceptionOrNull()?.message ?: "无法打开 shell 通道"}"
            _status.value = _status.value.copy(state = WirelessAdbState.ERROR, lastMessage = msg)
            PowerMonitorService.refreshNotification(appContext)
            Result.failure(IllegalStateException(msg))
        }
    }

    suspend fun execShell(
        context: Context,
        command: String,
        timeoutMillis: Long = 8_000L,
    ): Result<String> = mutex.withLock {
        val trimmed = command.trim().trimEnd(';').trim()
        val wrapped = "$trimmed 2>&1; echo $RC_MARKER_PREFIX${'$'}?"
        val result = runShellWithReconnectLocked(context.applicationContext, wrapped, timeoutMillis, requireResultMarker = true)
        if (result.isFailure) return@withLock result
        val raw = result.getOrDefault("")
        val rcMatch = rcMarkerRegex.findAll(raw).lastOrNull()
        val exitCode = rcMatch?.groupValues?.get(1)?.toIntOrNull()
        val output = raw.replace(rcMarkerRegex, "").trim()
        if (exitCode != null && exitCode != 0) {
            val detail = output.ifBlank { "退出码 $exitCode" }.take(160)
            return@withLock Result.failure(IllegalStateException(detail))
        }
        val errorMarker = listOf("SecurityException", "Permission denied", "Error:", "Exception:", "Unknown command", "inaccessible or not found")
            .firstOrNull { output.contains(it, ignoreCase = true) }
        if (errorMarker != null) {
            Result.failure(IllegalStateException(output.take(160)))
        } else {
            Result.success(output)
        }
    }

    suspend fun forceStop(context: Context, packageName: String): Result<String> = mutex.withLock {
        val appContext = context.applicationContext
        if (!safePackageRegex.matches(packageName)) {
            return@withLock Result.failure(IllegalArgumentException("应用包名格式不安全"))
        }
        if (packageName == appContext.packageName) {
            return@withLock Result.failure(IllegalArgumentException("不能强杀默行自身"))
        }
        val command = buildString {
            append("out=$(am force-stop ").append(packageName).append(" 2>&1); ")
            append("rc=${'$'}?; ")
            append("if [ -n \"${'$'}out\" ]; then printf '%s\\n' \"${'$'}out\"; fi; ")
            append("if [ ${'$'}rc -ne 0 ]; then echo $RC_MARKER_PREFIX${'$'}rc; else ")
            append("rem=$(pidof ").append(packageName).append(" 2>/dev/null); ")
            append("if [ -n \"${'$'}rem\" ]; then sleep 0.3; rem=$(pidof ").append(packageName).append(" 2>/dev/null); fi; ")
            append("if [ -n \"${'$'}rem\" ]; then am force-stop --user all ").append(packageName).append(" >/dev/null 2>&1; sleep 0.3; rem=$(pidof ").append(packageName).append(" 2>/dev/null); fi; ")
            append("if [ -n \"${'$'}rem\" ]; then echo $ALIVE_MARKER_PREFIX${'$'}rem; else echo ${RC_MARKER_PREFIX}0; fi; ")
            append("fi")
        }
        val result = runShellWithReconnectLocked(
            appContext = appContext,
            command = command,
            timeoutMillis = 10_000L,
            requireResultMarker = true,
        )
        if (result.isFailure) {
            return@withLock Result.failure(IllegalStateException("无线调试强停失败：${result.exceptionOrNull()?.message ?: "通道异常"}"))
        }
        val raw = result.getOrDefault("")
        val aliveMatch = aliveMarkerRegex.findAll(raw).lastOrNull()
        val rcMatch = rcMarkerRegex.findAll(raw).lastOrNull()
        val cleaned = raw
            .replace(rcMarkerRegex, "")
            .replace(aliveMarkerRegex, "")
            .trim()
        if (aliveMatch != null) {
            val pids = aliveMatch.groupValues[1].trim()
            return@withLock Result.failure(
                IllegalStateException("已执行 am force-stop，但目标进程仍在运行（PID: $pids），可能为系统受保护/常驻应用或被立即拉起"),
            )
        }
        val exitCode = rcMatch?.groupValues?.get(1)?.toIntOrNull()
        if (exitCode != null && exitCode != 0) {
            val detail = cleaned.ifBlank { "退出码 $exitCode" }.take(160)
            return@withLock Result.failure(IllegalStateException("am force-stop 执行失败：$detail"))
        }
        val errorMarker = listOf("SecurityException", "Permission denied", "Unknown package", "Error:", "Exception:", "inaccessible or not found")
            .firstOrNull { cleaned.contains(it, ignoreCase = true) }
        if (errorMarker != null) {
            Result.failure(IllegalStateException("am force-stop 执行异常：${cleaned.take(160)}"))
        } else {
            Result.success(cleaned)
        }
    }

    private suspend fun execShellLocked(
        manager: AutoFlowAdbConnectionManager,
        command: String,
        timeoutMillis: Long,
    ): String {
        val output = withTimeoutOrNull(timeoutMillis) {
            withContext(Dispatchers.IO) {
                runInterruptible {
                    // Use raw "shell:<cmd>" instead of openStream(LocalServices.SHELL, cmd):
                    // libadb wraps any vararg containing spaces in double quotes, breaking shell commands.
                    val stream = manager.openStream("shell:$command")
                    try {
                        val buffer = ByteArray(4096)
                        val collector = ByteArrayOutputStream()
                        val input = stream.openInputStream()
                        while (true) {
                            val count = try {
                                input.read(buffer)
                            } catch (e: IOException) {
                                // libadb-android AdbStream.read() throws IOException("Stream closed.") on normal CLSE EOF
                                // once the read queue drains, instead of returning -1.
                                val normalStreamClose = e.message?.contains("Stream closed", ignoreCase = true) == true
                                val connectionAlive = runCatching { manager.isConnected }.getOrDefault(false)
                                if (normalStreamClose && (collector.size() > 0 || connectionAlive)) {
                                    break
                                }
                                throw e
                            }
                            if (count < 0) break
                            if (collector.size() < MAX_SHELL_OUTPUT_BYTES) {
                                val remaining = MAX_SHELL_OUTPUT_BYTES - collector.size()
                                collector.write(buffer, 0, minOf(count, remaining))
                            }
                        }
                        collector.toString(Charsets.UTF_8.name())
                    } finally {
                        runCatching { stream.close() }
                    }
                }
            }
        } ?: error("执行 ADB 命令超时（${timeoutMillis / 1000}s）")
        return output
    }

    suspend fun disconnect(context: Context) = mutex.withLock {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            runCatching { connectionManager?.disconnect() }
        }
        val paired = isPaired(appContext)
        _status.value = _status.value.copy(
            state = if (paired) WirelessAdbState.DISCONNECTED else WirelessAdbState.UNPAIRED,
            lastMessage = "已断开无线调试连接",
        )
        PowerMonitorService.refreshNotification(appContext)
    }

    suspend fun resetPairing(context: Context) = mutex.withLock {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            runCatching { connectionManager?.close() }
            connectionManager = null
            val dir = keyDir(appContext)
            runCatching { File(dir, PRIVATE_KEY_FILE).delete() }
            runCatching { File(dir, CERT_FILE).delete() }
            val legacyDir = legacyKeyDir(appContext)
            runCatching { File(legacyDir, PRIVATE_KEY_FILE).delete() }
            runCatching { File(legacyDir, CERT_FILE).delete() }
            runCatching { legacyDir.delete() }
        }
        prefs(appContext).edit().clear().apply()
        _status.value = WirelessAdbSnapshot(
            state = WirelessAdbState.UNPAIRED,
            paired = false,
            endpoint = null,
            lastMessage = "已重置配对凭据，可重新配对",
            lastVerifiedUid = null,
        )
        PowerMonitorService.refreshNotification(appContext)
    }

    private fun AutoFlowAdbConnectionManager.disconnectQuietly() {
        runCatching { disconnect() }
    }
}

private class AutoFlowAdbConnectionManager(
    private val privateKey: PrivateKey,
    private val cert: Certificate,
) : AbsAdbConnectionManager() {
    init {
        api = Build.VERSION.SDK_INT
        setHostAddress("127.0.0.1")
        setTimeout(10, TimeUnit.SECONDS)
        isThrowOnUnauthorised = true
    }

    override fun getPrivateKey(): PrivateKey = privateKey
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "AutoFlow"
}
