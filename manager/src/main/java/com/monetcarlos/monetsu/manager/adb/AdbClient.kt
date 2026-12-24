// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.adb

import android.util.Log
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_CLSE
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_CNXN
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_MAXDATA
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_OKAY
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_OPEN
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_STLS
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_STLS_VERSION
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_VERSION
import com.monetcarlos.monetsu.manager.adb.AdbProtocol.A_WRTE
import com.monetcarlos.monetsu.manager.ktx.logd
import rikka.core.util.BuildUtils
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocket

private const val TAG = "AdbClient"

class AdbClient(private val host: String, private val port: Int, private val key: AdbKey) : Closeable {

    private lateinit var socket: Socket
    private lateinit var plainInputStream: DataInputStream
    private lateinit var plainOutputStream: DataOutputStream

    private var useTls = false
    private var connected = false
    private var nextLocalId = 1

    private lateinit var tlsSocket: SSLSocket
    private lateinit var tlsInputStream: DataInputStream
    private lateinit var tlsOutputStream: DataOutputStream

    private val inputStream get() = if (useTls) tlsInputStream else plainInputStream
    private val outputStream get() = if (useTls) tlsOutputStream else plainOutputStream

    private fun connectSocket() {
        socket = Socket()
        socket.connect(InetSocketAddress(host, port), 6000)
        socket.soTimeout = 8000
        socket.tcpNoDelay = true
        plainInputStream = DataInputStream(socket.getInputStream())
        plainOutputStream = DataOutputStream(socket.getOutputStream())

        write(A_CNXN, A_VERSION, A_MAXDATA, "host::")
    }

    fun connect() {
        connectSocket()
        if (read().command != A_STLS) throw IOException("Wireless debugging requires TLS")
        check(BuildUtils.atLeast29) { "ADB over TLS requires Android 10 or later" }
        write(A_STLS, A_STLS_VERSION, 0)

        val sslContext = key.sslContext
        tlsSocket = sslContext.socketFactory.createSocket(socket, host, port, true) as SSLSocket
        tlsSocket.soTimeout = socket.soTimeout
        tlsSocket.startHandshake()
        Log.d(TAG, "Handshake succeeded.")

        tlsInputStream = DataInputStream(tlsSocket.inputStream)
        tlsOutputStream = DataOutputStream(tlsSocket.outputStream)
        useTls = true

        if (read().command != A_CNXN) throw IOException("Wireless debugging did not acknowledge the connection")
        connected = true
    }

    /** Explicit legacy mode only. Never submit a public key or accept no-auth CNXN. */
    fun connectLegacyAuthenticated() {
        require(host == "127.0.0.1")
        connectSocket()
        val challenge = read()
        if (challenge.command != AdbProtocol.A_AUTH || challenge.arg0 != AdbProtocol.ADB_AUTH_TOKEN ||
            challenge.data_length != 20) throw IOException("ADB RSA authentication required")
        write(AdbProtocol.A_AUTH, AdbProtocol.ADB_AUTH_SIGNATURE, 0, key.sign(challenge.data))
        if (read().command != A_CNXN) throw IOException("Existing ADB key not accepted")
        connected = true
    }

    fun shellCommand(command: String, listener: ((ByteArray) -> Unit)?) {
        openService("shell:$command", listener)
    }

    /** Dedicated adbd transport services, no user-provided shell syntax. */
    fun switchTcpPort(port: Int, listener: (ByteArray) -> Unit) {
        require(port in 1024..65535)
        openService("tcpip:$port", listener)
    }

    fun returnToUsb(listener: (ByteArray) -> Unit) = openService("usb:", listener)

    private fun openService(service: String, listener: ((ByteArray) -> Unit)?) {
        check(connected)
        val localId = nextLocalId++
        write(A_OPEN, localId, 0, service)

        var message = read()
        when (message.command) {
            A_OKAY -> {
                while (true) {
                    message = read()
                    val remoteId = message.arg0
                    if (message.command == A_WRTE) {
                        if (message.data_length > 0) {
                            listener?.invoke(message.data!!)
                        }
                        write(A_OKAY, localId, remoteId)
                    } else if (message.command == A_CLSE) {
                        write(A_CLSE, localId, remoteId)
                        break
                    } else {
                        error("not A_WRTE or A_CLSE")
                    }
                }
            }
            A_CLSE -> {
                val remoteId = message.arg0
                write(A_CLSE, localId, remoteId)
                if (!service.startsWith("shell:")) throw IOException("ADB service rejected")
            }
            else -> {
                error("not A_OKAY or A_CLSE")
            }
        }
    }

    private fun write(command: Int, arg0: Int, arg1: Int, data: ByteArray? = null) = write(AdbMessage(command, arg0, arg1, data))

    private fun write(command: Int, arg0: Int, arg1: Int, data: String) = write(AdbMessage(command, arg0, arg1, data))

    private fun write(message: AdbMessage) {
        outputStream.write(message.toByteArray())
        outputStream.flush()
        Log.d(TAG, "write command=${message.command} bytes=${message.data_length}")
    }

    private fun read(): AdbMessage {
        val buffer = ByteBuffer.allocate(AdbMessage.HEADER_LENGTH).order(ByteOrder.LITTLE_ENDIAN)

        inputStream.readFully(buffer.array(), 0, 24)

        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val dataLength = buffer.int
        val checksum = buffer.int
        val magic = buffer.int
        if (dataLength !in 0..A_MAXDATA) throw IOException("Invalid ADB payload length")
        val data = ByteArray(dataLength).also { inputStream.readFully(it) }
        val message = AdbMessage(command, arg0, arg1, dataLength, checksum, magic, data)
        message.validateOrThrow()
        Log.d(TAG, "read command=${message.command} bytes=${message.data_length}")
        return message
    }

    override fun close() {
        try {
            plainInputStream.close()
        } catch (e: Throwable) {
        }
        try {
            plainOutputStream.close()
        } catch (e: Throwable) {
        }
        try {
            socket.close()
        } catch (e: Exception) {
        }

        if (useTls) {
            try {
                tlsInputStream.close()
            } catch (e: Throwable) {
            }
            try {
                tlsOutputStream.close()
            } catch (e: Throwable) {
            }
            try {
                tlsSocket.close()
            } catch (e: Exception) {
            }
        }
    }
}