package io.github.huh12312.travelingtrivia.server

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
 */
fun main() {
    val port = intEnv("PORT", Net.DEFAULT_PORT, 1..65535)
    val maxRooms = intEnv("MAX_ROOMS", RoomServer.DEFAULT_MAX_ROOMS, 1..10_000)

    val server = RoomServer(requestedPort = port, maxRooms = maxRooms, log = ::log)
    val actualPort = try {
        server.start()
    } catch (e: Exception) {
        log("Could not start: ${e.message}")
        exitProcess(1)
    }
    if (actualPort != port) log("Port $port was busy")
    log("Traveling Trivia room server ready: ws://<this-host>:$actualPort${Net.WS_PATH}  (health: http://<this-host>:$actualPort/health)")
    log("TV page, once a host switches it on: http://<this-host>:$actualPort${Net.TV_PATH}?code=<room code>")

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

private fun log(message: String) = println("${Instant.now()} $message")
