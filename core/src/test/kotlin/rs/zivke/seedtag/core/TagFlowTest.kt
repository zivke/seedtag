// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tag flow, driven as the app drives it: the user starts a scan, the NFC thread claims it,
 * reports steps and a result. No tag, no Android: [tap] stands in for a tag touching the phone.
 */
class TagFlowTest {

    /** The 24-word vector's text: a real v1 backup (of a throwaway seed). */
    private val text = javaClass.getResource("/seedtag-v1-vectors.tsv")!!.readText().lines().first().split("\t")[4]
    private val sealed = Sealed(text, "297a46bd")
    private val target = OverwriteTarget(byteArrayOf(4, 1, 2, 3, 4, 5, 6), byteArrayOf(1, 2, 3))
    private val usable = TagCheck(supported = true, ndef = true, capacity = 137)
    private val reading = TagStep("Reading the tag")

    /** What the effects were, by kind, to compare in one line. */
    private val TagFlow.Next.buzzes get() = effects.filterIsInstance<TagEffect.Buzz>().map { it.haptic }
    private val TagFlow.Next.notices get() = effects.filterIsInstance<TagEffect.Notify>().map { it.notice }

    /** A tag touches the phone: the NFC thread claims the pending scan, reports its first step, then [result]. */
    private fun TagFlow.Next.tap(result: TagResult): TagFlow.Next {
        val p = checkNotNull(flow.pending) { "no scan pending" }
        val working = flow.claimed(p).flow.working(p, reading)
        val done = working.flow.handle(p, result)
        return TagFlow.Next(done.flow, working.effects + done.effects)
    }

    /** The scan the NFC thread is busy with, for results that arrive after something else happened. */
    private fun TagFlow.Next.claim(): Pair<Pending, TagFlow> {
        val p = flow.pending!!
        return p to flow.claimed(p).flow.working(p, reading).flow
    }

    /** Another app on the screen (board F23): refused in the prompt, and the scan stays as it was. */
    @Test
    fun aSharedScreenIsRefusedInThePrompt() {
        val armed = TagFlow().scanToCheck().tap(TagResult.Checked(usable)).flow.write(sealed, guard)
        assertTrue(armed.flow.waitsToWrite)
        val refused = armed.flow.notShared("Not now.")
        assertEquals("Not now.", refused.flow.prompt!!.error)
        assertEquals(armed.flow.prompt!!.title, refused.flow.prompt!!.title)
        assertSame(armed.flow.pending, refused.flow.pending)
        assertEquals(listOf(Haptic.Failure), refused.buzzes)
        // The same scan then writes, and nothing of the refusal is left.
        val written = refused.tap(TagResult.Written(text, Rest.Cleared))
        assertNull(written.flow.prompt!!.error)
        assertTrue(TagEffect.BackupWritten in written.effects)
        // A scan that only reads isn't refused, and with no scan waiting (canceled meanwhile) nothing happens.
        for (f in listOf(TagFlow().scanToCheck().flow, TagFlow())) {
            assertFalse(f.waitsToWrite)
            val same = f.notShared("Not now.")
            assertEquals(f, same.flow)
            assertTrue(same.effects.isEmpty())
        }
    }

    @Test
    fun checkFindsAUsableTag() {
        val armed = TagFlow().scanToCheck()
        assertEquals(TagRequest.Check, armed.flow.pending!!.request)
        assertEquals("Hold the tag you'll use to the back of the phone", armed.flow.prompt!!.title)
        val done = armed.tap(TagResult.Checked(usable))
        assertEquals(listOf(Haptic.Detected, Haptic.Success), done.buzzes)
        assertEquals(usable, done.flow.tagCheck)
        assertNull(done.flow.pending)
        assertNull(done.flow.prompt)
        // A Classic tag, or one too small, buzzes as a failure.
        assertEquals(Haptic.Failure, armed.tap(TagResult.Checked(usable.copy(classic = true))).buzzes.last())
        assertEquals(Haptic.Failure, armed.tap(TagResult.Checked(usable.copy(capacity = 40))).buzzes.last())
    }

    @Test
    fun aFailedTapStaysArmed() {
        val armed = TagFlow().scanToCheck()
        val failed = armed.tap(TagResult.Failed("The tag moved away too early."))
        assertEquals(armed.flow.pending, failed.flow.pending)
        assertEquals("The tag moved away too early.", failed.flow.prompt!!.error)
        assertNull(failed.flow.prompt!!.working)
        assertEquals(Haptic.Failure, failed.buzzes.last())
        // The next tap goes through, and its step clears the error.
        val p = failed.flow.pending!!
        assertNull(failed.flow.claimed(p).flow.working(p, reading).flow.prompt!!.error)
        // A technical detail goes with the error, and with it.
        val detailed =
            armed.tap(TagResult.Failed("Communication with the tag failed. Try again.", detail = "IOException"))
        assertEquals("IOException", detailed.flow.prompt!!.detail)
        val q = detailed.flow.pending!!
        assertNull(detailed.flow.claimed(q).flow.working(q, reading).flow.prompt!!.detail)
        assertEquals(usable, failed.tap(TagResult.Checked(usable)).flow.tagCheck)
    }

    @Test
    fun resultsThatOnlyAskAreDroppedOnceStale() {
        val (p, busy) = TagFlow().scanToCheck().claim()
        val canceled = busy.cancel().flow
        for (r in listOf(
            TagResult.Checked(usable),
            TagResult.Failed("x"),
            TagResult.NotEmpty(null, target),
            TagResult.AlreadyReadOnly(false),
            TagResult.CantMakeReadOnly,
            TagResult.Inspected(EraseCheck(true, true, true, TagContent.Other, 137, null, target)),
            TagResult.Read(text),
            TagResult.RestCleared(Rest.Interrupted),
        )) {
            val next = canceled.handle(p, r)
            assertSame(r.toString(), canceled, next.flow)
            assertEquals(r.toString(), emptyList<TagEffect>(), next.effects)
        }
        // Steps of a canceled scan don't bring its prompt back.
        assertSame(canceled, canceled.working(p, reading).flow)
    }

    private val guard = Guard(ByteArray(32) { (it + 1).toByte() })
    private val ntag = TagInfo(NtagIdentity(NtagChip.Ntag213, genuine = true))
    private val notNxp = TagInfo(NtagIdentity(NtagChip.Ntag213, genuine = false))
    private val TagFlow.Next.finish get() = flow.pending!!.request as TagRequest.Finish

    @Test
    fun writeThenTheLastTapChecksAndProtects() {
        val armed = TagFlow().scanToCheck().tap(TagResult.Checked(usable)).flow.write(sealed, guard)
        assertEquals(TagRequest.Write(text, guard = guard), armed.flow.pending!!.request)
        assertEquals(Stage(listOf("Write", "Protect", "Test"), 0), armed.flow.prompt!!.stage)
        val written = armed.tap(TagResult.Written(text, Rest.Cleared))
        assertEquals(listOf(Haptic.Detected, Haptic.Tick), written.buzzes)
        assertTrue(TagEffect.BackupWritten in written.effects)
        with(written.flow) {
            assertEquals("297a46bd", backupFingerprint)
            assertEquals(text, writtenText)
            assertEquals(text, lockTarget)
            assertEquals(Rest.Cleared, backupRest)
            assertNull(toWrite)
            assertEquals(usable, tagCheck)
            assertNull(backupGuarded) // not checked yet
            assertEquals(Purpose.BackupCheck, pending!!.purpose)
            assertEquals(
                "Written. Take the tag away, then hold the tag to the phone again. SeedTag checks the backup and " +
                    "protects the tag.",
                prompt!!.title,
            )
            assertEquals(Stage(listOf("Write", "Protect", "Test"), 1), prompt!!.stage)
        }
        assertEquals(text, written.finish.expected)
        assertSame(guard, written.finish.guard)
        // A tap that fails stays armed with the same request: the next one starts from what the chip holds.
        val failed = written.tap(TagResult.Failed("The tag moved away too early."))
        assertSame(written.finish, failed.finish)
        val done = failed.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared))
        assertEquals(Haptic.Success, done.buzzes.last())
        assertEquals(Guarded.Protected, done.flow.backupGuarded)
        assertNull(done.flow.pending)
        assertNull(done.flow.prompt)
        assertTrue(done.notices.isEmpty())
        // Not protected: a tick, and Done says why; the old data after it as this tap found it.
        for (g in listOf(Guarded.NotPossible, Guarded.NotEnforced, Guarded.NotEnforcedOn)) {
            val other = written.tap(TagResult.BackupChecked(g, Rest.NotPossible))
            assertEquals(Haptic.Tick, other.buzzes.last())
            assertEquals(g, other.flow.backupGuarded)
            assertEquals(Rest.NotPossible, other.flow.backupRest)
        }
        // The last tap of a backup started over meanwhile doesn't describe the new one.
        val (p, busy) = written.claim()
        val over = busy.startOver().flow.handle(p, TagResult.BackupChecked(Guarded.Protected, Rest.Cleared))
        assertNull(over.flow.backupGuarded)
    }

    @Test
    fun aProtectedBackupIsReplacedWithItsPassword() {
        val protectedBackup = usable.copy(
            content = TagContent.Backup,
            text = text,
            chip = TagInfo(NtagIdentity(NtagChip.Ntag213, genuine = true), Protection.Write),
        )
        assertTrue(protectedBackup.replaceable)
        assertTrue(!protectedBackup.copy(content = TagContent.Other).replaceable)
        assertTrue(
            !protectedBackup.copy(
                chip = TagInfo(NtagIdentity(NtagChip.Ntag213, genuine = true), Protection.ReadWrite),
            ).replaceable,
        )
        val unlock = ByteArray(32) { 7 }
        val checked = TagFlow().scanToCheck().tap(TagResult.Checked(protectedBackup)).flow
        // Only for a tag that can be replaced.
        assertNull(TagFlow().scanToCheck().tap(TagResult.Checked(usable)).flow.unlocked(unlock).flow.unlock)
        val unlocked = checked.unlocked(unlock).flow
        assertSame(unlock, unlocked.unlock)
        // The write carries it, and so does the overwrite the user confirms; a copy never does.
        val write = unlocked.write(sealed, guard)
        assertSame(unlock, (write.flow.pending!!.request as TagRequest.Write).unlock)
        val over = write.tap(TagResult.NotEmpty(text, target)).flow.overwrite()
        assertSame(unlock, (over.flow.pending!!.request as TagRequest.Write).unlock)
        assertNull((unlocked.copyTo(sealed).flow.pending!!.request as TagRequest.Write).unlock)
        // Written: the old backup is gone, and so is its secret. Another tag, a wipe or leaving Back up: gone too.
        assertNull(over.tap(TagResult.Written(text, Rest.Cleared)).flow.unlock)
        for (f in listOf(
            unlocked.checkAnotherTag(),
            unlocked.scanToCheck(),
            unlocked.wiped(),
            unlocked.forgetGuard(),
            unlocked.startOver(),
        )) {
            assertNull(f.flow.unlock)
        }
    }

    @Test
    fun overwriteKeepsTheGuard() {
        val asked = TagFlow().write(sealed, guard).tap(TagResult.NotEmpty(text, target))
        assertEquals(TagRequest.Write(text, target, guard), asked.flow.overwrite().flow.pending!!.request)
    }

    @Test
    fun overwriteOnlyTheTagAskedAbout() {
        val asked = TagFlow().write(sealed).tap(TagResult.NotEmpty(text, target))
        assertEquals(listOf(TagNotice.ConfirmOverwrite(looksLikeSeedTag = true)), asked.notices)
        assertNull(asked.flow.prompt)
        assertEquals(
            listOf(TagNotice.ConfirmOverwrite(looksLikeSeedTag = false)),
            TagFlow().write(sealed).tap(TagResult.NotEmpty("https://example.com", target)).notices,
        )
        val again = asked.flow.overwrite()
        assertEquals(TagRequest.Write(text, target), again.flow.pending!!.request)
        assertEquals("Hold the same tag again to overwrite it", again.flow.prompt!!.title)
        // Nothing to overwrite with, or no tag asked about: nothing happens.
        val nothing = asked.flow.copy(toWrite = null)
        assertSame(nothing, nothing.overwrite().flow)
        assertNull(TagFlow().write(sealed).flow.copy(pending = null).overwrite().flow.pending)
    }

    @Test
    fun aBlankTagIsCheckedOnTheLastTapToo() {
        val first = TagFlow().write(sealed, guard).tap(TagResult.WrittenUnchecked(text))
        assertEquals(Haptic.Tick, first.buzzes.last())
        assertTrue(TagEffect.BackupWritten in first.effects)
        assertEquals(text, first.flow.writtenText)
        assertNull(first.flow.backupRest)
        assertEquals(text, first.finish.expected)
        assertEquals(Rest.Cleared, first.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow.backupRest)
    }

    @Test
    fun writesThatHappenedAreTakenEvenAfterCancel() {
        // Canceled while the tag was written: Done, without the last tap; Done's *Check the tag* arms it.
        for (r in listOf(TagResult.WrittenUnchecked(text), TagResult.Written(text, Rest.Cleared))) {
            val (p, busy) = TagFlow().write(sealed, guard).claim()
            val late = busy.cancel().flow.handle(p, r)
            assertTrue(TagEffect.BackupWritten in late.effects)
            assertTrue(late.notices.isEmpty())
            assertNull(late.flow.pending)
            assertNull(late.flow.prompt)
            val check = late.flow.checkBackup()
            assertEquals(Purpose.BackupCheck, check.flow.pending!!.purpose)
            assertSame(guard, check.finish.guard)
        }
        // A backup written after Cancel is still the backup, but a newer scan's prompt stays open.
        val (q, busy2) = TagFlow().write(sealed).claim()
        val newer = busy2.cancel().flow.scanToRead(reveal = false).flow
        val written = newer.handle(q, TagResult.Written(text, Rest.Cleared))
        assertEquals("297a46bd", written.flow.backupFingerprint)
        assertEquals(newer.prompt, written.flow.prompt)
        assertEquals(newer.pending, written.flow.pending)
        assertTrue(TagEffect.BackupWritten in written.effects)
        // A last tap that may have switched protection on is taken after Cancel too.
        val (f, finishing) = TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared)).claim()
        assertEquals(
            Guarded.Protected,
            finishing.cancel().flow
                .handle(f, TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow.backupGuarded,
        )
        // Nothing written: nothing to check.
        assertNull(TagFlow().checkBackup().flow.pending)
    }

    @Test
    fun withoutItsPasswordTheLastTapCantProtect() {
        // Protection was wanted, but the app wiped its password before the last tap: not protected yet.
        val (p, busy) = TagFlow().write(sealed, guard).claim()
        val wiped = busy.cancel().flow.handle(p, TagResult.Written(text, Rest.Cleared)).flow.wiped().flow
        assertNull(wiped.guard)
        val check = wiped.checkBackup()
        assertNull(check.finish.guard)
        assertEquals(
            Guarded.NotYet,
            check.tap(TagResult.BackupChecked(Guarded.Declined, Rest.Cleared)).flow.backupGuarded,
        )
        // The same after leaving Back up, which forgets it: for the backup and for a copy.
        val left =
            TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared)).flow
                .cancel().flow.forgetGuard().flow
        assertEquals(
            Guarded.NotYet,
            left.checkBackup().tap(TagResult.BackupChecked(Guarded.Declined, Rest.Cleared)).flow.backupGuarded,
        )
        val copy = left.copyTo(sealed).tap(TagResult.Written(text, Rest.Cleared))
        assertNull(copy.finish.guard)
        assertEquals(
            listOf(TagNotice.CopyWritten(text, Rest.Cleared, Guarded.NotYet)),
            copy.tap(TagResult.BackupChecked(Guarded.Declined, Rest.Cleared)).notices,
        )
        // Switched off on purpose: left unprotected, as chosen.
        val off = TagFlow().write(sealed).tap(TagResult.Written(text, Rest.Cleared))
        assertNull(off.finish.guard)
        assertEquals(
            Guarded.Declined,
            off.tap(TagResult.BackupChecked(Guarded.Declined, Rest.Cleared)).flow.backupGuarded,
        )
    }

    @Test
    fun anotherMakersChipIsAskedAboutAtTheFirstScan() {
        val check = usable.copy(chip = notNxp)
        val asked = TagFlow().scanToCheck().tap(TagResult.Checked(check))
        assertEquals(listOf(TagNotice.ConfirmUnprotected(NtagChip.Ntag213)), asked.notices)
        assertEquals(Haptic.Failure, asked.buzzes.last())
        assertEquals(check, asked.flow.tagCheck)
        // Protect it: the write carries the answer.
        val yes = asked.flow.protectAnyway().flow.write(sealed, guard)
        assertEquals(Guard(guard.secret, otherMaker = true), (yes.flow.pending!!.request as TagRequest.Write).guard)
        // Leave it unprotected: no guard for this tag, its last tap leaves it as it is; a copy is still protected.
        val no = asked.flow.leaveUnprotected().flow.write(sealed, guard)
        assertNull((no.flow.pending!!.request as TagRequest.Write).guard)
        val written = no.tap(TagResult.Written(text, Rest.Cleared))
        assertNull(written.finish.guard)
        assertEquals(
            Guarded.Declined,
            written.tap(TagResult.BackupChecked(Guarded.Declined, Rest.Cleared)).flow.backupGuarded,
        )
        assertEquals(guard, (written.flow.copyTo(sealed).flow.pending!!.request as TagRequest.Write).guard)
        assertNull(written.flow.checkBackup().finish.guard)
        // NXP's own chip, or one that can't take protection: no question. Another tag: the answer goes.
        assertTrue(TagFlow().scanToCheck().tap(TagResult.Checked(usable.copy(chip = ntag))).notices.isEmpty())
        assertTrue(TagFlow().scanToCheck().tap(TagResult.Checked(usable)).notices.isEmpty())
        assertNull(asked.flow.leaveUnprotected().flow.checkAnotherTag().flow.otherMakerAnswer)
        assertNull(asked.flow.protectAnyway().flow.scanToCheck().flow.otherMakerAnswer)
    }

    @Test
    fun theLastTapAsksAboutAChipNotSeenBefore() {
        val written = TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared))
        val asked = written.tap(TagResult.OtherMaker(NtagChip.Ntag215))
        assertEquals(listOf(TagNotice.ConfirmUnprotected(NtagChip.Ntag215)), asked.notices)
        assertNull(asked.flow.pending)
        val again = asked.flow.protectAnyway()
        assertEquals(Guard(guard.secret, otherMaker = true), again.finish.guard)
        assertEquals(Purpose.BackupCheck, again.flow.pending!!.purpose)
        assertNull(again.flow.finishing)
        val left = asked.flow.leaveUnprotected()
        assertEquals(Guarded.Declined, left.flow.backupGuarded)
        assertNull(left.flow.pending)
        assertNull(left.flow.finishing)
        // For a copy, its notice says so.
        val copyAsked = written.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow.copyTo(sealed)
            .tap(TagResult.Written(text, Rest.Cleared)).tap(TagResult.OtherMaker(NtagChip.Ntag215))
        assertEquals(Purpose.CopyCheck, copyAsked.flow.protectAnyway().flow.pending!!.purpose)
        assertEquals(
            listOf(TagNotice.CopyWritten(text, Rest.Cleared, Guarded.Declined)),
            copyAsked.flow.leaveUnprotected().notices,
        )
    }

    @Test
    fun clearingTheRest() {
        val done = TagFlow().write(sealed).tap(TagResult.Written(text, Rest.Interrupted)).flow
        val armed = done.clearRest()
        assertEquals(TagRequest.ClearRest(text), armed.flow.pending!!.request)
        val moved = armed.tap(TagResult.RestCleared(Rest.Interrupted))
        assertEquals(armed.flow.pending, moved.flow.pending)
        assertEquals("The tag moved away too early. Hold the tag still and try again.", moved.flow.prompt!!.error)
        assertEquals(Rest.Interrupted, moved.flow.backupRest)
        val cleared = moved.tap(TagResult.RestCleared(Rest.Cleared))
        assertEquals(Rest.Cleared, cleared.flow.backupRest)
        assertNull(cleared.flow.prompt)
        // Nothing written in this session: nothing to clear.
        assertNull(TagFlow().clearRest().flow.pending)
    }

    @Test
    fun verifyAndRestoreDecryptWhatTheyRead() {
        val verify = TagFlow().scanToRead(reveal = false)
        assertEquals(Purpose.Verify, verify.flow.pending!!.purpose)
        val read = verify.tap(TagResult.Read(text, listOf("a language code other than en")))
        assertEquals(
            listOf(TagEffect.Decrypt(text, false, listOf("a language code other than en"))),
            read.effects.drop(1),
        )
        assertNull(read.flow.prompt)
        assertNull(read.flow.lockTarget) // only once it's decrypted
        val restore = TagFlow().scanToRead(reveal = true)
        assertEquals(Purpose.Restore, restore.flow.pending!!.purpose)
        assertEquals(TagEffect.Decrypt(text, true, emptyList()), restore.tap(TagResult.Read(text)).effects.last())
    }

    @Test
    fun verifyAsksForTheChipRestoreDoesnt() {
        assertEquals(TagRequest.Read(withInfo = true), TagFlow().scanToRead(reveal = false).flow.pending!!.request)
        assertEquals(TagRequest.Read(withInfo = false), TagFlow().scanToRead(reveal = true).flow.pending!!.request)
        val info = TagInfo(NtagIdentity(NtagChip.Ntag213, genuine = true), Protection.Write)
        val read = TagFlow().scanToRead(reveal = false).tap(TagResult.Read(text, info = info))
        assertEquals(TagEffect.Decrypt(text, false, emptyList(), info), read.effects.last())
    }

    private val secret = ByteArray(32) { it.toByte() }

    private val TagFlow.Next.protect get() = flow.pending!!.request as TagRequest.Protect

    @Test
    fun scansAfterAWriteOrReadAreBoundToThatTag() {
        // Board C3: the UID of the tag written to, or read, goes with every scan that follows.
        val original = "04a1b2c3d4e5f6"
        val copyUid = "04112233445566"
        val written = TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared, original))
        assertEquals(original, written.finish.uid)
        val done = written.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow
        assertEquals(original, done.checkBackup().finish.uid)
        assertEquals(original, (done.clearRest().flow.pending!!.request as TagRequest.ClearRest).uid)
        assertEquals(original, (done.lock().flow.pending!!.request as TagRequest.Lock).uid)
        assertEquals(original, done.protect(secret).protect.uid)
        assertEquals(original, done.protect(secret).tap(TagResult.ProtectSwitchedOn).protect.uid) // every tap
        assertEquals(original, done.testProtection(secret).protect.uid)
        assertEquals(original, (done.unprotect(secret).flow.pending!!.request as TagRequest.Unprotect).uid)
        // A copy's last scan takes the copy only, not the original with the same text; Done stays on the original.
        val copied = done.copyTo(sealed).tap(TagResult.Written(text, Rest.Cleared, copyUid))
        assertEquals(copyUid, copied.finish.uid)
        assertEquals(original, copied.flow.lockUid)
        assertEquals(original, copied.flow.writtenUid)
        // A blank tag formatted on the write tap: its check is bound too.
        assertEquals(copyUid, TagFlow().write(sealed).tap(TagResult.WrittenUnchecked(text, copyUid)).finish.uid)
        // Verify and Restore: the tag that was read.
        val read = TagFlow().scanToRead(reveal = false).tap(TagResult.Read(text, uid = copyUid))
        assertEquals(copyUid, (read.effects.last() as TagEffect.Decrypt).uid)
        assertEquals(
            copyUid,
            (TagFlow().opened(text, copyUid).flow.lock().flow.pending!!.request as TagRequest.Lock).uid,
        )
        // Starting over forgets both.
        val over = done.startOver().flow
        assertNull(over.writtenUid)
        assertNull(over.lockUid)
    }

    @Test
    fun tagUidAdmitsOnlyTheSameFixedUid() {
        assertTrue(TagUid.admits(null, "04a1b2c3d4e5f6")) // not bound
        assertTrue(TagUid.admits("04a1b2c3d4e5f6", "04a1b2c3d4e5f6"))
        assertFalse(TagUid.admits("04a1b2c3d4e5f6", "04112233445566"))
        assertFalse(TagUid.admits("04a1b2c3d4e5f6", ""))
        assertTrue(TagUid.admits("08a1b2c3", "08d4e5f6")) // random UIDs: only the content can tell
        assertTrue(TagUid.admits("", "04112233445566"))
        assertEquals("04a1ff", TagUid.hex(byteArrayOf(4, 0xA1.toByte(), -1)))
        assertEquals("", TagUid.hex(null))
    }

    @Test
    fun testProtectionProvesThePassword() {
        assertNull(TagFlow().testProtection(secret).flow.pending)
        val armed = TagFlow().opened(text).flow.testProtection(secret)
        assertEquals(Stage(listOf("Protect", "Test"), 1), armed.flow.prompt!!.stage)
        val done = armed.tap(TagResult.ProtectChecked(Guarded.Protected))
        assertTrue(TagEffect.ProtectionChanged(text, Protection.Write, proven = true) in done.effects)
        // Put right first (a switch-on cut short): one more scan tests it.
        assertEquals(Purpose.Protect, armed.tap(TagResult.ProtectSwitchedOn).flow.pending!!.purpose)
        // Someone else's password: a plain failure, nothing proven.
        assertTrue(armed.tap(TagResult.Failed("another password")).effects.none { it is TagEffect.ProtectionChanged })
    }

    private fun written(uid: String? = "04a1") =
        TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared, uid))

    @Test
    fun theLastTapsSwitchOnThenTest() {
        val on = written().tap(TagResult.BackupSwitchedOn(Rest.Cleared))
        assertEquals(listOf(Haptic.Detected, Haptic.Tick), on.buzzes)
        assertNull(on.flow.prompt!!.error)
        assertEquals(Stage(listOf("Write", "Protect", "Test"), 2), on.flow.prompt!!.stage)
        assertTrue(on.flow.prompt!!.title.startsWith("The backup is on the tag and checked. One last scan"))
        assertEquals(Guarded.Untested, on.flow.backupGuarded)
        assertEquals("04a1", on.finish.uid)
        assertSame(guard, on.finish.guard)
        assertEquals(0, on.finish.misses)
        // Not taken far enough away, twice: no error, counted.
        val once = on.tap(TagResult.ProbeTaken)
        val twice = once.tap(TagResult.ProbeTaken)
        assertEquals(1, once.finish.misses)
        assertEquals(2, twice.finish.misses)
        assertNull(twice.flow.prompt!!.error)
        assertEquals(Haptic.Tick, twice.buzzes.last())
        assertTrue(twice.flow.prompt!!.title.startsWith("The test has to run once more"))
        // Another tag, or this one pulled away, in between: an error, and the count stays.
        val other = once.tap(TagResult.Failed("another tag"))
        assertEquals(1, other.finish.misses)
        assertEquals("another tag", other.flow.prompt!!.error)
        // The settings had to be written again: what was tested before no longer counts.
        assertEquals(0, twice.tap(TagResult.BackupSwitchedOn(Rest.Cleared)).finish.misses)
        for (g in listOf(
            Guarded.Protected,
            Guarded.NotEnforced,
            Guarded.NotEnforcedOn,
            Guarded.Partly,
            Guarded.Untested,
        )) {
            val end = twice.tap(TagResult.BackupChecked(g, Rest.Cleared))
            assertEquals(g, end.flow.backupGuarded)
            assertNull(end.flow.pending)
        }
        // Without protection there are two stages, and nothing is said about protecting.
        val plain = TagFlow().write(sealed).tap(TagResult.Written(text, Rest.Cleared))
        assertEquals(Stage(listOf("Write", "Check"), 1), plain.flow.prompt!!.stage)
        assertFalse("protect" in plain.flow.prompt!!.title)
    }

    @Test
    fun endedBeforeTheTestTheBackupIsProtectedButUntested() {
        val on = written().tap(TagResult.BackupSwitchedOn(Rest.Cleared))
        for (end in listOf(on.flow.cancel(), on.flow.wiped(), on.flow.cancel().flow.forgetGuard())) {
            assertEquals(Guarded.Untested, end.flow.backupGuarded)
            assertNull(end.flow.pending)
            assertTrue(end.notices.isEmpty()) // Done shows it
            assertEquals("04a1", end.flow.checkBackup().finish.uid)
        }
        // Wiped while the tap was busy: its result still counts, and arms nothing.
        for (r in listOf(TagResult.BackupSwitchedOn(Rest.Cleared), TagResult.ProbeTaken)) {
            val (p, busy) = written().claim()
            val late = busy.wiped().flow.handle(p, r)
            assertEquals(Guarded.Untested, late.flow.backupGuarded)
            assertNull(late.flow.pending)
        }
        // Started over meanwhile, or the same text on another tag: Done isn't about this one.
        val (p, busy) = written().claim()
        assertNull(busy.startOver().flow.handle(p, TagResult.BackupSwitchedOn(Rest.Cleared)).flow.backupGuarded)
    }

    /** Board F4: whatever ends a copy's scans, one notice says how the copy was left. */
    @Test
    fun aCopyAlwaysSaysHowItWasLeft() {
        val done = written().tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow
        val copy = done.copyTo(sealed, guard).tap(TagResult.Written(text, Rest.Interrupted, "04b2"))
        fun left(g: Guarded?, r: Rest = Rest.Interrupted) = listOf(TagNotice.CopyWritten(text, r, g, "04b2"))
        assertEquals(left(null), copy.flow.cancel().notices)
        assertEquals(left(null), copy.flow.wiped().notices)
        assertTrue(copy.flow.cancel().flow.wiped().notices.isEmpty()) // once
        val on = copy.tap(TagResult.BackupSwitchedOn(Rest.Cleared))
        assertEquals(left(Guarded.Untested, Rest.Cleared), on.flow.cancel().notices)
        assertEquals(left(Guarded.Untested, Rest.Cleared), on.flow.wiped().notices)
        assertEquals(Guarded.Protected, on.flow.backupGuarded) // Done is about the first tag
        assertEquals(
            left(Guarded.Protected, Rest.Cleared),
            on.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).notices,
        )
        // The question about its chip, closed or wiped.
        val asked = copy.tap(TagResult.OtherMaker(NtagChip.Ntag215))
        assertEquals(left(null), asked.flow.leaveUnanswered().notices)
        assertEquals(left(null), asked.flow.wiped().notices)
        assertTrue(asked.flow.leaveUnanswered().flow.wiped().notices.isEmpty())
        // Canceled or wiped while a tap was busy: said once, with what that tap did.
        val (p, busy) = copy.claim()
        for (end in listOf(busy.cancel(), busy.wiped())) {
            assertTrue(end.notices.isEmpty())
            for (r in listOf(
                TagResult.Failed("moved away"),
                TagResult.Failed("half done", changedTag = true),
                TagResult.OtherMaker(NtagChip.Ntag215),
            )) {
                assertEquals(r.toString(), left(null), end.flow.handle(p, r).notices)
            }
            assertEquals(
                left(Guarded.Untested, Rest.Cleared),
                end.flow.handle(p, TagResult.BackupSwitchedOn(Rest.Cleared)).notices,
            )
            assertEquals(left(Guarded.Untested), end.flow.handle(p, TagResult.ProbeTaken).notices)
            assertEquals(
                left(Guarded.Protected, Rest.Cleared),
                end.flow.handle(p, TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).notices,
            )
        }
        // A tap that failed on time stays armed, and Cancel after it says it.
        assertEquals(left(null), copy.tap(TagResult.Failed("moved away")).flow.cancel().notices)
        // Its old data is cleared on the copy only (board F25).
        assertEquals(TagRequest.ClearRest(text, "04b2"), done.clearCopyRest(text, "04b2").flow.pending!!.request)
    }

    /** Board F22: closing *This isn't an original chip* is no answer, for that tag or the next. */
    @Test
    fun aClosedQuestionDecidesNothing() {
        val asked = written().tap(TagResult.OtherMaker(NtagChip.Ntag215))
        val closed = asked.flow.leaveUnanswered()
        assertNull(closed.flow.finishing)
        assertNull(closed.flow.backupGuarded)
        assertTrue(closed.effects.isEmpty())
        // Asked again on the next last tap, which carries no answer.
        assertFalse(closed.flow.checkBackup().finish.guard!!.otherMaker)
        // At the first scan: no answer either, so the last tap asks.
        val first =
            TagFlow().scanToCheck().tap(TagResult.Checked(usable.copy(chip = notNxp))).flow.leaveUnanswered().flow
        assertNull(first.otherMakerAnswer)
        // Another tag's question and its answer are about that tag.
        val next = asked.flow.scanToCheck().tap(TagResult.Checked(usable.copy(chip = notNxp))).flow.protectAnyway()
        assertNull(next.flow.pending)
        assertEquals(true, next.flow.otherMakerAnswer)
    }

    @Test
    fun protectTakesTwoTaps() {
        assertNull(TagFlow().protect(secret).flow.pending) // nothing verified: no tag to protect
        val armed = TagFlow().opened(text).flow.protect(secret)
        assertEquals(Purpose.Protect, armed.flow.pending!!.purpose)
        assertEquals(Stage(listOf("Protect", "Test"), 0), armed.flow.prompt!!.stage)
        assertEquals(text, armed.protect.expected)
        assertSame(secret, armed.protect.secret) // the view model's array, which it zeroes
        val on = armed.tap(TagResult.ProtectSwitchedOn)
        assertEquals(1, on.flow.prompt!!.stage!!.current)
        assertEquals(Haptic.Tick, on.buzzes.last())
        assertSame(secret, on.protect.secret)
        // On from here, also if the test never comes.
        assertTrue(TagEffect.ProtectionChanged(text, Protection.Write) in on.effects)
        // Not far enough away: counted, no error; a failed tap keeps its place and the count.
        val again = on.tap(TagResult.ProbeTaken)
        assertEquals(1, again.protect.misses)
        assertNull(again.flow.prompt!!.error)
        val moved = again.tap(TagResult.Failed("moved"))
        assertEquals(1, moved.flow.prompt!!.stage!!.current)
        assertEquals(1, moved.protect.misses)
        val done = moved.tap(TagResult.ProtectChecked(Guarded.Protected))
        assertEquals(listOf(TagNotice.ProtectChecked(Guarded.Protected)), done.notices)
        assertTrue(TagEffect.ProtectionChanged(text, Protection.Write, proven = true) in done.effects)
        assertEquals(Haptic.Success, done.buzzes.last())
        assertNull(done.flow.pending)
        assertNull(done.flow.prompt)
    }

    @Test
    fun anotherMakersChipAsksFirst() {
        val opened = TagFlow().opened(text).flow
        val asked = opened.protect(secret).tap(TagResult.OtherMaker(NtagChip.Ntag213))
        assertEquals(listOf(TagNotice.ConfirmOtherMaker(NtagChip.Ntag213)), asked.notices)
        assertNull(asked.flow.pending)
        // "Protect anyway": the same request, with the user's OK.
        val anyway = asked.flow.protect(secret, otherMaker = true)
        assertTrue(anyway.protect.otherMaker)
        assertTrue(anyway.tap(TagResult.ProtectSwitchedOn).protect.otherMaker) // carried to the test
        assertTrue(anyway.tap(TagResult.ProbeTaken).protect.otherMaker)
    }

    @Test
    fun aCanceledProtect() {
        // Switched on but not tested: say so, and don't arm the test behind the user's back.
        val armed = TagFlow().opened(text).flow.protect(secret)
        for (r in listOf(TagResult.ProtectSwitchedOn, TagResult.ProbeTaken)) {
            val (p, busy) = armed.claim()
            val late = busy.cancel().flow.handle(p, r)
            assertEquals(listOf(TagNotice.ProtectUnchecked), late.notices)
            assertNull(late.flow.pending)
        }
    }

    @Test
    fun aChipThatDoesntEnforceIt() {
        val on = TagFlow().opened(text).flow.protect(secret).tap(TagResult.ProtectSwitchedOn)
        for (g in listOf(Guarded.NotEnforced, Guarded.NotPossible)) {
            val off = on.tap(TagResult.ProtectChecked(g))
            assertEquals(listOf(TagNotice.ProtectChecked(g)), off.notices)
            assertTrue(TagEffect.ProtectionChanged(text, Protection.Off) in off.effects)
            assertEquals(Haptic.Failure, off.buzzes.last())
        }
        for (g in listOf(Guarded.NotEnforcedOn, Guarded.Partly, Guarded.Untested)) {
            assertTrue(
                TagEffect.ProtectionChanged(text, Protection.Write) in on.tap(TagResult.ProtectChecked(g)).effects,
            )
        }
    }

    @Test
    fun unprotect() {
        assertNull(TagFlow().unprotect(secret).flow.pending)
        val armed = TagFlow().opened(text).flow.unprotect(secret)
        val req = armed.flow.pending!!.request as TagRequest.Unprotect
        assertEquals(text, req.expected)
        val done = armed.tap(TagResult.Unprotected)
        assertEquals(listOf(TagNotice.Unprotected), done.notices)
        assertTrue(TagEffect.ProtectionChanged(text, Protection.Off) in done.effects)
        // It did happen, so it's taken after Cancel too.
        val (p, busy) = TagFlow().opened(text).flow.unprotect(secret).claim()
        assertEquals(listOf(TagNotice.Unprotected), busy.cancel().flow.handle(p, TagResult.Unprotected).notices)
    }

    @Test
    fun lockOnlyTheTagLastWrittenOrDecrypted() {
        assertNull(TagFlow().lock().flow.pending)
        val opened = TagFlow().opened(text).flow
        val armed = opened.lock()
        assertEquals(TagRequest.Lock(text), armed.flow.pending!!.request)
        assertEquals(TagRequest.Lock(text, lookalike = true), opened.lock(lookalike = true).flow.pending!!.request)
        val secret = ByteArray(32) { 9 }
        assertSame(secret, (opened.lock(unlock = secret).flow.pending!!.request as TagRequest.Lock).unlock)
        val locked = armed.tap(TagResult.Locked(checked = true))
        assertEquals(listOf(TagNotice.Locked(checked = true)), locked.notices)
        assertEquals(Haptic.Success, locked.buzzes.last())
        assertEquals(
            listOf(TagNotice.AlreadyReadOnly(false)),
            opened.lock().tap(TagResult.AlreadyReadOnly(false)).notices,
        )
        // Verify's result about this tag says read-only from then on.
        assertTrue(TagEffect.MadeReadOnly(text, frozen = true) in locked.effects)
        assertTrue(
            TagEffect.MadeReadOnly(text, frozen = false) in opened.lock().tap(TagResult.AlreadyReadOnly(false)).effects,
        )
        // A tag this phone can't make read-only: said once, and the scan ends (holding it again wouldn't help).
        val cant = opened.lock().tap(TagResult.CantMakeReadOnly)
        assertEquals(listOf(TagNotice.CantMakeReadOnly), cant.notices)
        assertNull(cant.flow.pending)
        assertNull(cant.flow.prompt)
        assertEquals(text, cant.flow.lockTarget)
    }

    @Test
    fun eraseTheTagScanned() {
        val check = EraseCheck(true, ndef = true, writable = true, TagContent.Backup, 137, text, target)
        val armed = TagFlow().opened(text).flow.scanToErase()
        assertEquals(TagRequest.Inspect, armed.flow.pending!!.request)
        val inspected = armed.tap(TagResult.Inspected(check))
        assertEquals(check, inspected.flow.eraseCheck)
        val erasing = inspected.flow.erase()
        assertEquals(TagRequest.Erase(target, text), erasing.flow.pending!!.request)
        val erased = erasing.tap(TagResult.Erased(Rest.Cleared))
        assertEquals(
            listOf(
                TagEffect.Buzz(Haptic.Success),
                TagEffect.EraseDone,
                TagEffect.Emptied(text, wasBackup = false, wasOpened = true),
                TagEffect.Notify(TagNotice.Erased(Rest.Cleared)),
            ),
            erased.effects.drop(1),
        )
        assertNull(erased.flow.eraseCheck)
        assertNull(erased.flow.lockTarget) // it held the backup Lock was for
        // Another tag's text keeps Lock's target; a tag that can't be erased offers nothing.
        val other = TagFlow().opened("other").flow.scanToErase().tap(TagResult.Inspected(check)).flow.erase()
            .tap(TagResult.Erased(Rest.NotPossible))
        assertEquals("other", other.flow.lockTarget)
        assertNull(
            TagFlow().scanToErase().tap(TagResult.Inspected(check.copy(target = null))).flow.erase().flow.pending,
        )
        // A protected backup: only with its secret, which goes with the request; an unprotected tag never gets one.
        val secret = ByteArray(32) { 9 }
        val prot = TagFlow().scanToErase().tap(TagResult.Inspected(check.copy(protected = true))).flow
        assertNull(prot.erase().flow.pending)
        assertSame(secret, (prot.erase(secret).flow.pending!!.request as TagRequest.Erase).unlock)
        assertNull((inspected.flow.erase(secret).flow.pending!!.request as TagRequest.Erase).unlock)
    }

    @Test
    fun resetEraseCancelsOnlyAnEraseScan() {
        val inspecting = TagFlow().scanToErase().flow
        assertNull(inspecting.resetErase().flow.pending)
        assertNull(inspecting.resetErase().flow.prompt)
        val reading = TagFlow().scanToRead(reveal = false).flow
        assertEquals(reading.pending, reading.resetErase().flow.pending)
    }

    @Test
    fun theClaimOfAnOlderScanLeavesTheNewOne() {
        val first = TagFlow().scanToCheck().flow
        val p = first.pending!!
        val second = first.cancel().flow.scanToRead(reveal = false).flow
        assertEquals(second.pending, second.claimed(p).flow.pending)
        assertNull(first.claimed(p).flow.pending)
    }

    @Test
    fun detectedBuzzesOncePerTap() {
        val armed = TagFlow().scanToCheck().flow
        val p = armed.pending!!
        val one = armed.claimed(p).flow.working(p, reading)
        assertEquals(listOf(TagEffect.Buzz(Haptic.Detected)), one.effects)
        val two = one.flow.working(p, TagStep("Writing", 2, 4, writes = true))
        assertEquals(emptyList<TagEffect>(), two.effects)
        assertEquals(TagStep("Writing", 2, 4, writes = true), two.flow.prompt!!.working)
    }

    @Test
    fun wipeAndStartOver() {
        val waiting =
            TagFlow().scanToCheck().tap(TagResult.Checked(usable)).flow.write(sealed).tap(
                TagResult.NotEmpty(text, target),
            ).flow
        val wiped = waiting.wiped().flow
        assertNull(wiped.toWrite)
        assertNull(wiped.overwriteTarget)
        assertNull(wiped.pending)
        assertEquals(usable, wiped.tagCheck) // nothing secret: kept
        // Start over also cancels the last tap waiting for the tag.
        val done = TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared)).flow
        val fresh = done.startOver().flow
        assertEquals(TagFlow(scanId = fresh.scanId), fresh)
        val checked =
            TagFlow().write(sealed, guard).tap(TagResult.Written(text, Rest.Cleared)).tap(
                TagResult.BackupChecked(Guarded.Protected, Rest.Cleared),
            )
        val fresh2 = checked.flow.startOver().flow
        assertEquals(TagFlow(scanId = fresh2.scanId), fresh2)
    }

    // ---- B15: results that arrive after Cancel, a new scan, or the app's wipe ----------------

    private val check = EraseCheck(true, ndef = true, writable = true, TagContent.Backup, 137, text, target)

    @Test
    fun theFingerprintTravelsWithTheWrite() {
        // (a) The power button mid-write wipes what was waiting; the late result still knows its backup.
        val (p, busy) = TagFlow().write(sealed).claim()
        assertEquals(
            "297a46bd",
            busy.wiped().flow.handle(p, TagResult.Written(text, Rest.Cleared)).flow.backupFingerprint,
        )
        // The same for a blank tag, and through Overwrite.
        val (q, busy2) = TagFlow().write(sealed).claim()
        assertEquals("297a46bd", busy2.wiped().flow.handle(q, TagResult.WrittenUnchecked(text)).flow.backupFingerprint)
        val again = TagFlow().write(sealed).tap(TagResult.NotEmpty(text, target)).flow.overwrite()
        assertEquals("297a46bd", again.flow.pending!!.fingerprint)
    }

    @Test
    fun aLateFailureThatMayHaveChangedTheTagIsShown() {
        // (b) Said, with a failure buzz, but no scan armed for it, and a newer scan's prompt left alone.
        val (p, busy) = TagFlow().scanToErase().tap(TagResult.Inspected(check)).flow.erase().claim()
        val newer = busy.cancel().flow.scanToRead(reveal = false).flow
        val late = newer.handle(p, TagResult.Failed("part of it may already be gone", changedTag = true))
        assertEquals(listOf(TagNotice.LateFailure("part of it may already be gone")), late.notices)
        assertEquals(listOf(Haptic.Failure), late.buzzes)
        assertEquals(newer.pending, late.flow.pending)
        assertEquals(newer.prompt, late.flow.prompt)
        // On time, it's the usual: stay armed, the message in the prompt.
        val now = TagFlow().scanToErase().tap(TagResult.Inspected(check)).flow.erase()
            .tap(TagResult.Failed("part of it may already be gone", changedTag = true))
        assertEquals(now.flow.pending!!.request, TagRequest.Erase(target, text))
        assertEquals(emptyList<TagNotice>(), now.notices)
    }

    @Test
    fun aLateEraseResetsTheEraseTab() {
        // (c) Canceled during the erase: the tab doesn't keep a scan of a tag that's now empty.
        val (p, busy) = TagFlow().scanToErase().tap(TagResult.Inspected(check)).flow.erase().claim()
        val late = busy.cancel().flow.handle(p, TagResult.Erased(Rest.Cleared))
        assertNull(late.flow.eraseCheck)
        assertTrue(TagEffect.EraseDone in late.effects)
        assertEquals(TagNotice.Erased(Rest.Cleared), late.notices.single())
        // A newer scan of another tag is kept.
        val other =
            EraseCheck(
                true,
                ndef = true,
                writable = true,
                TagContent.Other,
                137,
                "https://example.com",
                OverwriteTarget(byteArrayOf(9), byteArrayOf(9)),
            )
        val rescanned = busy.cancel().flow.scanToErase().tap(TagResult.Inspected(other)).flow
        val late2 = rescanned.handle(p, TagResult.Erased(Rest.Cleared))
        assertEquals(other, late2.flow.eraseCheck)
        assertTrue(TagEffect.EraseDone !in late2.effects)
    }

    @Test
    fun erasingTheBackupClearsWhatDescribedIt() {
        // (d) Back up's Done, Lock and Verify mustn't go on describing a tag that's now empty.
        val done =
            TagFlow().scanToCheck().tap(TagResult.Checked(usable)).flow.write(sealed).tap(
                TagResult.Written(text, Rest.Cleared),
            ).flow
        val erased = done.scanToErase().tap(TagResult.Inspected(check)).flow.erase().tap(TagResult.Erased(Rest.Cleared))
        assertTrue(TagEffect.Emptied(text, wasBackup = true, wasOpened = true) in erased.effects)
        with(erased.flow) {
            assertNull(writtenText)
            assertNull(backupFingerprint)
            assertNull(backupRest)
            assertNull(lockTarget)
            assertNull(tagCheck)
        }
        // A copy erased (the same text on another tag): Done, Lock and Verify are about the original (board F25).
        val original = written("04a1b2c3d4e5f6").tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared)).flow
        fun eraseTagWith(uid: ByteArray) = original.scanToErase()
            .tap(TagResult.Inspected(check.copy(target = OverwriteTarget(uid, byteArrayOf(1))))).flow.erase().tap(
                TagResult.Erased(Rest.Cleared),
            )
        val copyErased = eraseTagWith(byteArrayOf(4, 9, 9, 9, 9, 9, 9))
        assertTrue(TagEffect.Emptied(text, wasBackup = false, wasOpened = false) in copyErased.effects)
        assertEquals(text, copyErased.flow.writtenText)
        assertEquals(text, copyErased.flow.lockTarget)
        val itself =
            eraseTagWith(
                byteArrayOf(
                    4,
                    0xA1.toByte(),
                    0xB2.toByte(),
                    0xC3.toByte(),
                    0xD4.toByte(),
                    0xE5.toByte(),
                    0xF6.toByte(),
                ),
            )
        assertTrue(TagEffect.Emptied(text, wasBackup = true, wasOpened = true) in itself.effects)
        // Another tag's erase leaves the backup alone (and says which text went, for Verify).
        val otherText = "https://example.com"
        val other =
            done.scanToErase().tap(TagResult.Inspected(check.copy(text = otherText))).flow.erase().tap(
                TagResult.Erased(Rest.Cleared),
            )
        assertTrue(TagEffect.Emptied(otherText, wasBackup = false, wasOpened = false) in other.effects)
        assertEquals("297a46bd", other.flow.backupFingerprint)
        assertEquals(text, other.flow.lockTarget)
    }

    @Test
    fun theWipeEndsTheEraseScan() {
        // (e) Nobody picking up the phone later can erase from a scan made before the wipe.
        val scanned = TagFlow().scanToErase().tap(TagResult.Inspected(check)).flow
        val wiped = scanned.wiped().flow
        assertNull(wiped.eraseCheck)
        assertNull(wiped.erase().flow.pending)
    }

    @Test
    fun aCopyGoesToAnotherTag() {
        // After a backup: Done's state is about the first tag.
        val done = TagFlow().write(sealed).tap(TagResult.Written(text, Rest.Interrupted))
        val armed = done.flow.copyTo(sealed)
        assertEquals(TagRequest.Write(text), armed.flow.pending!!.request)
        assertEquals(Purpose.Copy, armed.flow.pending!!.purpose)
        assertEquals("Hold the other tag to the back of the phone to write the copy", armed.flow.prompt!!.title)

        // The same tag again (it holds this very backup): stays armed, says so.
        val same = armed.tap(TagResult.NotEmpty(text, target))
        assertTrue(same.flow.prompt!!.error!!.startsWith("This tag already holds this backup"))
        assertEquals(armed.flow.pending, same.flow.pending)
        assertTrue(same.notices.isEmpty())

        // Another tag with other data: asks, then overwrites as a copy.
        val asks = armed.tap(TagResult.NotEmpty("something else", target))
        assertEquals(listOf(TagNotice.ConfirmOverwrite(looksLikeSeedTag = false)), asks.notices)
        val over = asks.flow.overwrite()
        assertEquals(TagRequest.Write(text, target), over.flow.pending!!.request)
        assertEquals(Purpose.Copy, over.flow.pending!!.purpose)

        // Written: the copy's last tap checks and protects it, then a notice; no BackupWritten, and Done's
        // fingerprint and old-data state stay the first tag's.
        val written = over.tap(TagResult.Written(text, Rest.Cleared))
        assertTrue(written.notices.isEmpty())
        assertEquals(Purpose.CopyCheck, written.flow.pending!!.purpose)
        assertEquals(text, written.finish.expected)
        val copied = written.tap(TagResult.BackupChecked(Guarded.Protected, Rest.Cleared))
        assertEquals(listOf(TagNotice.CopyWritten(text, Rest.Cleared, Guarded.Protected)), copied.notices)
        assertTrue((written.effects + copied.effects).none { it == TagEffect.BackupWritten })
        assertEquals(Rest.Interrupted, copied.flow.backupRest)
        assertEquals("297a46bd", copied.flow.backupFingerprint)
        assertNull(copied.flow.backupGuarded)
        assertNull(copied.flow.toWrite)
        assertEquals(Haptic.Success, copied.buzzes.last())

        // Not read back yet: the last tap is still the copy's.
        val unchecked = armed.tap(TagResult.WrittenUnchecked(text))
        assertEquals(Purpose.CopyCheck, unchecked.flow.pending!!.purpose)
        assertEquals(
            listOf(TagNotice.CopyWritten(text, Rest.Cleared, Guarded.NotPossible)),
            unchecked.tap(TagResult.BackupChecked(Guarded.NotPossible, Rest.Cleared)).notices,
        )
        // Canceled while it was written: the notice says it wasn't checked.
        // Verify's copy brings its own guard, kept for an overwrite.
        val verified = TagFlow().copyTo(sealed, guard).tap(TagResult.NotEmpty("x", target)).flow.overwrite()
        assertEquals(TagRequest.Write(text, target, guard), verified.flow.pending!!.request)
        val (c, busy) = armed.claim()
        assertEquals(
            listOf(TagNotice.CopyWritten(text, Rest.Cleared)),
            busy.cancel().flow.handle(c, TagResult.Written(text, Rest.Cleared)).notices,
        )

        // Clearing the copy's old data leaves Done's alone.
        val clear = copied.flow.clearCopyRest(text)
        assertEquals(TagRequest.ClearRest(text), clear.flow.pending!!.request)
        val cleared = clear.tap(TagResult.RestCleared(Rest.Cleared))
        assertEquals(Rest.Interrupted, cleared.flow.backupRest)
        assertNull(cleared.flow.prompt)

        // A new backup's write afterwards is a backup again, and a wipe ends a copy waiting for its tag.
        assertEquals(Purpose.BackupWrite, copied.flow.write(sealed).flow.pending!!.purpose)
        val wiped = armed.flow.wiped().flow
        assertNull(wiped.pending)
        assertNull(wiped.toWrite)
    }

    /** Board B20e: a tag set up for NDEF without an NDEF message is offered a prepare, then scanned again. */
    @Test
    fun aTagWithoutNdefDataCanBePrepared() {
        val uid = byteArrayOf(4, 1, 2, 3, 4, 5, 6)
        for (start in listOf(TagFlow().scanToCheck(), TagFlow().scanToErase())) {
            val asked = start.tap(TagResult.NoNdefData(uid))
            assertEquals(listOf(TagNotice.ConfirmPrepare), asked.notices)
            assertNull(asked.flow.pending)
            assertNull(asked.flow.prompt)
            val armed = asked.flow.prepare()
            val request = armed.flow.pending!!.request as TagRequest.Prepare
            assertSame(uid, request.uid)
            assertEquals(Purpose.Prepare, armed.flow.pending!!.purpose)
            assertNull(armed.flow.prepareTarget) // asked once
            val done = armed.tap(TagResult.Prepared)
            assertEquals(listOf(TagNotice.Prepared), done.notices)
            assertEquals(Haptic.Success, done.buzzes.last())
            assertNull(done.flow.pending)
        }
        // Nothing asked: nothing to prepare. Wiped: forgotten.
        assertNull(TagFlow().prepare().flow.pending)
        assertNull(TagFlow().scanToCheck().tap(TagResult.NoNdefData(uid)).flow.wiped().flow.prepareTarget)
    }
}
