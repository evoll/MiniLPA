
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.*
import java.io.InputStream
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.name
import kotlin.io.path.notExists
import kotlin.io.path.pathString
import kotlin.io.path.readAttributes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.apache.commons.lang3.ArchUtils
import org.apache.commons.lang3.SystemUtils
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import org.panteleyev.jpackage.ImageType

plugins {
    application
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("com.gradleup.shadow") version "9.6.1"
    id("io.ktor.plugin") version "3.6.3"
    id("com.android.application") version "9.4.0" apply false
    id("com.android.library") version "9.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.panteleyev.jpackageplugin") version "2.1.0"
    id("com.github.gmazzo.buildconfig") version "6.1.2"
    id("com.github.ben-manes.versions") version "0.66.0"
}

group = "moe.sekiu"
version = "1.2.0-beta.6"

repositories {
    mavenCentral()
    maven("https://jitpack.io")
}

dependencies {
    implementation(project(":remote-protocol"))
    implementation("com.formdev:flatlaf:3.8")
    implementation("com.formdev:flatlaf-extras:3.8")
    implementation("com.formdev:flatlaf-intellij-themes:3.8")
    implementation("com.miglayout:miglayout-swing:11.5.1")
    implementation("com.charleskorn.kaml:kaml:0.104.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("io.ktor:ktor-client-core")
    implementation("io.ktor:ktor-client-cio")
    implementation("io.ktor:ktor-client-websockets")
    implementation("io.ktor:ktor-server-core")
    implementation("io.ktor:ktor-server-cio")
    implementation("io.ktor:ktor-server-websockets")
    implementation("app.softwork:kotlinx-uuid-core:0.1.7")
    implementation("org.boofcv:boofcv-core:1.6.0")
    implementation("org.boofcv:boofcv-kotlin:1.6.0")
    implementation("org.boofcv:boofcv-WebcamCapture:1.6.0")
    implementation("com.google.zxing:core:3.6.0")
    implementation("com.google.zxing:javase:3.6.0")
    implementation("org.apache.commons:commons-lang3:3.21.0")
    implementation("org.slf4j:slf4j-api:2.0.20")
    implementation("ch.qos.logback:logback-classic:1.6.10")
    implementation("com.github.Dansoftowner:jSystemThemeDetector:3.9.1")
    implementation("org.apache.xmlgraphics:batik-all:1.20")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-tiff:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-bmp:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-batik:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-psd:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-icns:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-pnm:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-iff:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-tga:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-sgi:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-pict:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-hdr:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-pcx:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-pdf:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-clippath:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-xwd:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-tiff-jdk-interop:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-tiff-jai-interop:3.15.3")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg-jep262-interop:3.15.3")
    testImplementation("org.jetbrains.kotlin:kotlin-test")
}

buildscript {
    repositories {
        mavenCentral()
    }

    dependencies {
        classpath("org.apache.commons:commons-lang3:3.21.0")
        classpath("io.ktor:ktor-client-core:3.6.3")
        classpath("io.ktor:ktor-client-cio:3.6.3")
    }
}

buildConfig {
    packageName("moe.sekiu.minilpa")
    buildConfigField("IS_PACKAGED",
        (gradle.startParameter.taskNames.firstOrNull() == "jpackage" || project.switchProperty("is-package"))
                && project.findProperty("type") != "app-image"
    )
    buildConfigField("VERSION", "$version")
    buildConfigField("SHORT_COMMIT_ID", project.findProperty("short-commit-id") as String? ?: "internal")
}

application {
    mainClass.set("moe.sekiu.minilpa.MainKt")
}

tasks.named<KotlinCompilationTask<*>>("compileKotlin").configure {
    compilerOptions.freeCompilerArgs.addAll(
        "-opt-in=kotlin.io.encoding.ExperimentalEncodingApi",
        "-opt-in=kotlinx.coroutines.DelicateCoroutinesApi",
        "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        "-opt-in=kotlin.uuid.ExperimentalUuidApi"
    )
}

tasks.test {
    useJUnitPlatform()
}

kotlin {
    jvmToolchain(21)
}

val lpacPlatformToArtifact = mapOf(
    "macos_universal" to "lpac-darwin-universal",
    "windows_x86" to "lpac-windows-x86_64-mingw",
    "windows_aarch64" to "lpac-windows-arm64-mingw",
    "linux_x86" to "lpac-linux-x86_64"
)

val buildPath = layout.buildDirectory.asFile.get().toPath()
val jpackagePath = buildPath.resolve("jpackage")
val archiveFileName = tasks.shadowJar.get().archiveFileName.get()
val target = project.findProperty("target")?.toString()?.lowercase() ?: getPlatformInfo()
val githubToken = project.findProperty("github-token")?.toString()

data class LpacRelease(val createdAt : Long, val assets : List<LpacAsset>)
data class LpacAsset(val name : String, val browserDownloadUrl : String)

val latestRelease : LpacRelease by lazy {
    val connection = URL("https://api.github.com/repos/estkme-group/lpac/releases/latest")
        .openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
    connection.setRequestProperty("User-Agent", "eSIM-MiniLPA-build")
    githubToken?.takeIf { it.isNotBlank() }?.let {
        connection.setRequestProperty("Authorization", "Bearer $it")
    }
    try {
        check(connection.responseCode in 200..299) {
            "GitHub LPAC release lookup failed with HTTP ${connection.responseCode}"
        }
        val root = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
            JsonSlurper().parse(it) as Map<*, *>
        }
        val createdAt = Instant.parse(root["created_at"] as? String
            ?: error("GitHub LPAC release is missing created_at")).toEpochMilli()
        val assets = (root["assets"] as? List<*>
            ?: error("GitHub LPAC release is missing assets")).map { item ->
            val asset = item as? Map<*, *> ?: error("GitHub LPAC release contains an invalid asset")
            LpacAsset(
                name = asset["name"] as? String ?: error("GitHub LPAC asset is missing its name"),
                browserDownloadUrl = asset["browser_download_url"] as? String
                    ?: error("GitHub LPAC asset is missing its download URL")
            )
        }
        LpacRelease(createdAt, assets)
    } finally {
        connection.disconnect()
    }
}

val listAssets by lazy { latestRelease.assets }

tasks.named("generateBuildConfigClasses") { dependsOn("setupResources") }

tasks.register("setupResources")
{
    group = "Package"
    doLast {
        val skip = project.switchProperty("skip-setup-resources")
        val lpacBuildTimePath = buildPath.resolve("lpac_build_time")
        var lpacBuildTime = if (lpacBuildTimePath.notExists()) 0
        else Files.readString(lpacBuildTimePath).toLong()
        val languagePackPath = buildPath.resolve("languages.zip")
        val eUICCInfoUpdateTimePath = buildPath.resolve("euicc_info_update_time")

        if (!skip)
        {
            val lpacLatestBuildTime = latestRelease.createdAt
            if (target == "all" ||
                buildPath.resolve("lpac").notExists() ||
                buildPath.resolve("lpac").resolve(target).notExists() ||
                lpacLatestBuildTime > lpacBuildTime)
            {
                if (target == "all")
                {
                    runBlocking { lpacPlatformToArtifact.keys.map { async { downloadlpac(it) } }.awaitAll() }
                }
                else
                {
                    lpacPlatformToArtifact[target] ?: throw IllegalArgumentException("Unknown target $target\nValid values are: [${lpacPlatformToArtifact.keys.joinToString(", ")}]")
                    runBlocking { downloadlpac(target) }
                }
                lpacBuildTimePath.writeText("$lpacLatestBuildTime")
                lpacBuildTime = lpacLatestBuildTime
            }

            FileSystems.newFileSystem(languagePackPath, mapOf("create" to true)).use { fs ->
                val languages = projectDir.toPath().resolve("src/main/languages/")
                for (path in Files.list(languages)) Files.copy(path, fs.getPath(path.name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
            }
        }

        buildConfig {
            buildConfigField("LPAC_BUILD_TIME", lpacBuildTime)
            buildConfigField("LANGUAGE_PACK_UPDATE_TIME", languagePackPath.readAttributes<BasicFileAttributes>().lastModifiedTime().toMillis())
            buildConfigField("EUICC_INFO_UPDATE_TIME", eUICCInfoUpdateTimePath.readText().toLong())
        }
    }
}

tasks.register("setupjpackage")
{
    group = "Package"
    dependsOn("shadowJar")
    doLast {
        Files.createDirectories(jpackagePath)
        Files.copy(
            buildPath.resolve("libs/${archiveFileName}"),
            jpackagePath.resolve(archiveFileName),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.COPY_ATTRIBUTES
        )
    }
}

tasks.processResources {
    if (target == "all")
    {
        from(*lpacPlatformToArtifact.keys.map { buildPath.resolve("lpac").resolve("$it.zip") }.toTypedArray())
    }
    else
    {
        lpacPlatformToArtifact[target] ?: throw IllegalArgumentException("Unknown target $target\nValid values are: [${lpacPlatformToArtifact.keys.joinToString(", ")}]")
        from("${buildPath.resolve("lpac").resolve("$target.zip")}")
    }
    from(buildPath.resolve("languages.zip"))
}

tasks.shadowJar {
    minimize {
        exclude(dependency("ch.qos.logback:logback-classic:.*"))
        exclude(dependency("net.java.dev.jna:jna:.*"))
        exclude(dependency("com.formdev:flatlaf-intellij-themes:.*"))
        exclude(dependency("com.twelvemonkeys.imageio:.*:.*"))
        exclude(dependency("io.ktor:ktor-client-cio:.*"))
        exclude(dependency("com.github.jai-imageio:jai-imageio-core:.*"))
    }
}

tasks.jpackage {
    group = "Package"
    dependsOn("setupjpackage")
    input = layout.dir(provider { jpackagePath.toFile() })
    destination = layout.buildDirectory.dir("dist")
    appName = project.name
    // jpackage installer metadata accepts numeric version components only.
    // Keep the beta sequence as the final numeric component (1.2.0-beta.6 -> 1.2.0.6).
    appVersion = project.version.toString().let { version ->
        val match = Regex("""^(\\d+(?:\\.\\d+){1,2})(?:-beta\\.(\\d+))?$""").matchEntire(version)
            ?: throw GradleException("Unsupported package version: $version")
        val baseVersion = match.groupValues[1]
        val betaNumber = match.groupValues[2]
        if (betaNumber.isEmpty()) baseVersion else "$baseVersion.$betaNumber"
    }
    vendor = "esim.moe"
    mainJar = archiveFileName
    mainClass = application.mainClass.get()
    javaOptions = mutableListOf("-Dfile.encoding=UTF-8")
    addModules = listOf("java.base", "java.desktop", "java.naming", "jdk.unsupported")

    if (project.hasProperty("type"))
    {
        val value = "${project.property("type")}"
        type.set(ImageType.values().find { it.value == value } ?: throw IllegalArgumentException("Type $value not found"))
    }

    // Prepare and verify a Linux app image before distributing it.
    doLast {
        if (SystemUtils.IS_OS_LINUX && type.get() == ImageType.APP_IMAGE)
        {
            val dist = buildPath.resolve("dist")
            val helpers = Files.walk(dist).use { paths ->
                paths.filter { it.fileName.toString() == "jspawnhelper" && Files.isRegularFile(it) }.toList()
            }
            check(helpers.isNotEmpty()) { "Linux app image is missing jspawnhelper" }
            for (helper in helpers)
            {
                val permissions = Files.getPosixFilePermissions(helper)
                permissions.add(PosixFilePermission.OWNER_EXECUTE)
                permissions.add(PosixFilePermission.GROUP_EXECUTE)
                permissions.add(PosixFilePermission.OTHERS_EXECUTE)
                Files.setPosixFilePermissions(helper, permissions)
                check(Files.isExecutable(helper)) { "jspawnhelper is not executable" }
            }
        }
    }

    if (project.hasProperty("native-wayland")) javaOptions.add("Dawt.toolkit.name=WLToolkit")
    windows {
        icon = layout.projectDirectory.file("src/main/icons/window.ico")
        if (type.get() != ImageType.APP_IMAGE)
        {
            winDirChooser = true
            winMenu = true
            winMenuGroup = "eSIM MiniLPA"
            winShortcut = true
            winShortcutPrompt = true
        }
    }

    linux {
        icon = layout.projectDirectory.file("src/main/icons/window.png")
        if (type.get() != ImageType.APP_IMAGE)
        {
            linuxShortcut = true
            linuxMenuGroup = "eSIM MiniLPA"
            installDir = "/usr/"
        }
    }

    mac {
        icon = layout.projectDirectory.file("src/main/icons/window.icns")
        if (type.get() != ImageType.APP_IMAGE)
        {
            macPackageIdentifier = "moe.sekiu.MiniLPA"
            macAppCategory = "eSIM MiniLPA"
        }
    }
}

fun getPlatformInfo() : String
{
    val os = if (SystemUtils.IS_OS_MAC_OSX) "macos"
    else if (SystemUtils.IS_OS_WINDOWS) "windows"
    else if (SystemUtils.IS_OS_LINUX) "linux"
    else throw UnsupportedOperationException("Unsupported os ${SystemUtils.OS_NAME}")

    val processor = ArchUtils.getProcessor()
    val arch = if (os == "macos") "universal"
    else if (processor.isX86) "x86"
    else if (processor.isAarch64) "aarch64"
    else throw UnsupportedOperationException("Unsupported arch ${processor.type.label}")
    return "${os}_${arch}"
}

val client = HttpClient()
suspend fun downloadlpac(platform : String)
{
    val asset = listAssets.first { it.name == "${lpacPlatformToArtifact[platform]}.zip" }
    val response = client.get(asset.browserDownloadUrl)
    if (!response.status.isSuccess()) throw IllegalStateException("Network error")
    withContext(Dispatchers.IO) {
        val lpacFolderPath = buildPath.resolve("lpac")
        Files.createDirectories(lpacFolderPath)
        Files.newOutputStream(lpacFolderPath.resolve("$platform.zip")).buffered()
            .use { out -> response.body<InputStream>().buffered().use { `in` -> `in`.copyTo(out) } }
    }
}

fun Project.switchProperty(propertyName : String) : Boolean
{
    val value = "${findProperty(propertyName)}"
    if (value.isBlank()) return true
    return value.toBoolean()
}
