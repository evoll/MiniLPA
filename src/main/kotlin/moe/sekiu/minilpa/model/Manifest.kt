package moe.sekiu.minilpa.model

import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import java.io.ByteArrayOutputStream
import java.io.File
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.InputStream
import java.nio.file.FileSystems
import kotlin.io.path.Path
import kotlinx.serialization.encodeToString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.sekiu.minilpa.BuildConfig
import moe.sekiu.minilpa.appDataFolder
import moe.sekiu.minilpa.bufferedResourceStream
import moe.sekiu.minilpa.cast
import moe.sekiu.minilpa.json
import moe.sekiu.minilpa.language
import moe.sekiu.minilpa.openLink
import moe.sekiu.minilpa.setting

sealed class Manifest<T : Any>
{
    abstract val path : String
    abstract val updateURL : String
    val data : MutableList<T> = mutableListOf()

    internal inline fun <reified T> loadManifest0() : Boolean
    {
        var update = false
        val file = File(appDataFolder, path)
        val refresh = !file.exists() || file.length() == 0L ||
                BuildConfig.EUICC_INFO_UPDATE_TIME > setting.`euicc-info-update-time`
        val list = if (refresh)
        {
            val bytes = bufferedResourceStream(path).use { it.readBytes() }
            val decoded = json.decodeFromString<List<T>>(bytes.decodeToString())
            file.writeAtomically { it.write(bytes) }
            update = true
            decoded
        } else try
        {
            file.inputStream().buffered().use { `in` -> json.decodeFromStream<List<T>>(`in`) }
        } catch (_ : Exception)
        {
            val bytes = bufferedResourceStream(path).use { it.readBytes() }
            val decoded = json.decodeFromString<List<T>>(bytes.decodeToString())
            file.writeAtomically { it.write(bytes) }
            update = true
            decoded
        }
        data.clear()
        data.addAll(list.cast())
        return update
    }

    abstract fun loadManifest() : Boolean
    protected abstract fun validateManifest(bytes : ByteArray)
    protected open fun normalizeUpdateManifest(bytes : ByteArray) : ByteArray = bytes

    suspend fun updateManifest()
    {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }.use { client ->
            val response = client.request(updateURL)
            check(response.status.isSuccess()) { "Manifest download failed: ${response.status.value}" }
            val sourceBytes = response.bodyAsChannel().readBoundedBytes(MAX_MANIFEST_BYTES)
            val bytes = normalizeUpdateManifest(sourceBytes)
            validateManifest(bytes)
            File(appDataFolder, path).writeAtomically { it.write(bytes) }
        }
    }

    companion object
    {
        suspend fun updateManifests()
        {
            EumManifest.updateManifest()
            CIManifest.updateManifest()
            setting.update { `euicc-info-update-time` = System.currentTimeMillis() }
        }

        fun loadManifests()
        {
            if (EumManifest.loadManifest() or CIManifest.loadManifest())
            {
                setting.update { `euicc-info-update-time` = BuildConfig.EUICC_INFO_UPDATE_TIME }
            }
        }
    }
}

data object EumManifest : Manifest<EumManifest.Manufacturer>()
{
    override val path = "eum-manifest.json"
    override val updateURL = "https://euicc-manual.osmocom.org/docs/pki/eum/accredited.json"
    val eums = data

    override fun loadManifest() = loadManifest0<Manufacturer>()
    override fun normalizeUpdateManifest(bytes : ByteArray) = normalizeAccreditedData(bytes)

    internal fun normalizeAccreditedData(bytes : ByteArray) : ByteArray {
        val sourceJson = Json { ignoreUnknownKeys = true }
        val suppliers = sourceJson.parseToJsonElement(bytes.decodeToString()).jsonObject["suppliers"]?.jsonArray
            ?: error("EUM source is missing its suppliers list")
        val manufacturers = suppliers.flatMap { element ->
            val supplier = element.jsonObject
            val manufacturer = supplier["name"]?.jsonPrimitive?.content
                ?: return@flatMap emptyList()
            val country = supplier["country"]?.jsonPrimitive?.content.orEmpty()
            val identifiers = supplier["eum"] as? JsonArray ?: return@flatMap emptyList()
            identifiers.mapNotNull { identifier ->
                val eum = identifier.jsonPrimitive.content
                if (!eum.matches(Regex("\\d{8}"))) return@mapNotNull null
                Manufacturer(
                    eum = eum,
                    country = country,
                    manufacturer = manufacturer,
                )
            }
        }.distinctBy { it.eum }
        require(manufacturers.isNotEmpty()) { "EUM source contains no manufacturer identifiers" }
        return sourceJson.encodeToString(manufacturers).encodeToByteArray()
    }
    override fun validateManifest(bytes : ByteArray) {
        require(json.decodeFromString<List<Manufacturer>>(bytes.decodeToString()).isNotEmpty())
    }

    @Serializable
    data class Manufacturer(
        val eum : String,
        val country : String,
        val manufacturer : String,
        val products : List<Product> = emptyList()
    )
    {
        @Serializable
        data class Product(
            val prefix : String,
            val name : String,
            val chip : String? = null,
            @SerialName("in-range") val inRange : List<List<Long>> = emptyList()
        )
    }

    fun findEum(eid : String) : Manufacturer?
    {
        for (eum in eums)
        {
            if (eid.startsWith(eum.eum)) return eum
        }
        return null
    }

    fun findProduct(eum : Manufacturer, eid : String) : Manufacturer.Product?
    {
        for (product in eum.products)
        {
            if (eid.startsWith(product.prefix))
            {
                if (product.inRange.isEmpty()) return product

                val suffix = eid.removePrefix(product.prefix)
                val number = suffix.takeIf { it.all { c -> c.isDigit() } }?.toLongOrNull()
                if (number != null)
                {
                    for (range in product.inRange)
                    {
                        if (range.size == 2 && number in range[0]..range[1])
                        {
                            return product
                        }
                    }
                }
            }
        }
        return null
    }
}

data object CIManifest : Manifest<CIManifest.CertificateIssuer>()
{
    override val path = "ci-manifest.json"
    override val updateURL = "https://euicc-manual.osmocom.org/docs/pki/ci/manifest.json"
    val cis = data

    override fun loadManifest() = loadManifest0<CertificateIssuer>()
    override fun validateManifest(bytes : ByteArray) {
        require(json.decodeFromString<List<CertificateIssuer>>(bytes.decodeToString()).isNotEmpty())
    }

    @Serializable
    data class CertificateIssuer(
        @SerialName("key-id")
        val keyId : String,
        val country : String? = null,
        val name : String = language.unknown,
        val crls : List<String>? = null)
    {
        fun externalLink() : String? {
            val prefix = keyId.take(6)
            if (prefix.length != 6 || prefix.any { it !in "0123456789abcdefABCDEF" }) return null
            return "https://euicc-manual.osmocom.org/docs/pki/ci/files/$prefix.txt"
        }

        fun openExternalLink() {
            externalLink()?.openLink()
        }
    }

    fun findCIs(euiccInfo2 : JsonObject) : List<CertificateIssuer>
    {
        val euiccInfo2Lite = json.decodeFromJsonElement<ChipInfo.EuiccInfo2Lite>(euiccInfo2)
        val intersection = euiccInfo2Lite.euiccCiPKIdListForSigning intersect euiccInfo2Lite.euiccCiPKIdListForVerification
        return intersection.map { cis.find { ci -> it.startsWith(ci.keyId) }?.copy(keyId = it) ?: CertificateIssuer(keyId = it) }
    }
}
internal fun File.writeAtomically(write : (java.io.OutputStream) -> Unit)
{
    val target = toPath().toAbsolutePath()
    java.nio.file.Files.createDirectories(target.parent)
    val temporary = java.nio.file.Files.createTempFile(target.parent, ".minilpa-", ".tmp")
    try
    {
        java.io.FileOutputStream(temporary.toFile()).use { out ->
            write(out)
            out.flush()
            out.fd.sync()
        }
        java.nio.file.Files.move(temporary, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
    finally
    {
        java.nio.file.Files.deleteIfExists(temporary)
    }
}


private const val MAX_MANIFEST_BYTES = 32 * 1024 * 1024

internal suspend fun ByteReadChannel.readBoundedBytes(maxBytes: Int) : ByteArray
{
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var totalBytes = 0
    while (true)
    {
        val count = readAvailable(buffer, 0, buffer.size)
        if (count < 0) break
        if (count == 0) continue
        totalBytes += count
        check(totalBytes <= maxBytes) { "Manifest response exceeds the size limit" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
