package app.voicetranscriber.core

import app.voicetranscriber.core.text.ColognePhonetics
import app.voicetranscriber.core.text.CorrectionKind
import app.voicetranscriber.core.text.DictionaryCorrector
import app.voicetranscriber.core.text.DictionaryTerm
import app.voicetranscriber.core.text.Tokens
import app.voicetranscriber.core.text.WordDiff
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextTest {

    @Test fun colognePhoneticsKnownValues() {
        assertEquals("65752682", ColognePhonetics.encode("Müller-Lüdenscheidt"))
        assertEquals("3412", ColognePhonetics.encode("Wikipedia"))
        assertEquals("67", ColognePhonetics.encode("Meier"))
        assertEquals("67", ColognePhonetics.encode("Mayer"))
        assertEquals("67", ColognePhonetics.encode("Maier"))
    }

    @Test fun diffMarksChangedWordsIgnoringCaseAndPunctuation() {
        val d = WordDiff.diff("Hallo Anna, wie geht es dir?", "hallo Anna wie geht's dir heute?")
        assertEquals(listOf(false, false, false, true, true, false), d.left.map { it.changed })
        assertEquals(listOf(false, false, false, true, false, true), d.right.map { it.changed })
        assertTrue(d.similarity in 0.6..0.8)
    }

    @Test fun identicalTextsHaveNoChanges() {
        val d = WordDiff.diff("Das ist ein Test.", "Das ist ein Test.")
        assertTrue(d.left.none { it.changed } && d.right.none { it.changed })
        assertEquals(1.0, d.similarity)
    }

    @Test fun diffAgainstReferenceForThreeTexts() {
        val res = WordDiff.diffAgainstReference(listOf("a b c", "a x c", "a b c d"))
        assertEquals(listOf(false, true, false), res[0].map { it.changed })
        assertEquals(listOf(false, true, false), res[1].map { it.changed })
        assertEquals(listOf(false, false, false, true), res[2].map { it.changed })
    }

    @Test fun tidySpacingOnlyTouchesWhitespace() {
        assertEquals("Hallo Anna. Ich bin im Büro, kannst du kommen? Danke!", Tokens.tidySpacing("Hallo Anna . Ich bin im Büro , kannst du kommen ? Danke !"))
        assertEquals("Version 2.5 ist da", Tokens.tidySpacing("Version 2.5 ist da"))
        assertEquals("Uhrzeit 7:30 passt.", Tokens.tidySpacing("Uhrzeit 7:30 passt ."))
    }

    @Test fun joinSegmentsCleansSpacing() {
        assertEquals("Hallo Welt. Wie geht's?", Tokens.joinSegments(listOf(" Hallo Welt. ", "", "Wie  geht's? ")))
    }

    private val corrector = DictionaryCorrector(
        listOf(
            DictionaryTerm("Meyer"),
            DictionaryTerm("ChatGPT"),
            DictionaryTerm("Tingeltangel", variants = listOf("Tingel Tangel")),
            DictionaryTerm("Kubernetes", variants = listOf("Cooper Netties")),
            DictionaryTerm("Schwäbisch Hall"),
        )
    )

    @Test fun explicitVariantIsReplaced() {
        val r = corrector.correct("Wir treffen uns im Tingel Tangel um acht.")
        assertEquals("Wir treffen uns im Tingeltangel um acht.", r.correctedText)
        assertEquals(CorrectionKind.VARIANT, r.corrections.single().kind)
        assertEquals("Tingel Tangel", r.corrections.single().original)
    }

    @Test fun spellingOnlyDifference() {
        val r = corrector.correct("Frag doch mal chat gpt dazu.")
        assertEquals("Frag doch mal ChatGPT dazu.", r.correctedText)
        assertEquals(CorrectionKind.SPELLING, r.corrections.single().kind)
    }

    @Test fun phoneticMatchOfName() {
        val r = corrector.correct("Herr Meier ruft dich morgen an.")
        assertEquals("Herr Meyer ruft dich morgen an.", r.correctedText)
        assertEquals(CorrectionKind.PHONETIC, r.corrections.single().kind)
    }

    @Test fun commonWordsAreNeverReplaced() {
        // "mehr" and "mir" sound a bit like "Meyer" but are ordinary words.
        val text = "Ich will mehr Zeit, sag mir Bescheid."
        val r = corrector.correct(text)
        assertEquals(text, r.correctedText)
        assertTrue(r.corrections.isEmpty())
    }

    @Test fun dissimilarWordsAreNotReplaced() {
        val text = "Die Kabine ist frei und der Nebel ist dicht."
        assertEquals(text, corrector.correct(text).correctedText)
    }

    @Test fun multiWordTermAndPunctuationBoundary() {
        val r = corrector.correct("Er wohnt in schwäbisch hall. Schwäbisch, Hall und so.")
        assertEquals("Er wohnt in Schwäbisch Hall. Schwäbisch, Hall und so.", r.correctedText)
        assertEquals(1, r.corrections.size)
    }

    @Test fun correctionsReferToOriginalPositions() {
        val text = "Cooper Netties und Meier."
        val r = corrector.correct(text)
        assertEquals("Kubernetes und Meyer.", r.correctedText)
        for (c in r.corrections) assertEquals(c.original, text.substring(c.start, c.end))
    }

    @Test fun emptyDictionaryChangesNothing() {
        val r = DictionaryCorrector(emptyList()).correct("Meier")
        assertEquals("Meier", r.correctedText)
    }
}
