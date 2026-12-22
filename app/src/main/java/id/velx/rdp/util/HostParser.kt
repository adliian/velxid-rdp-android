package id.velx.rdp.util

import id.velx.rdp.model.HostParseResult
import id.velx.rdp.model.ParsedEndpoint

object HostParser {
    const val DEFAULT_RDP_PORT = 3389
    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val INVISIBLE_CHARS_REGEX = Regex("[\\u200B-\\u200D\\uFEFF\\r\\n\\t]")
    private val HOSTNAME_ALLOWED_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val IPV6_ALLOWED_REGEX = Regex("^[0-9a-fA-F:.%a-zA-Z0-9_-]+$")

    /**
     * Parses any RDP host/connector input:
     * - IPv4 (192.168.1.10, 192.168.1.10:3390)
     * - IPv6 ([2001:db8::1]:3390, [::1], 2001:db8::1, Tailscale fd7a:...)
     * - Domain / Subdomain / ngrok / Playit / FRP / Tailscale MagicDNS
     * - Cleans accidental whitespace, quotes, trailing paths, and prefixes like tcp://, rdp://, http://, https://
     */
    fun parse(rawInput: String): HostParseResult {
        var cleaned = rawInput
            .replace(INVISIBLE_CHARS_REGEX, "")
            .trim()
            .trim('"', '\'')
            .trim()

        if (cleaned.isEmpty()) {
            return HostParseResult.Invalid("Host tidak boleh kosong")
        }

        // Remove accidental scheme prefix (tcp://, rdp://, http://, https://, etc.)
        cleaned = SCHEME_REGEX.replace(cleaned, "").trim()

        // Strip trailing path/query/fragment if copied from a URL (e.g. http://host:3390/foo)
        val slashIdx = cleaned.indexOf('/')
        if (slashIdx >= 0) {
            cleaned = cleaned.substring(0, slashIdx).trim()
        }
        val queryIdx = cleaned.indexOf('?')
        if (queryIdx >= 0) {
            cleaned = cleaned.substring(0, queryIdx).trim()
        }

        if (cleaned.isEmpty()) {
            return HostParseResult.Invalid("Host tidak valid")
        }

        // Case 1: Bracketed IPv6 — [ipv6] or [ipv6]:port
        if (cleaned.startsWith("[")) {
            val closeBracket = cleaned.indexOf(']')
            if (closeBracket <= 1) {
                return HostParseResult.Invalid("Format IPv6 tidak valid (gunakan [ipv6]:port)")
            }
            val ipv6Host = cleaned.substring(1, closeBracket).trim()
            if (ipv6Host.isEmpty() || !ipv6Host.contains(':') || !IPV6_ALLOWED_REGEX.matches(ipv6Host)) {
                return HostParseResult.Invalid("Alamat IPv6 tidak valid")
            }

            val remainder = cleaned.substring(closeBracket + 1).trim()
            if (remainder.isEmpty()) {
                return HostParseResult.Valid(ParsedEndpoint(ipv6Host, DEFAULT_RDP_PORT, isIpv6 = true))
            }
            if (!remainder.startsWith(":")) {
                return HostParseResult.Invalid("Format port setelah ] harus :port")
            }
            val portStr = remainder.substring(1).trim()
            val port = parsePort(portStr)
                ?: return HostParseResult.Invalid("Port harus angka 1-65535")

            return HostParseResult.Valid(ParsedEndpoint(ipv6Host, port, isIpv6 = true))
        }

        val firstColon = cleaned.indexOf(':')
        val lastColon = cleaned.lastIndexOf(':')

        // Case 2: Unbracketed IPv6 (contains 2+ colons, e.g. fd7a:115c:a1e0::1 or ::1)
        if (firstColon != lastColon) {
            val ipv6Host = cleaned.replace(" ", "")
            if (!IPV6_ALLOWED_REGEX.matches(ipv6Host)) {
                return HostParseResult.Invalid("Alamat IPv6 tidak valid")
            }
            return HostParseResult.Valid(ParsedEndpoint(ipv6Host, DEFAULT_RDP_PORT, isIpv6 = true))
        }

        // Case 3: Single colon -> host:port (IPv4, domain, ngrok, FRP, Playit, Tailscale)
        if (firstColon >= 0) {
            val hostPart = cleaned.substring(0, firstColon).trim()
            val portPart = cleaned.substring(firstColon + 1).trim()

            if (hostPart.isEmpty()) {
                return HostParseResult.Invalid("Host tidak boleh kosong")
            }
            if (!isValidHostNameOrIpv4(hostPart)) {
                return HostParseResult.Invalid("Karakter host tidak valid")
            }
            val port = parsePort(portPart)
                ?: return HostParseResult.Invalid("Port harus angka 1-65535")

            return HostParseResult.Valid(ParsedEndpoint(hostPart, port, isIpv6 = false))
        }

        // Case 4: Host only -> default port 3389
        if (!isValidHostNameOrIpv4(cleaned)) {
            return HostParseResult.Invalid("Format host tidak valid")
        }

        return HostParseResult.Valid(ParsedEndpoint(cleaned, DEFAULT_RDP_PORT, isIpv6 = false))
    }

    private fun parsePort(portStr: String): Int? {
        if (portStr.isEmpty() || !portStr.all { it.isDigit() }) return null
        val value = portStr.toIntOrNull() ?: return null
        return if (value in 1..65535) value else null
    }

    private fun isValidHostNameOrIpv4(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith('.') || host.endsWith('.')) return false
        if (host.contains("..")) return false
        return HOSTNAME_ALLOWED_REGEX.matches(host)
    }
}
