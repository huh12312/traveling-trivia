package io.github.huh12312.travelingtrivia.server

import io.github.huh12312.travelingtrivia.core.net.ClientAddresses
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.net.RoomServer
import java.time.Instant
import java.util.concurrent.CountDownLatch
import kotlin.system.exitProcess

/**
 * Headless Traveling Trivia room server, for a PC or a container. Any player can create a room on it;
 * whoever does is that room's host.
 *
 * Environment:
 * - `PORT`: port to listen on (default 47600). If it is busy the next nine are tried.
 * - `MAX_ROOMS`: how many games may run at once (default 100).
 * - `PUBLIC_HOST`: the public name of this server, or several separated by commas. The pages for
 *   playing in a browser and for a TV only open under these, IP addresses, `*.ts.net` and local names. The app works without it.
 * - `TRUSTED_PROXY`: `true` if all connections come through a proxy or tunnel that adds the client's address to
 *   `X-Forwarded-For`. Limits then also apply to each client by itself. Leave it off if the port can be reached any other way,
 *   as anyone could then pretend to be anyone.
 */
fun main() {
    val port = intEnv("PORT", Net.DEFAULT_PORT, 1..65535)
    val maxRooms = intEnv("MAX_ROOMS", RoomServer.DEFAULT_MAX_ROOMS, 1..10_000)

    val clients = if (boolEnv("TRUSTED_PROXY")) ClientAddresses.FORWARDED else ClientAddresses.UNKNOWN
    val publicHosts = RoomServer.publicHosts(System.getenv("PUBLIC_HOST").orEmpty())

    val server = RoomServer(requestedPort = port, maxRooms = maxRooms, clients = clients, publicHosts = publicHosts, log = ::log)
    val actualPort = try {
        server.start()
    } catch (e: Exception) {
        log("Could not start: ${e.message}")
        exitProcess(1)
    }
    if (actualPort != port) log("Port $port was busy")
    log("Traveling Trivia room server ready: ws://<this-host>:$actualPort${Net.WS_PATH}  (health: http://<this-host>:$actualPort/health)")
    log("TV page, once a host switches it on: http://<this-host>:$actualPort${Net.TV_PATH}?code=<room code>")

    log("Page for players without the app, once a host switches it on: http://<this-host>:$actualPort${Net.PLAY_PATH}?code=<room code>")
    if (publicHosts.isNotEmpty()) log("Both pages also open under ${publicHosts.joinToString()}")
    if (clients == ClientAddresses.FORWARDED) log("Telling clients apart by X-Forwarded-For")

    // SIGTERM (docker stop) and Ctrl-C both land here: tell the players, then let the JVM exit.
    val done = CountDownLatch(1)
    Runtime.getRuntime().addShutdownHook(
        Thread({
            log("Shutting down")
            server.stop("The game server was shut down")
            done.countDown()
        }, "shutdown"),
    )
    done.await()
}

private fun intEnv(name: String, default: Int, allowed: IntRange): Int {
    val raw = System.getenv(name)?.trim().orEmpty()
    if (raw.isEmpty()) return default
    val value = raw.toIntOrNull()
    if (value == null || value !in allowed) {
        log("Ignoring $name=$raw (expected a number in $allowed); using $default")
        return default
    }
    return value
}

private fun boolEnv(name: String): Boolean = when (val raw = System.getenv(name)?.trim()?.lowercase().orEmpty()) {
    "true", "1", "yes", "on" -> true
    "", "false", "0", "no", "off" -> false
    else -> {
        log("Ignoring $name=$raw (expected true or false)")
        false
    }
}

private fun log(message: String) = println("${Instant.now()} $message")
