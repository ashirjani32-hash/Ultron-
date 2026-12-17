package com.example.data.remote

import com.example.data.model.EndpointHealthReport
import com.example.data.model.GitHubRepoReport
import com.example.data.model.PortScanEntry
import com.example.data.model.SslCertReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class NetworkReconService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkEndpointHealth(rawUrl: String): EndpointHealthReport = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        val start = System.nanoTime()
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "UltronAI-Recon/1.0")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val elapsedMs = (System.nanoTime() - start) / 1_000_000L
                EndpointHealthReport(
                    url = url,
                    statusCode = response.code,
                    latencyMs = elapsedMs,
                    protocol = response.protocol.toString().uppercase(),
                    serverHeader = response.header("Server") ?: "Undisclosed",
                    reachable = response.isSuccessful || response.code in 300..499
                )
            }
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - start) / 1_000_000L
            EndpointHealthReport(
                url = url,
                statusCode = 0,
                latencyMs = elapsedMs,
                protocol = "NONE",
                serverHeader = "-",
                reachable = false,
                error = e.localizedMessage ?: "Connection failed"
            )
        }
    }

    suspend fun inspectSslCertificate(rawHost: String, port: Int = 443): SslCertReport =
        withContext(Dispatchers.IO) {
            val host = rawHost.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
                .substringBefore(":")
            try {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket() as SSLSocket).use { socket ->
                    socket.connect(InetSocketAddress(host, port), 7000)
                    socket.soTimeout = 7000
                    socket.startHandshake()
                    val session = socket.session
                    val cert = session.peerCertificates.firstOrNull() as? X509Certificate
                    val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
                    val sans = cert?.subjectAlternativeNames
                        ?.mapNotNull { entry -> entry.getOrNull(1)?.toString() }
                        ?.take(12)
                        ?: emptyList()
                    SslCertReport(
                        host = host,
                        port = port,
                        protocol = session.protocol ?: "Unknown",
                        cipherSuite = session.cipherSuite ?: "Unknown",
                        subject = cert?.subjectX500Principal?.name ?: "N/A",
                        issuer = cert?.issuerX500Principal?.name ?: "N/A",
                        validFrom = cert?.notBefore?.let { dateFmt.format(it) } ?: "N/A",
                        validUntil = cert?.notAfter?.let { dateFmt.format(it) } ?: "N/A",
                        sans = sans
                    )
                }
            } catch (e: Exception) {
                SslCertReport(
                    host = host,
                    port = port,
                    protocol = "FAILED",
                    cipherSuite = "-",
                    subject = "-",
                    issuer = "-",
                    validFrom = "-",
                    validUntil = "-",
                    sans = emptyList(),
                    error = e.localizedMessage ?: "TLS handshake failed"
                )
            }
        }

    suspend fun scanCommonPorts(rawHost: String, customPorts: List<Int>? = null): List<PortScanEntry> =
        withContext(Dispatchers.IO) {
            val host = rawHost.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
                .substringBefore(":")

            val targets = customPorts?.takeIf { it.isNotEmpty() }?.map { it to "TCP-$it" }
                ?: listOf(
                    21 to "FTP",
                    22 to "SSH",
                    25 to "SMTP",
                    53 to "DNS",
                    80 to "HTTP",
                    110 to "POP3",
                    143 to "IMAP",
                    443 to "HTTPS",
                    445 to "SMB",
                    3306 to "MySQL",
                    3389 to "RDP",
                    5432 to "PostgreSQL",
                    6379 to "Redis",
                    8080 to "HTTP-Alt",
                    8443 to "HTTPS-Alt",
                    27017 to "MongoDB"
                )

            coroutineScope {
                targets.map { (port, service) ->
                    async {
                        val start = System.nanoTime()
                        val open = try {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(host, port), 1200)
                                true
                            }
                        } catch (_: Exception) {
                            false
                        }
                        val elapsed = (System.nanoTime() - start) / 1_000_000L
                        PortScanEntry(port = port, service = service, open = open, latencyMs = elapsed)
                    }
                }.awaitAll()
            }
        }

    suspend fun inspectGitHubRepo(ownerAndRepo: String): GitHubRepoReport =
        withContext(Dispatchers.IO) {
            val cleaned = ownerAndRepo.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .trim('/')
            val parts = cleaned.split("/").filter { it.isNotBlank() }
            if (parts.size < 2) {
                return@withContext GitHubRepoReport(
                    fullName = cleaned,
                    description = "",
                    stars = 0,
                    forks = 0,
                    openIssues = 0,
                    defaultBranch = "-",
                    primaryLanguage = "-",
                    languages = emptyMap(),
                    recentCommits = emptyList(),
                    licenseName = "-",
                    error = "Enter repository as owner/repo (e.g., square/okhttp)."
                )
            }
            val repoPath = "${parts[0]}/${parts[1]}"
            try {
                val repoReq = Request.Builder()
                    .url("https://api.github.com/repos/$repoPath")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "UltronAI-Watchtower")
                    .build()

                val repoJson = client.newCall(repoReq).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw IllegalStateException("GitHub API HTTP ${res.code}: ${res.message}")
                    }
                    JSONObject(res.body?.string().orEmpty())
                }

                val langReq = Request.Builder()
                    .url("https://api.github.com/repos/$repoPath/languages")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "UltronAI-Watchtower")
                    .build()
                val languagesMap = mutableMapOf<String, Long>()
                runCatching {
                    client.newCall(langReq).execute().use { res ->
                        if (res.isSuccessful) {
                            val obj = JSONObject(res.body?.string().orEmpty())
                            obj.keys().forEach { key ->
                                languagesMap[key] = obj.optLong(key, 0L)
                            }
                        }
                    }
                }

                val commitsReq = Request.Builder()
                    .url("https://api.github.com/repos/$repoPath/commits?per_page=5")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "UltronAI-Watchtower")
                    .build()
                val commitsList = mutableListOf<String>()
                runCatching {
                    client.newCall(commitsReq).execute().use { res ->
                        if (res.isSuccessful) {
                            val arr = JSONArray(res.body?.string().orEmpty())
                            for (i in 0 until arr.length()) {
                                val item = arr.getJSONObject(i)
                                val sha = item.optString("sha", "").take(7)
                                val msg = item.optJSONObject("commit")
                                    ?.optString("message", "")
                                    ?.lineSequence()
                                    ?.firstOrNull()
                                    .orEmpty()
                                commitsList.add("$sha — $msg")
                            }
                        }
                    }
                }

                GitHubRepoReport(
                    fullName = repoJson.optString("full_name", repoPath),
                    description = repoJson.optString("description", "No description provided."),
                    stars = repoJson.optInt("stargazers_count", 0),
                    forks = repoJson.optInt("forks_count", 0),
                    openIssues = repoJson.optInt("open_issues_count", 0),
                    defaultBranch = repoJson.optString("default_branch", "main"),
                    primaryLanguage = repoJson.optString("language", "Unknown"),
                    languages = languagesMap,
                    recentCommits = commitsList,
                    licenseName = repoJson.optJSONObject("license")?.optString("spdx_id") ?: "None"
                )
            } catch (e: Exception) {
                GitHubRepoReport(
                    fullName = repoPath,
                    description = "",
                    stars = 0,
                    forks = 0,
                    openIssues = 0,
                    defaultBranch = "-",
                    primaryLanguage = "-",
                    languages = emptyMap(),
                    recentCommits = emptyList(),
                    licenseName = "-",
                    error = e.localizedMessage ?: "GitHub lookup failed"
                )
            }
        }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
