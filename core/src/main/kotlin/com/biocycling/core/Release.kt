package com.biocycling.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ReleaseAsset(
    val name: String,
    val size: Long = 0,
    /** Huella que publica GitHub, con la forma "sha256:…". */
    val digest: String? = null,
    @SerialName("browser_download_url") val url: String,
)

@Serializable
data class Release(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<ReleaseAsset> = emptyList(),
) {
    val version: String get() = tag.removePrefix("v")
    val apk: ReleaseAsset? get() = assets.firstOrNull { it.name.endsWith(".apk") && it.url.startsWith("https://github.com/") }

    /** SHA-256 en hexadecimal, o null si GitHub no lo ha publicado. */
    val apkSha256: String? get() = apk?.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
}

object Releases {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Release = json.decodeFromString(text)

    /** Compara versiones por números: 1.10.0 es mayor que 1.9.3. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = numbers(candidate) ?: return false
        val b = numbers(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun numbers(v: String): List<Int>? {
        val parts = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() }
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }

    /** Actualización instalable, o null si no hay nada nuevo o no se puede verificar. */
    fun updateFor(release: Release, currentVersion: String): Release? = release.takeIf {
        !it.draft && !it.prerelease && it.apk != null && it.apkSha256 != null && isNewer(it.version, currentVersion)
    }
}
