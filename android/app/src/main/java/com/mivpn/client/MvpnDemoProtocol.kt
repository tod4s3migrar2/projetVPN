package com.mivpn.client

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Cliente de diagnóstico compatible con server/vpn_core.py. No es un motor de tráfico IP. */
object MvpnDemoProtocol {
    private val MAGIC = byteArrayOf('M'.code.toByte(), 'V'.code.toByte(), 'P'.code.toByte(), 'N'.code.toByte())
    private const val HEADER_SIZE = 17
    private const val TAG_SIZE = 16
    private const val MAX_FRAME_SIZE = 1024 * 1024
    private const val SOCKET_TIMEOUT_MS = 8_000

    data class ProbeResult(val handshake: String, val echo: String)

    @Throws(IOException::class)
    fun probe(host: String, port: Int, secret: String, deviceCode: String): ProbeResult {
        val normalizedHost = host.trim()
        require(normalizedHost.isNotEmpty()) { "Configura el host del servidor demo." }
        require(port in 1..65535) { "El puerto del servidor debe estar entre 1 y 65535." }
        require(secret.isNotEmpty()) { "Configura el secreto de prueba en Ajustes." }
        require(deviceCode.matches(Regex("[A-Za-z0-9_-]{3,128}"))) {
            "El device_code no tiene un formato válido."
        }
        val key = secret.toByteArray(StandardCharsets.UTF_8)
        require(key.size <= 1024) { "El secreto de prueba es demasiado largo." }

        Socket().use { socket ->
            socket.connect(InetSocketAddress(normalizedHost, port), SOCKET_TIMEOUT_MS)
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())

            writeFrame(output, key, 1, "HELLO:$deviceCode".toByteArray(StandardCharsets.UTF_8))
            val hello = readFrame(input, key)
            val handshake = String(hello.payload, StandardCharsets.UTF_8)
            if (handshake != "OK:$deviceCode") {
                throw IOException("El servidor demo respondió con un saludo inesperado.")
            }

            val testPayload = "mivpn-probe".toByteArray(StandardCharsets.UTF_8)
            writeFrame(output, key, hello.seq + 1, testPayload)
            val echo = readFrame(input, key)
            val echoText = String(echo.payload, StandardCharsets.UTF_8)
            if (echoText != "ECHO:${String(testPayload, StandardCharsets.UTF_8)}") {
                throw IOException("El servidor respondió al handshake, pero no devolvió el eco esperado.")
            }
            return ProbeResult(handshake = handshake, echo = echoText)
        }
    }

    private data class Frame(val seq: Int, val payload: ByteArray)

    private fun writeFrame(output: DataOutputStream, secret: ByteArray, seq: Int, payload: ByteArray) {
        val timestamp = (System.currentTimeMillis() / 1000L) and 0xFFFF_FFFFL
        val nonce = ByteBuffer.allocate(12).putInt(seq).putLong(timestamp).array()
        val header = ByteArrayOutputStream(HEADER_SIZE).use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.write(MAGIC)
                data.writeByte(1)
                data.writeInt(seq)
                data.writeLong(timestamp)
            }
            bytes.toByteArray()
        }
        val encrypted = xor(payload, deriveStream(secret, nonce, payload.size))
        val tag = hmac(secret, header + encrypted).copyOf(TAG_SIZE)
        val frame = header + encrypted + tag
        output.writeInt(frame.size)
        output.write(frame)
        output.flush()
    }

    private fun readFrame(input: DataInputStream, secret: ByteArray): Frame {
        val length = input.readInt()
        if (length < HEADER_SIZE + TAG_SIZE || length > MAX_FRAME_SIZE) {
            throw IOException("Longitud de frame inválida en el servidor demo.")
        }
        val frame = ByteArray(length)
        input.readFully(frame)
        val data = DataInputStream(ByteArrayInputStream(frame))
        val magic = ByteArray(4)
        data.readFully(magic)
        if (!magic.contentEquals(MAGIC)) throw IOException("La cabecera MVPN del servidor no es válida.")
        data.readUnsignedByte() // flags
        val seq = data.readInt()
        val timestamp = data.readLong()
        val header = frame.copyOfRange(0, HEADER_SIZE)
        val cipherEnd = frame.size - TAG_SIZE
        val encrypted = frame.copyOfRange(HEADER_SIZE, cipherEnd)
        val receivedTag = frame.copyOfRange(cipherEnd, frame.size)
        val expectedTag = hmac(secret, header + encrypted).copyOf(TAG_SIZE)
        if (!MessageDigest.isEqual(receivedTag, expectedTag)) {
            throw IOException("La verificación HMAC del servidor demo falló.")
        }
        val nonce = ByteBuffer.allocate(12).putInt(seq).putLong(timestamp).array()
        return Frame(seq, xor(encrypted, deriveStream(secret, nonce, encrypted.size)))
    }

    private fun deriveStream(secret: ByteArray, nonce: ByteArray, length: Int): ByteArray {
        val output = ByteArrayOutputStream(length)
        var counter = 0
        while (output.size() < length) {
            val counterBytes = ByteBuffer.allocate(4).putInt(counter).array()
            output.write(hmac(secret, nonce + counterBytes))
            counter++
        }
        return output.toByteArray().copyOf(length)
    }

    private fun hmac(secret: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun xor(left: ByteArray, right: ByteArray): ByteArray =
        ByteArray(left.size) { index -> (left[index].toInt() xor right[index].toInt()).toByte() }
}
