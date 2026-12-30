package com.myphone.guardian.security

import java.net.URI
import kotlin.math.min

data class PhishingDetectionResult(
    val isPhishing: Boolean,
    val suspiciousUrl: String? = null,
    val matchedBrand: String? = null,
    val reason: String? = null
)

object PhishingUrlDetector {

    private val protectedDomains = listOf(
        "google.com",
        "gmail.com",
        "youtube.com",
        "facebook.com",
        "instagram.com",
        "whatsapp.com",
        "paypal.com",
        "apple.com",
        "microsoft.com",
        "amazon.com",
        "netflix.com",
        "bkash.com",
        "nagad.com",
        "dutchbanglabank.com",
        "bracbank.com",
        "thecitybank.com"
    )

    private val protectedBrands = protectedDomains.map { it.substringBefore('.') }

    private val urlRegex = Regex(
        """(?i)\b((?:https?://)?(?:[a-z0-9-]+\.)+[a-z]{2,}(?::\d+)?(?:/[^\s]*)?)\b"""
    )

    private val ipUrlRegex = Regex(
        """(?i)\bhttps?://\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?(?:/[^\s]*)?"""
    )

    fun analyzeText(text: String): PhishingDetectionResult {
        if (text.isBlank()) return PhishingDetectionResult(isPhishing = false)

        // 1. Direct IP-based URLs are suspicious for login/phishing
        ipUrlRegex.find(text)?.let { match ->
            return PhishingDetectionResult(
                isPhishing = true,
                suspiciousUrl = match.value,
                reason = "IP_ADDRESS_URL"
            )
        }

        // 2. Check all extracted URLs/domains
        for (match in urlRegex.findAll(text)) {
            val rawUrl = match.value.trimEnd('.', ',', ')', ']', '"', '\'')
            val host = extractHost(rawUrl) ?: continue

            // Userinfo trick: https://google.com@evil.com
            if (rawUrl.contains("@") && rawUrl.substringAfter("://").substringBefore("/").contains("@")) {
                return PhishingDetectionResult(
                    isPhishing = true,
                    suspiciousUrl = rawUrl,
                    reason = "CREDENTIAL_AT_TRICK"
                )
            }

            // Punycode homograph attack
            if (host.contains("xn--")) {
                return PhishingDetectionResult(
                    isPhishing = true,
                    suspiciousUrl = rawUrl,
                    reason = "PUNYCODE_HOMOGRAPH"
                )
            }

            val rootDomain = extractRegistrableDomain(host)

            // If exact match to a known safe domain or its subdomain, skip
            if (protectedDomains.any { safe -> host == safe || host.endsWith(".$safe") }) {
                continue
            }

            // Check typosquatting / homoglyphs (e.g., g00gle.com, faceb00k.com, paypa1.com)
            val normalizedRoot = normalizeHomoglyphs(rootDomain.substringBefore('.'))
            val rawLabel = rootDomain.substringBefore('.')

            for (domain in protectedDomains) {
                val brand = domain.substringBefore('.')
                val brandTld = domain.substringAfter('.')
                val rootTld = rootDomain.substringAfter('.', "")

                // Exact homoglyph match (g00gle -> google, faceb00k -> facebook, paypa1 -> paypal)
                if (normalizedRoot == brand && (rawLabel != brand || rootTld != brandTld)) {
                    return PhishingDetectionResult(
                        isPhishing = true,
                        suspiciousUrl = rawUrl,
                        matchedBrand = domain,
                        reason = "LOOKALIKE_HOMOGLYPH"
                    )
                }

                // Close Levenshtein distance (1-2 typos like facebok.com, gooogle.com, paypall.com)
                val distance = levenshtein(normalizedRoot, brand)
                if (brand.length >= 5 && distance in 1..2 && rootDomain != domain) {
                    return PhishingDetectionResult(
                        isPhishing = true,
                        suspiciousUrl = rawUrl,
                        matchedBrand = domain,
                        reason = "TYPOSQUATTING"
                    )
                }
            }

            // Check brand-name embedding in suspicious unrelated domain (e.g., paypal-security-verify.xyz)
            for (brand in protectedBrands) {
                if (brand.length >= 5 && (host.contains("$brand-") || host.contains("-$brand"))) {
                    return PhishingDetectionResult(
                        isPhishing = true,
                        suspiciousUrl = rawUrl,
                        matchedBrand = "$brand.com",
                        reason = "BRAND_IMPERSONATION"
                    )
                }
            }
        }

        return PhishingDetectionResult(isPhishing = false)
    }

    internal fun extractHost(rawUrl: String): String? {
        val withScheme = if (rawUrl.startsWith("http://", ignoreCase = true) ||
            rawUrl.startsWith("https://", ignoreCase = true)
        ) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        return runCatching {
            URI(withScheme).host?.lowercase()?.removePrefix("www.")
        }.getOrNull()?.takeIf { it.contains('.') }
    }

    internal fun extractRegistrableDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotEmpty() }
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        } else {
            host
        }
    }

    internal fun normalizeHomoglyphs(input: String): String {
        return input.lowercase()
            .replace('0', 'o')
            .replace('1', 'l')
            .replace('3', 'e')
            .replace('4', 'a')
            .replace('5', 's')
            .replace('7', 't')
            .replace('@', 'a')
            .replace("rn", "m")
            .replace("vv", "w")
    }

    internal fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[a.length][b.length]
    }
}
