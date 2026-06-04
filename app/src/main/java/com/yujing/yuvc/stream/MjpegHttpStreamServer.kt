package com.yujing.yuvc.stream

import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * 局域网 MJPEG over HTTP 服务（multipart/x-mixed-replace）。
 * VLC：媒体 → 打开网络串流 → 填入 [streamUrl]。
 */
class MjpegHttpStreamServer(
    private val port: Int,
    private val path: String = "/stream",
) {
    @Volatile
    private var running = false

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val latestFrame = AtomicReference<ByteArray?>(null)
    private val clients = CopyOnWriteArrayList<Socket>()

    val streamUrl: String?
        get() {
            val ip = LanIpHelper.getLanIpv4() ?: return null
            return "http://$ip:$port$path"
        }

    fun start(): Boolean {
        if (running) return true
        return try {
            val ss = ServerSocket(port)
            serverSocket = ss
            running = true
            acceptThread = thread(name = "mjpeg-http-accept", isDaemon = true) {
                while (running) {
                    try {
                        val client = ss.accept()
                        clients.add(client)
                        thread(name = "mjpeg-client", isDaemon = true) {
                            serveClient(client)
                        }
                    } catch (_: SocketException) {
                        break
                    } catch (e: IOException) {
                        if (running) e.printStackTrace()
                        break
                    }
                }
            }
            true
        } catch (e: IOException) {
            e.printStackTrace()
            false
        }
    }

    fun stop() {
        running = false
        for (s in clients) {
            try {
                s.close()
            } catch (_: IOException) {
            }
        }
        clients.clear()
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        latestFrame.set(null)
    }

    fun isRunning(): Boolean = running

    fun updateFrame(jpeg: ByteArray) {
        latestFrame.set(jpeg)
    }

    private fun serveClient(socket: Socket) {
        try {
            socket.soTimeout = 0
            val input = socket.getInputStream().bufferedReader()
            val requestLine = input.readLine() ?: return
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
            }
            if (!requestLine.startsWith("GET ")) return
            val out = socket.getOutputStream()
            val reqPath = requestLine.substringAfter("GET ").substringBefore(" ").ifEmpty { "/" }
            if (reqPath == "/" || reqPath == "/index.html") {
                writeIndexPage(out)
                socket.close()
                return
            }
            if (reqPath != path && !reqPath.startsWith("$path?")) {
                out.write("HTTP/1.0 404 Not Found\r\n\r\n".toByteArray())
                out.flush()
                return
            }
            val header = (
                    "HTTP/1.0 200 OK\r\n" +
                            "Cache-Control: no-cache, no-store, must-revalidate\r\n" +
                            "Pragma: no-cache\r\n" +
                            "Content-Type: multipart/x-mixed-replace; boundary=--frame\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
            out.write(header)
            out.flush()
            while (running && !socket.isClosed) {
                val jpeg = latestFrame.get()
                if (jpeg == null || jpeg.isEmpty()) {
                    Thread.sleep(40)
                    continue
                }
                val partHeader = (
                        "--frame\r\n" +
                                "Content-Type: image/jpeg\r\n" +
                                "Content-Length: ${jpeg.size}\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII)
                out.write(partHeader)
                out.write(jpeg)
                out.write("\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
                Thread.sleep(50)
            }
        } catch (_: IOException) {
        } finally {
            clients.remove(socket)
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun writeIndexPage(out: OutputStream) {
        val url = streamUrl ?: "http://<ip>:$port$path"
        val body = (
                "<html><body><h3>UVC MJPEG Stream</h3>" +
                        "<p><a href=\"$path\">$path</a></p>" +
                        "<p>VLC: $url</p></body></html>"
                ).toByteArray(Charsets.UTF_8)
        val head = (
                "HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${body.size}\r\n\r\n"
                ).toByteArray(Charsets.US_ASCII)
        out.write(head)
        out.write(body)
        out.flush()
    }
}