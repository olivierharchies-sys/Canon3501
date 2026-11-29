package be.canonhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/** Fonctions sans Android : plages de pages, publipostage CSV, états d'imprimante. */
class PureTest {
    @Test fun rangeAll() = assertEquals(listOf(0, 1, 2), Gutenprint.parseRange("", 3))

    @Test fun rangeMixed() = assertEquals(listOf(0, 1, 2, 4), Gutenprint.parseRange("1-3, 5", 10))

    @Test fun rangeOpenEnd() = assertEquals(listOf(7, 8, 9), Gutenprint.parseRange("8-", 10))

    @Test fun rangeOutside() = assertEquals(listOf(1), Gutenprint.parseRange("2, 40", 5))

    @Test(expected = IOException::class) fun rangeInvalid() { Gutenprint.parseRange("a-b", 5) }

    @Test fun sequenceCollate() =
        assertEquals(listOf(0, 1, 0, 1), Gutenprint.sequence(Gutenprint.Job(copies = 2, collate = true), 2))

    @Test fun sequenceGrouped() =
        assertEquals(listOf(0, 0, 1, 1), Gutenprint.sequence(Gutenprint.Job(copies = 2, collate = false), 2))

    @Test fun csvHeader() {
        val l = Csv.parse("Prénom;Nom;Adresse;CP;Ville\nAnne;Dupont;Rue Haute 3;1000;Bruxelles\n")
        assertEquals(1, l.size)
        assertEquals("Anne Dupont", l[0].name)
        assertEquals(listOf("Anne Dupont", "Rue Haute 3", "1000 Bruxelles"), l[0].lines())
    }

    @Test fun csvNoHeaderQuoted() {
        val l = Csv.parse("\"Martin, Paul\",Place 1,4000,Liège,Belgique")
        assertEquals("Martin, Paul", l[0].name)
        assertEquals("Belgique", l[0].country)
    }

    @Test fun sizeEst() {
        assertEquals(1000L, SizeEst.extrapolate(1000, 100, 100, true))
        assertEquals(0L, SizeEst.extrapolate(1000, 0, 100, false))
        assertEquals("500 o", SizeEst.label(500))
    }

    @Test fun problems() {
        assertEquals("bourrage papier", PrintWatch.problem("error", "paper jam"))
        assertEquals("plus de papier", PrintWatch.problem("error", "nopaper"))
        assertNull(PrintWatch.problem("idle", ""))
    }
}
