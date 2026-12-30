package com.mivpn.client

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class MiVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.mivpn.client.action.START_VPN"
        const val ACTION_STOP = "com.mivpn.client.action.STOP_VPN"
        const val EXTRA_BASE_URL = "base_url"
        const val EXTRA_DEVICE_CODE = "device_code"
        private const val NOTIFICATION_ID = 2401
        private const val CHANNEL_ID = "mivpn_vpn_status"
        private const val REVALIDATE_SECONDS = 90L
        private const val TAG = "MiVpnService"
    }

    private val worker = Executors.newSingleThreadScheduledExecutor()
    private var revalidationTask: ScheduledFuture<*>? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var engine: TunnelEngine = StubTunnelEngine()
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallbackRegistered = false
    @Volatile private var stopped = false
    private var baseUrl = ""
    private var deviceCode = ""

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            try {
                setUnderlyingNetworks(arrayOf(network))
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo actualizar la red subyacente", e)
            }
        }

        override fun onLost(network: Network) {
            try {
                setUnderlyingNetworks(null)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo limpiar la red subyacente", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel("VPN desconectada")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        baseUrl = intent.getStringExtra(EXTRA_BASE_URL).orEmpty()
        deviceCode = intent.getStringExtra(EXTRA_DEVICE_CODE).orEmpty()
        stopped = false
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Verificando suscripción…"))
        registerNetworkCallback()
        worker.execute { verifyAndStartTunnel() }
        return START_NOT_STICKY
    }

    private fun verifyAndStartTunnel() {
        try {
            val status = ApiClient.fetchLinkStatus(baseUrl, deviceCode)
            if (!status.linked || !status.active || status.remainingSec <= 0L) {
                stopTunnel(if (!status.linked) "Dispositivo no vinculado" else "No hay un plan activo")
                stopSelf()
                return
            }
            if (stopped) return

            val tun = Builder()
                .setSession("MiVPN")
                .setMtu(1400)
                .addAddress("10.8.0.2", 32)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
                .addRoute("0.0.0.0", 0)
                .establish()
                ?: throw IOException("Android no autorizó crear la interfaz VPN.")

            tunInterface = tun
            val started = engine.start(
                tun.fileDescriptor,
                status.vpnHost,
                status.vpnPort,
                deviceCode,
            )
            if (!started || !engine.isRunning()) {
                throw IllegalStateException(
                    "El core nativo de VPN no está integrado; se creó la interfaz TUN, pero no hay túnel activo."
                )
            }

            sendState(true, "Conectado")
            updateNotification("Conectado · sesión activa")
            revalidationTask?.cancel(false)
            revalidationTask = worker.scheduleAtFixedRate(
                { revalidateSubscription() },
                REVALIDATE_SECONDS,
                REVALIDATE_SECONDS,
                TimeUnit.SECONDS,
            )
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo iniciar una sesión VPN", e)
            val message = when (e) {
                is IOException -> "Error de red o API: ${e.message ?: "sin respuesta"}"
                else -> e.message ?: "No se pudo iniciar el túnel."
            }
            stopTunnel(message)
            stopSelf()
        }
    }

    private fun revalidateSubscription() {
        if (stopped) return
        try {
            val status = ApiClient.fetchLinkStatus(baseUrl, deviceCode)
            if (!status.linked || !status.active || status.remainingSec <= 0L) {
                stopTunnel(if (!status.linked) "Vínculo no activo; VPN desconectada" else "Plan vencido o inactivo; VPN desconectada")
                stopSelf()
            } else {
                updateNotification("Conectado · plan ${status.plan.ifBlank { "activo" }}")
            }
        } catch (e: Exception) {
            // Fallo temporal de API: no se corta inmediatamente una sesión posiblemente válida.
            // La próxima comprobación se realiza en 90 s; no se renueva el tiempo local.
            Log.w(TAG, "No se pudo revalidar la suscripción", e)
            updateNotification("Conectado · verificando suscripción")
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        try {
            connectivityManager = getSystemService(ConnectivityManager::class.java)
            val request = NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager?.registerNetworkCallback(request, networkCallback)
            networkCallbackRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo observar cambios de red", e)
        }
    }

    private fun stopTunnel(message: String) {
        if (stopped && tunInterface == null) {
            stopForegroundCompat()
            return
        }
        stopped = true
        revalidationTask?.cancel(false)
        revalidationTask = null
        try {
            engine.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error al detener TunnelEngine", e)
        }
        try {
            tunInterface?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Error al cerrar descriptor TUN", e)
        }
        tunInterface = null
        try {
            setUnderlyingNetworks(null)
        } catch (_: Exception) {
            // El sistema pudo haber revocado la VPN durante el cierre.
        }
        sendState(false, message)
        stopForegroundCompat()
    }

    private fun sendState(connected: Boolean, message: String) {
        sendBroadcast(
            Intent(VpnEvents.ACTION_STATE)
                .setPackage(packageName)
                .putExtra(VpnEvents.EXTRA_CONNECTED, connected)
                .putExtra(VpnEvents.EXTRA_MESSAGE, message),
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0),
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("MiVPN")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        stopTunnel("Permiso VPN revocado; desconectado")
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel("VPN desconectada")
        if (networkCallbackRegistered) {
            try {
                connectivityManager?.unregisterNetworkCallback(networkCallback)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo retirar el observador de red", e)
            }
        }
        worker.shutdownNow()
        super.onDestroy()
    }
}
