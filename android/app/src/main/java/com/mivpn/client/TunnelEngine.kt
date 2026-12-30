package com.mivpn.client

/**
 * Adaptador desacoplado para el core real del túnel.
 * El descriptor TUN pertenece al servicio Android y debe ser consumido por el core nativo.
 */
interface TunnelEngine {
    fun start(tunFd: Int, serverHost: String, serverPort: Int, deviceCode: String): Boolean
    fun stop()
    fun isRunning(): Boolean
}

/**
 * Implementación inicial deliberadamente no funcional: evita declarar la VPN conectada
 * mientras falten las bibliotecas nativas (.so) y el protocolo de producción.
 * Sustituir esta clase por el puente JNI del core aprobado para armeabi-v7a y arm64-v8a.
 */
class StubTunnelEngine : TunnelEngine {
    override fun start(tunFd: Int, serverHost: String, serverPort: Int, deviceCode: String): Boolean = false
    override fun stop() = Unit
    override fun isRunning(): Boolean = false
}
