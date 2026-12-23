package app.atracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckerTest {
    private val notes = "Build 12 from commit abc1234. What's new: Adult results. 80 unit tests passed."
    @Test fun newerBuildIsOffered() { val u = UpdateChecker.parse(notes, 9)!!; assertEquals(12, u.build); assertEquals(UpdateChecker.DOWNLOAD_URL, u.downloadUrl) }
    @Test fun sameOrOlderBuildIsNot() { assertNull(UpdateChecker.parse(notes, 12)); assertNull(UpdateChecker.parse(notes, 40)) }
    @Test fun unreadableNotesAreIgnored() { assertNull(UpdateChecker.parse("nothing here", 1)) }
}
