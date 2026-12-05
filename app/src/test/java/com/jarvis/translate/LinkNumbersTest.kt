package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class LinkNumbersTest {
    @Test fun acceptsFormattedSyntheticNumbers(){val p=LinkNumbers.validate("+44 7700 900123","+593 99 000 0000")!!;assertEquals("447700900123",p.uk);assertEquals("593990000000",p.ec)}
    @Test fun pairOrderDoesNotMatter(){val p=LinkNumbers.parsePair("+593 99 000 0000\n+44 7700 900123")!!;assertEquals("447700900123",p.uk);assertEquals("593990000000",p.ec)}
    @Test fun rejectsWrongSlotOrExtraContent(){assertNull(LinkNumbers.validate("+593990000000",""));assertNull(LinkNumbers.parsePair("+447700900123\n+593990000000\nextra"));assertNull(LinkNumbers.parsePair("+447700900123\n+447700900124"));assertNull(LinkNumbers.validate("abc",""))}
    @Test fun optionalSlotsAndMaskedLabel(){assertEquals(LinkNumbers.Presets(),LinkNumbers.validate("",""));assertNull(LinkNumbers.validate("+4477",""));assertEquals("+44 •••• 0123",LinkNumbers.mask("447700900123"))}
    @Test fun copyRejectsMissingOrInvalidCode(){assertEquals("ABCDEFGH",LinkCodeClipboard.value("ABCDEFGH"));assertNull(LinkCodeClipboard.value(null));assertNull(LinkCodeClipboard.value("ABCD-EFGH"));assertNull(LinkCodeClipboard.value(""))}
}
