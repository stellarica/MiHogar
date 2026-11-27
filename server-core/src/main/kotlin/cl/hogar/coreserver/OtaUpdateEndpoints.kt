package cl.hogar.coreserver

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.nio.charset.StandardCharsets

fun registerOtaAppUpdateEndpoints(server: HttpServer) {
    val requireOtaAuth = System.getProperty("hogar.require.ota.auth")?.equals("true", ignoreCase = true) == true

    fun addCors(ex: HttpExchange): Boolean {
        ex.responseHeaders.add("Access-Control-Allow-Origin", "*")
        ex.responseHeaders.add("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        ex.responseHeaders.add("Access-Control-Allow-Headers", "Content-Type, Authorization, X-User-Id")
        ex.responseHeaders.set("X-Content-Type-Options", "nosniff")
        if (ex.requestMethod.equals("OPTIONS", ignoreCase = true)) {
            ex.sendResponseHeaders(204, -1)
            return true
        }
        return false
    }

    fun checkMethodAndAuth(ex: HttpExchange): Boolean {
        if (ex.requestMethod != "GET" && ex.requestMethod != "HEAD") {
            val msg = """{"error":"Method Not Allowed"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(405, msg.size.toLong())
            ex.responseBody.use { it.write(msg) }
            return false
        }
        if (requireOtaAuth && CoreRepository.authenticateUser(ex) == null) {
            val msg = """{"error":"No autorizado."}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(401, msg.size.toLong())
            ex.responseBody.use { it.write(msg) }
            return false
        }
        return true
    }

    fun addNoCacheHeaders(ex: HttpExchange) {
        ex.responseHeaders.set("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        ex.responseHeaders.set("Pragma", "no-cache")
        ex.responseHeaders.set("Expires", "0")
    }

    // 1. Consultar última versión disponible en el servidor
    server.createContext("/api/v1/app/version") { ex ->
        if (addCors(ex)) return@createContext
        addNoCacheHeaders(ex)
        if (!checkMethodAndAuth(ex)) return@createContext
        val versionFile = File("apk/version.json").takeIf { it.exists() }
            ?: File("server-core/apk/version.json").takeIf { it.exists() }
        val jsonBody = if (versionFile != null) {
            versionFile.readText(StandardCharsets.UTF_8)
        } else {
            """{"versionCode":1,"versionName":"1.0.0","changelog":"Sin actualizaciones pendientes","apkPath":"/api/v1/app/latest.apk"}"""
        }
        val bytes = jsonBody.toByteArray(StandardCharsets.UTF_8)
        ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        if (ex.requestMethod.equals("HEAD", ignoreCase = true)) {
            ex.responseHeaders.set("Content-Length", bytes.size.toString())
            ex.sendResponseHeaders(200, -1)
            ex.responseBody.close()
            return@createContext
        }
        ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    // 2. Descargar el APK más reciente directamente desde tu servidor
    server.createContext("/api/v1/app/latest.apk") { ex ->
        if (addCors(ex)) return@createContext
        addNoCacheHeaders(ex)
        if (!checkMethodAndAuth(ex)) return@createContext
        val apkFile = listOf(
            File("apk/app-debug.apk"),
            File("apk/app-release.apk"),
            File("server-core/apk/app-debug.apk"),
            File("server-core/apk/app-release.apk"),
            File("../android-app/app/build/outputs/apk/debug/app-debug.apk"),
            File("android-app/app/build/outputs/apk/debug/app-debug.apk")
        )
            .filter { it.exists() && it.isFile && it.length() > 0L }
            .maxByOrNull { it.lastModified() }

        if (apkFile == null) {
            val msg = """{"error":"No hay APK en server-core/apk/"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(404, msg.size.toLong())
            ex.responseBody.use { it.write(msg) }
            return@createContext
        }

        ex.responseHeaders.set("Content-Type", "application/vnd.android.package-archive")
        ex.responseHeaders.set("Content-Disposition", "attachment; filename=\"mihogar-latest.apk\"")
        ex.responseHeaders.set("X-Apk-Last-Modified", apkFile.lastModified().toString())
        if (ex.requestMethod.equals("HEAD", ignoreCase = true)) {
            ex.responseHeaders.set("Content-Length", apkFile.length().toString())
            ex.sendResponseHeaders(200, -1)
            ex.responseBody.close()
            return@createContext
        }
        ex.sendResponseHeaders(200, apkFile.length())
        ex.responseBody.use { out ->
            apkFile.inputStream().use { input -> input.copyTo(out) }
        }
    }
}
