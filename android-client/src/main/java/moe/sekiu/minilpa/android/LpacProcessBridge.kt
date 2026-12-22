package moe.sekiu.minilpa.android

import android.content.Context
import android.os.Build
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Owns one app-private LPAC process and serializes its shared stdio protocol.
 *
 * LPAC's APDU and HTTP stdio drivers both write requests to stdout and read
 * replies from stdin. A single reader loop dispatches each request and writes
 * exactly one response line. Driver payloads are never logged.
 */
internal class LpacProcessBridge(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    /** A handler returns the protocol payload for one `apdu` or `http` request. */
    internal fun interface DriverRequestHandler {
        suspend fun handle(type: String, payload: JsonObject): JsonObject
    }

    /**
     * Run one LPAC command without a shell. The caller owns APDU and HTTP
     * dispatch and must keep the selected card session alive for this call.
     */
    suspend fun execute(arguments: List<String>, handler: DriverRequestHandler): JsonObject {
        require(arguments.isNotEmpty()) { "An LPAC command is required" }
        val executable = installRuntime()
        val process = ProcessBuilder(listOf(executable.absolutePath) + arguments)
            .directory(executable.parentFile)
            .apply {
                environment()["LPAC_APDU"] = "stdio"
                environment()["LPAC_HTTP"] = "stdio"
            }
            .start()

        val result = CompletableDeferred<JsonObject>()
        val processScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))
        val writerMutex = Mutex()

        val stdoutPump = processScope.launch {
            try {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        val envelope = json.parseToJsonElement(line).jsonObject
                        val type = envelope["type"]?.jsonPrimitive?.content
                            ?: error("LPAC emitted a message without a type")
                        val payload = envelope["payload"]?.jsonObject
                            ?: error("LPAC emitted a message without an object payload")

                        if (type == "lpa") {
                            result.complete(payload)
                            break
                        }
                        check(type == "apdu" || type == "http") {
                            "LPAC emitted an unsupported stdio message type"
                        }

                        val responsePayload = try {
                            handler.handle(type, payload)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            driverFailure(type)
                        }
                        val response = buildJsonObject {
                            put("type", type)
                            put("payload", responsePayload)
                        }
                        writerMutex.withLock {
                            writer.write(json.encodeToString(response))
                            writer.newLine()
                            writer.flush()
                        }
                    }
                }
                if (!result.isCompleted) error("LPAC closed its stdio stream before returning a result")
            } catch (failure: Throwable) {
                result.completeExceptionally(failure)
                process.destroyForcibly()
            }
        }

        // Drain stderr so a native diagnostic cannot block the child process.
        val stderrPump = processScope.launch {
            process.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach { } }
        }

        return try {
            withTimeout(PROCESS_TIMEOUT_MS) {
                val response = result.await()
                while (process.isAlive) delay(PROCESS_POLL_MS)
                val exitCode = process.exitValue()
                check(exitCode == 0) { "LPAC command failed with exit code $exitCode" }
                response
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
            stdoutPump.cancel()
            stderrPump.cancel()
            processScope.cancel()
            runCatching { writer.close() }
        }
    }

    private fun driverFailure(type: String): JsonObject = buildJsonObject {
        if (type == "apdu") put("ecode", -1) else {
            put("rcode", 599)
            put("rx", "")
        }
    }

    @Synchronized
    private fun installRuntime(): File {
        val supportedAbi = Build.SUPPORTED_ABIS.firstOrNull { it in SUPPORTED_ABIS }
            ?: error("This device has no bundled LPAC ABI")
        val assetRoot = "lpac/$supportedAbi"
        val manifest = appContext.assets.open("$assetRoot/runtime-manifest.json").bufferedReader().use {
            json.parseToJsonElement(it.readText()).jsonObject
        }
        check(manifest["abi"]?.jsonPrimitive?.content == supportedAbi) {
            "The bundled LPAC runtime ABI does not match the device"
        }
        val revision = manifest["sourceRevision"]?.jsonPrimitive?.content
            ?: error("The bundled LPAC manifest has no source revision")
        check(revision.matches(REVISION_PATTERN)) { "Invalid bundled LPAC source revision" }

        val runtimeDirectory = File(appContext.noBackupFilesDir, "lpac/$supportedAbi/$revision")
        val executable = File(runtimeDirectory, "lpac")
        if (!executable.isFile || executable.length() == 0L) {
            runtimeDirectory.mkdirs().also { check(it || runtimeDirectory.isDirectory) }
            val temporary = File(runtimeDirectory, "lpac.tmp")
            appContext.assets.open("$assetRoot/executables/lpac").use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
            check(temporary.length() > 0L) { "Bundled LPAC executable is empty" }
            Files.move(temporary.toPath(), executable.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        check(executable.setExecutable(true, true) || executable.canExecute()) {
            "Could not mark the app-private LPAC executable as executable"
        }
        return executable
    }

    private companion object {
        val SUPPORTED_ABIS = setOf("arm64-v8a", "x86_64")
        val REVISION_PATTERN = Regex("[0-9a-f]{40}")
        const val PROCESS_TIMEOUT_MS = 120_000L
        const val PROCESS_POLL_MS = 50L
    }
}
