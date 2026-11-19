package cl.hogar.coreserver

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.io.File

private const val DEFAULT_PORT = 8080

fun main() {
    val dataFile = File("hogar_core_data.json")
    if (!dataFile.exists()) dataFile.writeText("""{"version":1,"homes":[],"users":[]}""")

    embeddedServer(CIO, port = DEFAULT_PORT) {
        routing {
            get("/") { call.respondText("MiHogar Core Server", status = HttpStatusCode.OK) }
            get("/health") { call.respondText("ok", status = HttpStatusCode.OK) }
            get("/admin") {
                val dashboard = File("AdminDashboard.html")
                if (dashboard.exists()) call.respondText(dashboard.readText(), io.ktor.http.ContentType.Text.Html)
                else call.respondText("AdminDashboard.html no encontrado", status = HttpStatusCode.NOT_FOUND)
            }
            get("/api/data") {
                call.respondText(dataFile.readText(), io.ktor.http.ContentType.Application.Json)
            }
        }
    }.start(wait = true)
}
