package id.velx.rdp.util

import id.velx.rdp.model.HostParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostParserTest {

    @Test
    fun parsesIpv4DefaultAndCustomPort() {
        val r1 = HostParser.parse("192.168.1.50") as HostParseResult.Valid
        assertEquals("192.168.1.50", r1.endpoint.host)
        assertEquals(3389, r1.endpoint.port)

        val r2 = HostParser.parse("  192.168.1.50 : 13389  ") as HostParseResult.Valid
        assertEquals("192.168.1.50", r2.endpoint.host)
        assertEquals(13389, r2.endpoint.port)
    }

    @Test
    fun parsesNgrokPlayitFrpTailscaleAndStripsPrefixes() {
        val ngrok = HostParser.parse("tcp://0.tcp.ap.ngrok.io:12345") as HostParseResult.Valid
        assertEquals("0.tcp.ap.ngrok.io", ngrok.endpoint.host)
        assertEquals(12345, ngrok.endpoint.port)

        val playit = HostParser.parse("rdp://example.gl.at.ply.gg:45210/") as HostParseResult.Valid
        assertEquals("example.gl.at.ply.gg", playit.endpoint.host)
        assertEquals(45210, playit.endpoint.port)

        val httpCopied = HostParser.parse("  HTTP://frp.velx.id:7001/login ") as HostParseResult.Valid
        assertEquals("frp.velx.id", httpCopied.endpoint.host)
        assertEquals(7001, httpCopied.endpoint.port)

        val tailscale = HostParser.parse("workstation.tail1a2b3c.ts.net") as HostParseResult.Valid
        assertEquals("workstation.tail1a2b3c.ts.net", tailscale.endpoint.host)
        assertEquals(3389, tailscale.endpoint.port)
    }

    @Test
    fun parsesIpv6Formats() {
        val bracketedWithPort = HostParser.parse("rdp://[2001:db8::1]:3390") as HostParseResult.Valid
        assertEquals("2001:db8::1", bracketedWithPort.endpoint.host)
        assertEquals(3390, bracketedWithPort.endpoint.port)
        assertTrue(bracketedWithPort.endpoint.isIpv6)
        assertEquals("[2001:db8::1]:3390", bracketedWithPort.endpoint.displayAddress())

        val bracketedNoPort = HostParser.parse("[::1]") as HostParseResult.Valid
        assertEquals("::1", bracketedNoPort.endpoint.host)
        assertEquals(3389, bracketedNoPort.endpoint.port)

        val rawTailscaleIpv6 = HostParser.parse("fd7a:115c:a1e0::ab12:cd34") as HostParseResult.Valid
        assertEquals("fd7a:115c:a1e0::ab12:cd34", rawTailscaleIpv6.endpoint.host)
        assertEquals(3389, rawTailscaleIpv6.endpoint.port)
        assertTrue(rawTailscaleIpv6.endpoint.isIpv6)
    }

    @Test
    fun rejectsInvalidInputs() {
        assertTrue(HostParser.parse("") is HostParseResult.Invalid)
        assertTrue(HostParser.parse("   ") is HostParseResult.Invalid)
        assertTrue(HostParser.parse("192.168.1.1:0") is HostParseResult.Invalid)
        assertTrue(HostParser.parse("192.168.1.1:70000") is HostParseResult.Invalid)
        assertTrue(HostParser.parse("192.168.1.1:abc") is HostParseResult.Invalid)
        assertTrue(HostParser.parse("[2001:db8::1:3389") is HostParseResult.Invalid)
    }
}
