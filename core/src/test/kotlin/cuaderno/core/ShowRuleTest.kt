package cuaderno.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowRuleTest {
    private val a = Page("a", 595f, 842f, Paper.GRID, emptyList())
    private val b = Page("b", 595f, 842f, Paper.GRID, emptyList())
    private fun at(index: Int, page: Page, total: Int = 3) = ShowRule.Shown("nb", index, total, page)

    @Test fun writingUploadsTwentySecondsAfterTheLastChange() {
        val rule = ShowRule()
        val first = at(0, a)
        rule.changed(first, 0)
        assertNull(rule.due(19_999))
        val later = at(0, a.with(emptyList()))   // another stroke: a new page object
        rule.changed(later, 10_000)
        assertNull("the wait starts again with each change", rule.due(29_999))
        assertSame(later, rule.due(30_000))
        rule.sent(later)
        assertFalse(rule.pending)
        assertNull("nothing new, nothing more", rule.due(100_000))
    }

    @Test fun leafingThroughUploadsNothingStayingUploadsAfterFiveSeconds() {
        val rule = ShowRule()
        rule.turned(at(0, a), 0)
        rule.turned(at(1, b), 1_000)
        rule.turned(at(2, a), 2_000)
        assertNull(rule.due(6_999))
        assertEquals(2, rule.due(7_000)!!.index)
    }

    @Test fun backToThePageClaudeAlreadyHasUploadsNothing() {
        val rule = ShowRule()
        val p0 = at(0, a)
        rule.turned(p0, 0); rule.sent(rule.due(5_000)!!)
        rule.turned(at(1, b), 6_000)
        rule.turned(at(0, a), 7_000)
        assertFalse(rule.pending)
        assertNull(rule.dueAt)
    }

    @Test fun leavingSendsWhatIsPendingAtOnce() {
        val rule = ShowRule()
        val p = at(0, a)
        rule.changed(p, 0)
        assertSame(p, rule.leaving())
        assertNull(rule.dueAt)
        rule.sent(p)
        assertNull("nothing pending, nothing on leaving", rule.leaving())
    }

    @Test fun aFailureWaitsForTheNextMomentNeverRetriesAlone() {
        val rule = ShowRule()
        val p = at(0, a)
        rule.changed(p, 0)
        assertSame(p, rule.due(20_000))
        rule.failed()
        assertTrue(rule.pending)
        assertNull("no retry by the clock", rule.due(1_000_000))
        assertSame("leaving tries again", p, rule.leaving())
    }

    @Test fun aPageAddedChangesWhatClaudeSees() {
        val rule = ShowRule()
        val p = at(0, a, total = 3)
        rule.changed(p, 0); rule.sent(rule.due(20_000)!!)
        rule.changed(at(0, a, total = 4), 21_000)   // "pág. 1 de 4" now
        assertTrue(rule.pending)
    }

    @Test fun resetSendsThePageInViewAgain() {
        val rule = ShowRule()
        val p = at(0, a)
        rule.changed(p, 0); rule.sent(rule.due(20_000)!!)
        rule.reset()
        assertSame(p, rule.leaving())
    }
}
