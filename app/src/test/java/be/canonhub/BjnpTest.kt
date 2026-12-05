package be.canonhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lecture des réponses BJNP (identifiant IEEE 1284, état XML) et trames entretien. */
class BjnpTest {
    @Test fun fieldsSkipEmpty() = assertEquals(
        listOf("MFG" to "Canon", "MDL" to "G3000 series"),
        Bjnp.fields("MFG:Canon;MDL:G3000 series;CMD:;;")
    )

    @Test fun tagFound() = assertEquals("idle", Bjnp.tag("<a><ivec:status>idle</ivec:status></a>", "ivec:status"))

    @Test fun tagMissing() = assertEquals("", Bjnp.tag("<a/>", "ivec:status"))

    @Test fun readableFull() = assertEquals(
        "printing · paper_out · BST 00 · DJS 12",
        Bjnp.readable("<ivec:status>printing</ivec:status><ivec:status_detail>paper_out</ivec:status_detail>" +
            "<cijn:ReadData>BST:00;DJS:12</cijn:ReadData>")
    )

    @Test fun readableEmpty() = assertEquals("?", Bjnp.readable(""))

    @Test fun toolPayloadFramed() {
        for (t in Tool.values()) {
            val p = String(CanonTools.payload(t), Charsets.ISO_8859_1)
            assertTrue("BJL absent : $t", "BJLSTART\n" in p && "\nBJLEND\n" in p)
            assertTrue("fin de travail absente : $t", p.endsWith("</cmd>") && "EndJob" in p)
        }
    }

    @Test fun wireHeader() {
        val h = BjnpWire.header(2, 0x21, 5, 0x1234, 100)
        assertEquals("BJNP", String(h, 0, 4))
        assertEquals(2, h[4].toInt()); assertEquals(0x21, h[5].toInt())
        assertEquals(5, BjnpWire.u16(h, 8)); assertEquals(0x1234, BjnpWire.u16(h, 10))
        assertEquals(100, java.nio.ByteBuffer.wrap(h, 12, 4).int)
    }

    @Test fun wireFieldTruncated() {
        val f = BjnpWire.field("x".repeat(100), 64)
        assertEquals(64, f.size)
        assertEquals(0, f[62].toInt()); assertEquals(0, f[63].toInt())
    }
}
