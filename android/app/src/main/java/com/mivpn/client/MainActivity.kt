package com.mivpn.client

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {
    companion object {
        private const val PREFS = "mivpn_private_settings"
        private const val KEY_DEVICE_CODE = "device_code"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_TELEGRAM_URL = "telegram_url"
        private const val KEY_DEMO_HOST = "demo_server_host"
        private const val KEY_DEMO_PORT = "demo_server_port"
        private const val REQUEST_VPN_PERMISSION = 4101
        private const val REQUEST_NOTIFICATION_PERMISSION = 4102
        private const val COLOR_BG = 0xFF101820.toInt()
        private const val COLOR_PANEL = 0xFF1A2833.toInt()
        private const val COLOR_TEXT = 0xFFF2F7FA.toInt()
        private const val COLOR_MUTED = 0xFFAAC0CA.toInt()
        private const val COLOR_ACCENT = 0xFF58D6C7.toInt()
    }

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private lateinit var codeInput: EditText
    private lateinit var statusText: TextView
    private lateinit var phoneText: TextView
    private lateinit var planText: TextView
    private lateinit var remainingText: TextView
    private lateinit var connectButton: Button
    private lateinit var demoButton: Button
    private lateinit var demoStatusText: TextView
    private lateinit var botButton: Button
    private var baseUrl = BuildConfig.DEFAULT_BASE_URL
    private var telegramBotUrl = BuildConfig.TELEGRAM_BOT_URL
    private var connected = false
    private var checkingConnection = false
    private var checkingDemo = false
    private var demoHost = ""
    private var demoPort = 9443
    private var pendingBaseUrl = ""
    private var pendingDeviceCode = ""

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != VpnEvents.ACTION_STATE) return
            connected = intent.getBooleanExtra(VpnEvents.EXTRA_CONNECTED, false)
            checkingConnection = false
            updateControls()
            val message = intent.getStringExtra(VpnEvents.EXTRA_MESSAGE).orEmpty()
            statusText.text = message.ifBlank { if (connected) "Conectado" else "Desconectado" }
            if (!connected && message.isNotBlank()) {
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        baseUrl = prefs.getString(KEY_BASE_URL, BuildConfig.DEFAULT_BASE_URL) ?: BuildConfig.DEFAULT_BASE_URL
        telegramBotUrl = prefs.getString(KEY_TELEGRAM_URL, BuildConfig.TELEGRAM_BOT_URL)
            ?: BuildConfig.TELEGRAM_BOT_URL
        demoHost = prefs.getString(KEY_DEMO_HOST, "").orEmpty()
        demoPort = prefs.getInt(KEY_DEMO_PORT, 9443)
        buildScreen()
        val savedCode = prefs.getString(KEY_DEVICE_CODE, "").orEmpty()
        codeInput.setText(savedCode)
        updateControls()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(VpnEvents.ACTION_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
    }

    override fun onStop() {
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: IllegalArgumentException) {
            // El receptor puede haberse retirado al cerrar la actividad.
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (::codeInput.isInitialized && codeInput.text.toString().isNotBlank()) refreshStatus()
    }

    private fun buildScreen() {
        window.statusBarColor = COLOR_BG
        window.navigationBarColor = COLOR_BG
        val scroll = ScrollView(this).apply { setBackgroundColor(COLOR_BG) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(24))
        }
        scroll.addView(content)

        val brand = label("MiVPN", 32f, COLOR_TEXT, true).apply { gravity = Gravity.CENTER_HORIZONTAL }
        content.addView(brand, matchWrap())
        content.addView(label("Conexión segura, estado transparente", 14f, COLOR_MUTED).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }, matchWrap())
        content.addView(space(22))

        val statusCard = card()
        statusText = label("Desconectado", 20f, COLOR_ACCENT, true)
        statusCard.addView(label("ESTADO DE LA VPN", 11f, COLOR_MUTED, true))
        statusCard.addView(statusText, marginParams(top = 7))
        content.addView(statusCard, matchWrap())
        content.addView(space(16))

        val accountCard = card()
        accountCard.addView(label("Tu cuenta", 18f, COLOR_TEXT, true))
        accountCard.addView(label("Código de dispositivo", 13f, COLOR_MUTED), marginParams(top = 14))
        codeInput = EditText(this).apply {
            hint = "tg-TELEGRAM_USER_ID"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setTextColor(COLOR_TEXT)
            setHintTextColor(COLOR_MUTED)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(COLOR_BG)
        }
        accountCard.addView(codeInput, marginParams(top = 5))
        phoneText = label("Teléfono vinculado: —", 14f, COLOR_MUTED)
        planText = label("Plan: —", 14f, COLOR_MUTED)
        remainingText = label("Tiempo restante: —", 14f, COLOR_MUTED)
        accountCard.addView(phoneText, marginParams(top = 12))
        accountCard.addView(planText, marginParams(top = 7))
        accountCard.addView(remainingText, marginParams(top = 7))
        content.addView(accountCard, matchWrap())
        content.addView(space(18))

        connectButton = Button(this).apply {
            textSize = 16f
            setTextColor(COLOR_BG)
            setBackgroundColor(COLOR_ACCENT)
            setOnClickListener { onConnectButtonPressed() }
        }
        content.addView(connectButton, matchWrap())
        demoButton = Button(this).apply {
            text = "Probar servidor demo (HELLO / ECHO)"
            setTextColor(COLOR_TEXT)
            setBackgroundColor(COLOR_PANEL)
            setOnClickListener { onDemoTestPressed() }
        }
        content.addView(demoButton, marginParams(top = 10))
        demoStatusText = label("Prueba del servidor demo: sin ejecutar", 12f, COLOR_MUTED)
        content.addView(demoStatusText, marginParams(top = 6))
        botButton = Button(this).apply {
            text = "Comprar o renovar en Telegram"
            setTextColor(COLOR_TEXT)
            setBackgroundColor(COLOR_PANEL)
            setOnClickListener { openTelegramBot() }
        }
        content.addView(botButton, marginParams(top = 10))
        val settingsButton = Button(this).apply {
            text = "Ajustes del servidor"
            setTextColor(COLOR_MUTED)
            setBackgroundColor(COLOR_PANEL)
            setOnClickListener { showSettingsDialog() }
        }
        content.addView(settingsButton, marginParams(top = 8))
        content.addView(space(14))
        content.addView(label(
            "El cliente valida tu plan con el servidor. El core nativo del túnel aún no está incluido; esta versión no establece tráfico VPN real.",
            12f,
            COLOR_MUTED,
        ))
        setContentView(scroll)
    }

    private fun onConnectButtonPressed() {
        if (connected || checkingConnection) {
            if (connected) stopVpnService() else statusText.text = "Verificando…"
            return
        }
        val deviceCode = codeInput.text.toString().trim()
        if (deviceCode.isBlank()) {
            statusText.text = "Ingresa el código de dispositivo"
            codeInput.requestFocus()
            return
        }
        prefs.edit().putString(KEY_DEVICE_CODE, deviceCode).apply()
        checkingConnection = true
        updateControls()
        statusText.text = "Verificando…"
        executor.execute {
            try {
                val status = ApiClient.fetchLinkStatus(baseUrl, deviceCode)
                runOnUiThread {
                    renderStatus(status)
                    if (!status.linked || !status.active || status.remainingSec <= 0L) {
                        checkingConnection = false
                        updateControls()
                        statusText.text = if (!status.linked) "Dispositivo no vinculado" else "Sin plan activo"
                        return@runOnUiThread
                    }
                    pendingBaseUrl = baseUrl
                    pendingDeviceCode = deviceCode
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        requestPermissions(
                            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                            REQUEST_NOTIFICATION_PERMISSION,
                        )
                    } else {
                        continueToVpnPermission()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    checkingConnection = false
                    updateControls()
                    statusText.text = "Error de red o API"
                    Toast.makeText(this, e.message ?: "No se pudo validar el plan.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATION_PERMISSION) {
            // La sesión puede continuar si el usuario deniega notificaciones; el sistema aún
            // administra el foreground service, aunque la notificación pueda quedar limitada.
            continueToVpnPermission()
        }
    }

    private fun continueToVpnPermission() {
        val permissionIntent = VpnService.prepare(this)
        if (permissionIntent != null) {
            startActivityForResult(permissionIntent, REQUEST_VPN_PERMISSION)
        } else {
            launchVpnService()
        }
    }

    @Deprecated("Se conserva compatibilidad con minSdk 23 sin añadir dependencias AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_VPN_PERMISSION) return
        if (resultCode == RESULT_OK) {
            launchVpnService()
        } else {
            checkingConnection = false
            updateControls()
            statusText.text = "Permiso VPN denegado"
        }
    }

    private fun launchVpnService() {
        val intent = Intent(this, MiVpnService::class.java)
            .setAction(MiVpnService.ACTION_START)
            .putExtra(MiVpnService.EXTRA_BASE_URL, pendingBaseUrl)
            .putExtra(MiVpnService.EXTRA_DEVICE_CODE, pendingDeviceCode)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            statusText.text = "Verificando core del túnel…"
        } catch (e: Exception) {
            checkingConnection = false
            updateControls()
            statusText.text = "No se pudo iniciar el servicio VPN"
            Toast.makeText(this, e.message ?: "Error al iniciar VPN", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopVpnService() {
        checkingConnection = false
        val intent = Intent(this, MiVpnService::class.java).setAction(MiVpnService.ACTION_STOP)
        try {
            startService(intent)
        } catch (_: Exception) {
            stopService(Intent(this, MiVpnService::class.java))
        }
        connected = false
        updateControls()
        statusText.text = "Desconectado"
    }

    private fun refreshStatus() {
        val deviceCode = codeInput.text.toString().trim()
        if (deviceCode.isBlank()) return
        executor.execute {
            try {
                val status = ApiClient.fetchLinkStatus(baseUrl, deviceCode)
                runOnUiThread { renderStatus(status) }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!connected && !checkingConnection) statusText.text = "Error de red"
                }
            }
        }
    }

    private fun renderStatus(status: LinkStatus) {
        phoneText.text = "Teléfono vinculado: ${status.phone.ifBlank { "—" }}"
        planText.text = "Plan: ${status.plan.ifBlank { "—" }}"
        remainingText.text = "Tiempo restante: ${formatDuration(status.remainingSec)}"
        if (!connected && !checkingConnection) {
            statusText.text = when {
                !status.linked -> "Dispositivo no vinculado"
                !status.active || status.remainingSec <= 0L -> "Sin plan activo"
                else -> "Plan activo · desconectado"
            }
        }
    }

    private fun showSettingsDialog() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val serverHostInput = EditText(this).apply {
            hint = "IP o dominio del servidor demo"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(demoHost)
        }
        val serverPortInput = EditText(this).apply {
            hint = "9443"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(demoPort.toString())
        }
        val secretInput = EditText(this).apply {
            hint = if (DemoSecretStore.hasSecret(this@MainActivity)) "Guardado; vacío conserva el actual" else "VPN_SECRET del servidor demo"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val clearSecretCheck = CheckBox(this).apply {
            text = "Borrar secreto guardado"
            setTextColor(COLOR_MUTED)
        }
        val baseInput = EditText(this).apply {
            hint = "https://api.tu-dominio.example"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(baseUrl)
        }
        val botInput = EditText(this).apply {
            hint = "https://t.me/tu_bot"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(telegramBotUrl)
        }
        form.addView(label("BASE_URL (HTTPS en producción)", 13f, COLOR_MUTED))
        form.addView(baseInput, marginParams(top = 4))
        form.addView(label("Enlace del bot de Telegram", 13f, COLOR_MUTED), marginParams(top = 12))
        form.addView(botInput, marginParams(top = 4))
        form.addView(label("Host del servidor MVPN de prueba", 13f, COLOR_MUTED), marginParams(top = 12))
        form.addView(serverHostInput, marginParams(top = 4))
        form.addView(label("Puerto TCP del servidor", 13f, COLOR_MUTED), marginParams(top = 8))
        form.addView(serverPortInput, marginParams(top = 4))
        form.addView(label("VPN_SECRET (solo demo; cifrado localmente)", 13f, COLOR_MUTED), marginParams(top = 8))
        form.addView(secretInput, marginParams(top = 4))
        form.addView(clearSecretCheck, marginParams(top = 2))
        form.addView(label("El protocolo demo valida HELLO/ECHO; no enruta tráfico IP.", 12f, COLOR_MUTED), marginParams(top = 4))
        AlertDialog.Builder(this)
            .setTitle("Ajustes")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar", null)
            .create()
            .also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        try {
                            val normalized = ApiClient.normalizeBaseUrl(baseInput.text.toString())
                            val botUri = Uri.parse(botInput.text.toString().trim())
                            require(botUri.scheme == "https" && !botUri.host.isNullOrBlank()) {
                                "El enlace de Telegram debe ser una URL HTTPS válida."
                            }
                            val newHost = serverHostInput.text.toString().trim()
                            val newPort = serverPortInput.text.toString().trim().toIntOrNull()
                                ?: throw IllegalArgumentException("El puerto del servidor no es válido.")
                            require(newPort in 1..65535) { "El puerto debe estar entre 1 y 65535." }
                            baseUrl = normalized
                            telegramBotUrl = botUri.toString()
                            demoHost = newHost
                            demoPort = newPort
                            if (clearSecretCheck.isChecked) {
                                DemoSecretStore.clear(this)
                            } else if (secretInput.text.toString().isNotEmpty()) {
                                DemoSecretStore.save(this, secretInput.text.toString())
                            }
                            prefs.edit()
                                .putString(KEY_BASE_URL, baseUrl)
                                .putString(KEY_TELEGRAM_URL, telegramBotUrl)
                                .putString(KEY_DEMO_HOST, demoHost)
                                .putInt(KEY_DEMO_PORT, demoPort)
                                .apply()
                            dialog.dismiss()
                            Toast.makeText(this, "Ajustes guardados", Toast.LENGTH_SHORT).show()
                            refreshStatus()
                        } catch (e: Exception) {
                            Toast.makeText(this, e.message ?: "Ajustes inválidos", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                dialog.show()
            }
    }

    private fun openTelegramBot() {
        try {
            val uri = Uri.parse(telegramBotUrl)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank())
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            Toast.makeText(this, "Configura el enlace HTTPS del bot en Ajustes.", Toast.LENGTH_LONG).show()
        }
    }

    private fun onDemoTestPressed() {
        val deviceCode = codeInput.text.toString().trim()
        if (deviceCode.isBlank()) {
            demoStatusText.text = "Ingresa primero el código de dispositivo."
            return
        }
        if (demoHost.isBlank()) {
            demoStatusText.text = "Configura el host del servidor demo en Ajustes."
            return
        }
        prefs.edit().putString(KEY_DEVICE_CODE, deviceCode).apply()
        checkingDemo = true
        updateControls()
        demoStatusText.text = "Validando plan y probando HELLO/ECHO…"
        executor.execute {
            try {
                val linkStatus = ApiClient.fetchLinkStatus(baseUrl, deviceCode)
                if (!linkStatus.linked || !linkStatus.active || linkStatus.remainingSec <= 0L) {
                    throw IllegalStateException("El dispositivo no tiene un plan activo para esta prueba.")
                }
                val secret = DemoSecretStore.load(this)
                    ?: throw IllegalStateException("Falta guardar VPN_SECRET en Ajustes.")
                val result = MvpnDemoProtocol.probe(demoHost, demoPort, secret, deviceCode)
                runOnUiThread {
                    checkingDemo = false
                    updateControls()
                    demoStatusText.text = "Prueba OK: ${result.handshake} + ${result.echo}. No enruta IP."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    checkingDemo = false
                    updateControls()
                    demoStatusText.text = "Prueba fallida: ${e.message ?: "error de servidor"}"
                }
            }
        }
    }

    private fun updateControls() {
        if (!::connectButton.isInitialized) return
        connectButton.text = when {
            checkingConnection -> "Verificando…"
            connected -> "Desconectar"
            else -> "Conectar"
        }
        val busy = checkingConnection || checkingDemo
        connectButton.isEnabled = !busy
        demoButton.isEnabled = !busy
        botButton.isEnabled = !busy
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0 días, 0 horas, 0 minutos"
        val days = seconds / 86_400
        val hours = (seconds % 86_400) / 3_600
        val minutes = (seconds % 3_600) / 60
        return "$days días, $hours horas, $minutes minutos"
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(16), dp(17), dp(16))
        setBackgroundColor(COLOR_PANEL)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun space(heightDp: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(heightDp)) }
    private fun matchWrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    private fun marginParams(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
