package com.zeal.app.domain

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

data class FakeRequest(val path: String, val headers: Map<String, String>) {
    val range: String? get() = headers["range"]
}

/** Tiny HTTP/1.1 test server: one request per connection, full control over cuts and stalls. */
class FakeHttpServer : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = socket.localPort
    val requests = CopyOnWriteArrayList<FakeRequest>()

    @Volatile
    var handler: (FakeRequest, Socket) -> Unit = { _, client -> client.close() }

    init {
        thread(isDaemon = true, name = "fake-http") {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    break
                }
                thread(isDaemon = true) {
                    try {
                        val request = readRequest(client.getInputStream())
                        if (request == null) {
                            client.close()
                        } else {
                            requests.add(request)
                            handler(request, client)
                        }
                    } catch (e: IOException) {
                        runCatching { client.close() }
                    }
                }
            }
        }
    }

    fun url(path: String = "/file.zip"): String = "http://127.0.0.1:$port$path"

    override fun close() {
        runCatching { socket.close() }
    }

    private fun readRequest(input: InputStream): FakeRequest? {
        val stream = BufferedInputStream(input)
        val line = readLine(stream) ?: return null
        val parts = line.split(" ")
        if (parts.size < 2) return null
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val header = readLine(stream) ?: break
            if (header.isEmpty()) break
            val colon = header.indexOf(':')
            if (colon > 0) headers[header.substring(0, colon).trim().lowercase()] = header.substring(colon + 1).trim()
        }
        return FakeRequest(parts[1], headers)
    }

    private fun readLine(input: InputStream): String? {
        val text = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (text.isEmpty()) null else text.toString()
            if (c == '\n'.code) return text.toString().trimEnd('\r')
            text.append(c.toChar())
        }
    }
}

object FakeResponses {
    fun writeHead(out: OutputStream, code: Int, vararg headers: Pair<String, String>) {
        val head = StringBuilder("HTTP/1.1 $code X\r\n")
        for ((key, value) in headers) head.append(key).append(": ").append(value).append("\r\n")
        head.append("Connection: close\r\n\r\n")
        out.write(head.toString().toByteArray())
        out.flush()
    }

    fun rangeStart(request: FakeRequest): Long =
        request.range?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.get(1)?.toLongOrNull() } ?: 0L

    /** Serves [data] with Range support. With [cutAt], the socket closes after that many body bytes. */
    fun serveFile(request: FakeRequest, socket: Socket, data: ByteArray, etag: String, lastModified: String, cutAt: Int? = null) {
        val out = socket.getOutputStream()
        val start = rangeStart(request).toInt().coerceAtLeast(0)
        if (start > 0) {
            if (start >= data.size) {
                writeHead(out, 416, "Content-Length" to "0")
                runCatching { socket.close() }
                return
            }
            writeHead(
                out,
                206,
                "Content-Length" to (data.size - start).toString(),
                "Content-Range" to "bytes $start-${data.size - 1}/${data.size}",
                "ETag" to etag,
                "Last-Modified" to lastModified,
            )
        } else {
            writeHead(
                out,
                200,
                "Content-Length" to data.size.toString(),
                "ETag" to etag,
                "Last-Modified" to lastModified,
            )
        }
        val end = if (cutAt != null) minOf(data.size, start + cutAt) else data.size
        if (end > start) out.write(data, start, end - start)
        out.flush()
        runCatching { socket.close() }
    }

    /** Sends headers and [send] body bytes, then holds the connection open for [holdMs] without more data. */
    fun stallAfter(request: FakeRequest, socket: Socket, data: ByteArray, etag: String, lastModified: String, send: Int, holdMs: Long) {
        val out = socket.getOutputStream()
        val start = rangeStart(request).toInt().coerceAtLeast(0)
        val left = data.size - start
        if (start > 0) {
            writeHead(
                out,
                206,
                "Content-Length" to left.toString(),
                "Content-Range" to "bytes $start-${data.size - 1}/${data.size}",
                "ETag" to etag,
                "Last-Modified" to lastModified,
            )
        } else {
            writeHead(
                out,
                200,
                "Content-Length" to left.toString(),
                "ETag" to etag,
                "Last-Modified" to lastModified,
            )
        }
        val count = minOf(send, left)
        if (count > 0) out.write(data, start, count)
        out.flush()
        Thread.sleep(holdMs)
        runCatching { socket.close() }
    }
}
