// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.MifareClassic
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.nfc.tech.NfcA
import android.nfc.tech.NfcV
import rs.zivke.seedtag.core.AfterWrite
import rs.zivke.seedtag.core.ChipCheck
import rs.zivke.seedtag.core.ChipLink
import rs.zivke.seedtag.core.ChipReader
import rs.zivke.seedtag.core.ChipRefused
import rs.zivke.seedtag.core.EraseCheck
import rs.zivke.seedtag.core.EraseFiller
import rs.zivke.seedtag.core.Guarded
import rs.zivke.seedtag.core.MifareMad
import rs.zivke.seedtag.core.NdefText
import rs.zivke.seedtag.core.NtagChip
import rs.zivke.seedtag.core.NtagConfig
import rs.zivke.seedtag.core.NtagLock
import rs.zivke.seedtag.core.NtagState
import rs.zivke.seedtag.core.OverwriteTarget
import rs.zivke.seedtag.core.Protection
import rs.zivke.seedtag.core.Protector
import rs.zivke.seedtag.core.Rest
import rs.zivke.seedtag.core.SeedBox
import rs.zivke.seedtag.core.TagCheck
import rs.zivke.seedtag.core.TagContent
import rs.zivke.seedtag.core.TagInfo
import rs.zivke.seedtag.core.TagKey
import rs.zivke.seedtag.core.TagRequest
import rs.zivke.seedtag.core.TagResult
import rs.zivke.seedtag.core.TagStep
import rs.zivke.seedtag.core.TagUid
import rs.zivke.seedtag.core.Type2Memory
import rs.zivke.seedtag.core.Type2Tlv
import rs.zivke.seedtag.core.guarded
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Blocking tag I/O. Call only from the NFC reader-mode callback thread. */
object TagIo {

    /** Whether it's protected isn't known: say so before the words are typed, or an unprotected tag's erase is offered (board F18). */
    private const val NOT_CHECKED =
        "The tag moved before SeedTag could check the chip. Nothing was changed. Hold the tag still against the " +
            "phone, or try another spot. If the check keeps failing, use another tag."
    private const val NOT_READ =
        "Couldn't read the tag properly (the tag may have moved away too soon). Hold the tag still " +
            "against the phone and try again."

    /**
     * Does [request] with [tag]. [report] is called with each [TagStep], the first one before any I/O
     * (so the UI can say at once that the tag was found), on this thread.
     */
    fun perform(tag: Tag, request: TagRequest, report: (TagStep) -> Unit = {}): TagResult = try {
        report(firstStep(tag, request))
        // Board C3: a scan after a write or a read takes only that tag, before anything else is read or written. A copy
        // holds the same text as the original, so the content check alone can't tell them apart.
        val bound = when (request) {
            is TagRequest.Finish -> request.uid
            is TagRequest.ClearRest -> request.uid
            is TagRequest.Lock -> request.uid
            is TagRequest.Protect -> request.uid
            is TagRequest.Unprotect -> request.uid
            else -> null
        }
        if (!TagUid.admits(bound, TagUid.hex(tag.id))) {
            return TagResult.Failed(
                if (request is TagRequest.Finish) {
                    "This is another tag, not the tag just written. Hold the tag just written " +
                        "to the phone. Nothing was changed."
                } else {
                    "This isn't the tag you last wrote or checked. Nothing was changed."
                },
                detail = "Another UID",
            )
        }
        when (request) {
            TagRequest.Check -> check(tag)
            is TagRequest.Write -> write(tag, request, report)
            is TagRequest.Finish -> finish(tag, request, report)
            is TagRequest.Read -> read(tag, request.withInfo)
            is TagRequest.Lock -> lock(tag, request, report)
            TagRequest.Inspect -> inspect(tag)
            is TagRequest.Erase -> erase(tag, request.target, request.unlock, report)
            is TagRequest.ClearRest -> clearRestOf(tag, request.expected)
            is TagRequest.Prepare -> prepare(tag, request.uid)
            is TagRequest.Protect -> protect(tag, request, report)
            is TagRequest.Unprotect -> unprotect(tag, request, report)
        }
    } catch (e: TagLostException) {
        TagResult.Failed(
            "The tag moved away too early. Hold the tag still against the phone and try again.",
            detail = "TagLostException",
        )
    } catch (e: IOException) {
        TagResult.Failed(
            "Talking to the tag didn't work. Hold the tag still and try again.",
            detail = e.javaClass.simpleName,
        )
    } catch (e: FormatException) {
        TagResult.Failed(
            "The data on this tag is damaged or in a form SeedTag can't read.",
            detail = "Malformed NDEF data (FormatException)",
        )
    } catch (e: SecurityException) {
        TagResult.Failed(
            "The tag is no longer in range. Try again.",
            detail = "SecurityException: the Tag object is out of date",
        )
    } catch (e: rs.zivke.seedtag.core.SeedTagException) {
        TagResult.Failed(e.message ?: "Unreadable tag data.", detail = e.detail)
    } catch (e: Exception) {
        // Anything else (e.g. IllegalStateException from the NFC stack) must not escape to the
        // binder thread: the scan would stay open and ignore every tap. Only the type is shown.
        TagResult.Failed("Something went wrong talking to the tag. Try again.", detail = e.javaClass.simpleName)
    }

    /** No I/O: what [perform] starts with, and how many steps the request takes on this tag. */
    private fun firstStep(tag: Tag, request: TagRequest): TagStep = when (request) {
        TagRequest.Check, TagRequest.Inspect, is TagRequest.Read -> TagStep("Reading the tag")

        is TagRequest.Finish -> TagStep(
            "Reading and checking the backup",
            1,
            if (request.guard == null) 1 else PROTECT_STEPS,
            writes = request.guard != null,
        )

        is TagRequest.Write -> TagStep(
            CHECKING,
            1,
            if (Ndef.get(tag) == null) WRITE_BLANK_STEPS else WRITE_STEPS,
            writes = true,
        )

        is TagRequest.Lock -> TagStep(CHECKING, 1, LOCK_STEPS, writes = true)

        is TagRequest.Erase -> TagStep(CHECKING, 1, ERASE_STEPS, writes = true)

        is TagRequest.ClearRest -> TagStep(CLEARING, writes = true)

        is TagRequest.Prepare -> TagStep("Preparing the tag", writes = true)

        is TagRequest.Protect -> TagStep(CHECKING, 1, PROTECT_STEPS, writes = true)

        is TagRequest.Unprotect -> TagStep(CHECKING, 1, PROTECT_STEPS, writes = true)
    }

    private const val PROTECT_STEPS = 2

    private const val CHECKING = "Checking the tag"
    private const val WRITE_BLANK_STEPS = 2
    private const val WRITE_STEPS = 4
    private const val CLEARING = "Clearing old data after the backup"
    private const val FAULTY = "What was read back, twice, doesn't match what was written. The tag may be faulty – " +
        "don't use it."
    private const val LOCK_STEPS = 2
    private const val ERASE_STEPS = 6

    /** Exactly the message SeedTag writes for [text]: one Text record, language "en", nothing else. */
    private fun messageFor(text: String) = NdefMessage(NdefRecord.createTextRecord("en", text))

    private fun write(tag: Tag, req: TagRequest.Write, report: (TagStep) -> Unit): TagResult {
        val message = messageFor(req.text)
        val ndef = Ndef.get(tag)
        if (ndef == null) {
            val formatable = NdefFormatable.get(tag)
                ?: return TagResult.Failed(
                    "SeedTag can't use this kind of tag. Use another tag.",
                    detail = "No NDEF support",
                )
            // Never format a tag that may already hold a backup.
            if (looksNdefFormatted(tag)) return TagResult.Failed(NOT_READ)
            val needed = message.byteArrayLength
            val capacity = blankCapacity(tag)
            if (capacity != null && needed > capacity) return tooSmall(req.text, needed, capacity, estimated = true)
            report(TagStep("Formatting the tag and writing the backup", 2, WRITE_BLANK_STEPS, writes = true))
            try {
                formatable.use {
                    it.connect()
                    it.format(message)
                }
            } catch (e: TagLostException) {
                throw e
            } catch (e: IOException) {
                return TagResult.Failed(
                    "Couldn't set up this blank tag. Hold the tag still and try again. If the setup keeps failing, " +
                        "the tag may be too small or not writable.",
                    changedTag = true,
                    detail = "NdefFormatable.format failed; this backup needs $needed bytes",
                )
            }
            // This Tag object only knows the techs it had when discovered, so Ndef.get()
            // stays null after formatting: the read-back has to wait for the next tap.
            return TagResult.WrittenUnchecked(req.text, TagUid.hex(tag.id))
        }
        ndef.use {
            it.connect()
            if (!it.isWritable) return TagResult.Failed("This tag is read-only.")
            val protected = isProtected(tag, it)
            if (protected && req.unlock == null) return TagResult.Failed(PROTECTED_BACKUP)
            val room = roomOn(tag, it)
            if (message.byteArrayLength > room) {
                return tooSmall(req.text, message.byteArrayLength, room, estimated = false)
            }
            // Overwriting without asking is only OK if every read says the tag is empty, and with the
            // user's OK only on the very tag, with the very content, that they were asked about.
            val existing = readMessage(it)
            if (existing == null && type2HoldsData(tag, it)) return TagResult.Failed(NOT_READ)
            if (existing != null && existing.records.any { r -> r.tnf != NdefRecord.TNF_EMPTY }) {
                if (req.overwrite?.matches(tag.id, existing.toByteArray()) != true) {
                    val text = runCatching { firstText(existing) }.getOrNull()
                    return TagResult.NotEmpty(text, OverwriteTarget(tag.id ?: ByteArray(0), existing.toByteArray()))
                }
            }
            val overwriting = existing != null && existing.records.any { r -> r.tnf != NdefRecord.TNF_EMPTY }
            // The overwrite is confirmed for this very tag: its old backup's password switches the protection off.
            if (protected) removeProtection(tag, it, req.unlock, WRITE_STEPS, report)?.let { failed -> return failed }
            val wanted = message.toByteArray()
            report(TagStep("Writing the backup", 2, WRITE_STEPS, writes = true))
            try {
                it.writeNdefMessage(message)
            } catch (e: IOException) {
                when (
                    afterFailedWrite(it, existing?.toByteArray()) { m ->
                        m?.toByteArray()?.contentEquals(wanted) == true
                    }
                ) {
                    AfterWrite.Written -> Unit // it went through after all: read it back as usual

                    AfterWrite.Unchanged -> return if (protected) {
                        TagResult.Failed(JUST_OFF, changedTag = true)
                    } else {
                        refused(
                            tag,
                            "the backup",
                        )
                    }

                    AfterWrite.Changed, AfterWrite.Unknown -> {
                        if (!overwriting) throw e
                        // A Type 2 write goes page by page: the old content may already be partly overwritten.
                        return TagResult.Failed(
                            "The tag moved away while SeedTag was overwriting the old data, so the old data may " +
                                "already be gone. Hold the same tag to the phone again to write the new backup.",
                            changedTag = true,
                        )
                    }
                }
            }
            refusedOnce -= uidOf(tag)
            // Read back over the same connection; getNdefMessage() re-reads the tag. Not the
            // cached message: that's what the tag held before this write.
            report(TagStep("Reading the backup back to check", 3, WRITE_STEPS, writes = true))
            // The whole message, not only the text: nothing else may have ended up on the tag. One read
            // that doesn't match isn't a faulty tag (board B32): it's read again over a new connection.
            val first = readBack(it, fresh = false)
            if (first == null || !first.contentEquals(wanted)) {
                val second = readBack(it, fresh = true)
                    // Couldn't read: check on the next tap.
                    ?: return TagResult.WrittenUnchecked(req.text, TagUid.hex(tag.id))
                if (!second.contentEquals(wanted)) return TagResult.Failed(FAULTY, changedTag = true)
            }
            if (!rawHoldsTwice(tag, it, wanted)) return TagResult.Failed(FAULTY, changedTag = true)
            report(TagStep(CLEARING, 4, WRITE_STEPS, writes = true))
            return TagResult.Written(req.text, clearRest(tag, it), TagUid.hex(tag.id))
        }
    }

    /** What [check] and [inspect] read first, the same way for both. */
    private sealed interface Probe {
        /** The read failed, though the tag may hold data: don't call it empty or blank. */
        data object NotRead : Probe

        /** Neither NDEF data nor formattable: SeedTag can't use it. */
        data object Unsupported : Probe

        /** Never formatted. */
        data object Blank : Probe

        /** A Type 2 tag set up for NDEF (capability container E1h) with no NDEF message in its data area (board B20e). */
        data object NoNdefData : Probe

        /**
         * [chip]: which chip it is and its write protection ([chipInfo]).
         * [malformed]: its NDEF data couldn't be parsed ([msg] is null then); only when [probe] was asked to say so.
         * [protected]: it has a write password in force (an NTAG21x's AUTH0 on).
         */
        class Formatted(
            val msg: NdefMessage?,
            val writable: Boolean,
            val maxSize: Int,
            val canMakeReadOnly: Boolean,
            val chip: TagInfo,
            val malformed: Boolean = false,
        ) : Probe {
            val protected: Boolean get() = chip.identity != null && chip.protection != Protection.Off
        }
    }

    /** [tolerateMalformed]: malformed NDEF data is [Probe.Formatted.malformed] rather than an error (Erase). */
    private fun probe(tag: Tag, tolerateMalformed: Boolean = false): Probe {
        val ndef = Ndef.get(tag) ?: return when {
            // Not formattable either: unsupported, unless its memory says it's formatted after all (a MIFARE Classic
            // whose NDEF check at discovery failed may come without both). A failed check counts as unsupported here.
            NdefFormatable.get(tag) == null ->
                if (runCatching { looksNdefFormatted(tag) }.getOrDefault(false)) Probe.NotRead else Probe.Unsupported

            // Android offers no Ndef for a formatted tag read too quickly: not blank, just not read. Unless its
            // memory shows why: set up for NDEF, but without an NDEF message, which Android never takes as NDEF.
            looksNdefFormatted(tag) -> if (runCatching { type2PreparePosition(tag) }.getOrNull() != null) {
                Probe.NoNdefData
            } else {
                Probe.NotRead
            }

            else -> Probe.Blank
        }
        ndef.use {
            it.connect()
            var malformed = false
            val msg = try {
                readMessage(it)
            } catch (e: FormatException) {
                if (!tolerateMalformed) throw e
                malformed = true
                null
            }
            // A read that failed looks like an empty tag: don't call a tag empty that may hold a backup.
            if (msg == null && !malformed && type2HoldsData(tag, it)) return Probe.NotRead
            val writable = it.isWritable
            val canMakeReadOnly = it.canMakeReadOnly()
            val room = roomOn(tag, it)
            // Last, as it may end the chip's session (GET_VERSION): everything NDEF is read by now.
            val chip = if (writable) chipInfo(tag, it) else TagInfo(null, readOnly = true)
            return Probe.Formatted(msg, writable, room, canMakeReadOnly, chip, malformed)
        }
    }

    private fun check(tag: Tag): TagResult {
        // Android lists MifareClassic only on phones that support it; no I/O needed.
        val classic = MifareClassic::class.java.name in tag.techList
        return when (val p = probe(tag)) {
            Probe.NotRead -> TagResult.Failed(NOT_READ)

            is Probe.Formatted if !p.chip.checked -> TagResult.Failed(NOT_CHECKED)

            Probe.NoNdefData -> TagResult.NoNdefData(tag.id ?: ByteArray(0))

            Probe.Unsupported -> TagResult.Checked(TagCheck(supported = false, ndef = false, capacity = null))

            Probe.Blank -> {
                val capacity = blankCapacity(tag)
                TagResult.Checked(
                    TagCheck(true, ndef = false, capacity = capacity, estimated = capacity != null, classic = classic),
                )
            }

            is Probe.Formatted -> TagResult.Checked(
                TagCheck(
                    true, ndef = true, capacity = p.maxSize, writable = p.writable, content = contentOf(p.msg),
                    classic = classic,
                    canMakeReadOnly = p.canMakeReadOnly, chip = p.chip,
                    text = p.msg?.let { m -> runCatching { firstText(m) }.getOrNull() },
                ),
            )
        }
    }

    private fun contentOf(msg: NdefMessage?): TagContent =
        TagContent.of(msg == null || isEmpty(msg), msg?.let { runCatching { firstText(it) }.getOrNull() })

    private fun isEmpty(msg: NdefMessage) = msg.records.all { r -> r.tnf == NdefRecord.TNF_EMPTY }

    private fun inspect(tag: Tag): TagResult = when (val p = probe(tag, tolerateMalformed = true)) {
        Probe.NotRead -> TagResult.Failed(NOT_READ)

        is Probe.Formatted if !p.chip.checked -> TagResult.Failed(NOT_CHECKED)

        Probe.NoNdefData -> TagResult.NoNdefData(tag.id ?: ByteArray(0))

        Probe.Unsupported, Probe.Blank -> TagResult.Inspected(
            EraseCheck(p == Probe.Blank, ndef = false, writable = false, TagContent.Empty, null, null, null),
        )

        is Probe.Formatted -> {
            val target = OverwriteTarget(tag.id ?: ByteArray(0), p.msg?.toByteArray() ?: ByteArray(0))
            val content = if (p.malformed) TagContent.Other else contentOf(p.msg)
            TagResult.Inspected(
                EraseCheck(
                    true, ndef = true, writable = p.writable, content = content,
                    capacity = p.maxSize, text = p.msg?.let { m -> runCatching { firstText(m) }.getOrNull() },
                    // Damaged data can't tell one tag from another: only a tag with a fixed UID can be erased then.
                    // Protected: only a SeedTag backup, whose password removes the protection (writes only).
                    target = target.takeIf {
                        p.writable && (!p.malformed || it.isSameTag(tag.id)) &&
                            (!p.protected || (content == TagContent.Backup && p.chip.protection == Protection.Write))
                    },
                    protected = p.protected, malformed = p.malformed,
                ),
            )
        }
    }

    /**
     * Writing a short NDEF message only rewrites as many bytes as it needs: on a Type 2 tag the rest
     * of the old message (the encrypted backup) stays in memory, readable by any raw-read app. So
     * the whole NDEF area is first filled by one record of zeros exactly [Ndef.getMaxSize] long
     * (read back to be sure), and only then is the empty message written.
     */
    private fun erase(tag: Tag, target: OverwriteTarget, unlock: ByteArray?, report: (TagStep) -> Unit): TagResult {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            // Malformed: an erase cut short in the middle of the zero fill can leave that (a MIFARE Classic does).
            var malformed = false
            val current = try {
                readMessage(it)
            } catch (e: FormatException) {
                malformed = true
                null
            }
            val rawLength = if (current == null && !malformed) type2NdefLength(tag, it) else null
            if (current == null && (rawLength ?: 0) > 0) return TagResult.Failed(NOT_READ)
            // Only the tag that was scanned, with what it held then. A tag already holding the zeros
            // is one whose erase was interrupted: it holds nothing any more, so it may be finished. So is
            // this very tag (a fixed UID) holding no message at all (raw length 0 on a Type 2 tag: the zero
            // fill was cut short after its length was set to 0, board B20), or malformed data: on a tag
            // whose raw memory SeedTag can't read (MIFARE Classic), that's all an interrupted erase shows.
            val interrupted = current == null && (rawLength ?: 0) == 0 && target.isSameTag(tag.id)
            if (!target.matches(tag.id, current?.toByteArray()) && !(current != null && isFiller(current)) &&
                !interrupted
            ) {
                return TagResult.Failed(
                    "This isn't the tag you scanned, or the tag's content has changed since. Nothing was changed. " +
                        "Tap **Cancel** and scan the tag again.",
                )
            }
            if (!it.isWritable) return TagResult.Failed("This tag is read-only, so the tag can't be erased.")
            val protected = isProtected(tag, it)
            if (protected) {
                if (unlock == null) return TagResult.Failed(PROTECTED_ERASE)
                removeProtection(tag, it, unlock, ERASE_STEPS, report)?.let { failed -> return failed }
            }
            val filler = fillerFor(roomOn(tag, it))
            val zeros = filler.toByteArray()
            report(TagStep("Overwriting the old data", 2, ERASE_STEPS, writes = true))
            try {
                it.writeNdefMessage(filler)
            } catch (e: IOException) {
                when (
                    afterFailedWrite(it, current?.toByteArray()) { m ->
                        m?.toByteArray()?.contentEquals(zeros) == true
                    }
                ) {
                    AfterWrite.Written -> Unit

                    AfterWrite.Unchanged -> return if (protected) {
                        TagResult.Failed(JUST_OFF, changedTag = true)
                    } else {
                        refused(
                            tag,
                            "the erase",
                        )
                    }

                    AfterWrite.Changed, AfterWrite.Unknown -> return TagResult.Failed(
                        "The tag moved away while SeedTag was erasing, so part of the tag's data may already be " +
                            "gone. Hold the same tag to the phone again to finish. If SeedTag then says that this " +
                            "isn't the tag you scanned, tap **Cancel**, scan the tag again and erase the tag again.",
                        changedTag = true,
                    )
                }
            }
            refusedOnce -= uidOf(tag)
            report(TagStep("Checking the erased tag", 3, ERASE_STEPS, writes = true))
            val back = readBack(it, fresh = false)
            if ((back == null || !back.contentEquals(zeros)) &&
                readBack(it, fresh = true)?.contentEquals(zeros) != true
            ) {
                return TagResult.Failed(
                    "Couldn't confirm that the whole tag was overwritten. Hold the same tag to the phone again to " +
                        "finish.",
                    changedTag = true,
                )
            }
            report(TagStep("Emptying the tag", 4, ERASE_STEPS, writes = true))
            try {
                it.writeNdefMessage(EMPTY)
            } catch (e: IOException) {
                val now = afterFailedWrite(it, zeros) { m -> m == null || isEmpty(m) }
                if (now == AfterWrite.Unchanged) {
                    return TagResult.Failed(
                        "The old backup is already gone, but the tag isn't empty yet. Hold the same tag to the phone " +
                            "again to finish.",
                        changedTag = true,
                    )
                }
                if (now != AfterWrite.Written) {
                    return TagResult.Failed(
                        "The old backup is already gone, but the tag moved away before SeedTag finished. Hold the " +
                            "same tag to the phone again to finish. If SeedTag then says that this isn't the tag you " +
                            "scanned, tap **Cancel**, scan the tag again and erase the tag again.",
                        changedTag = true,
                    )
                }
            }
            report(TagStep("Checking that the tag is empty", 5, ERASE_STEPS, writes = true))
            fun empty(fresh: Boolean): Boolean = try {
                if (fresh) {
                    it.close()
                    it.connect()
                }
                it.ndefMessage.let { m -> m == null || isEmpty(m) }
            } catch (e: IOException) {
                false
            } catch (e: FormatException) {
                false
            }
            if (!empty(fresh = false) && !empty(fresh = true)) {
                return TagResult.Failed(
                    "The old backup is already gone, but the tag isn't empty yet. Hold the same tag to the phone " +
                        "again to finish.",
                    changedTag = true,
                )
            }
            // On a Type 2 tag, the same as after a backup: zero what's left after the empty message
            // (the filler can leave a few bytes, see EraseFiller) and read the data area back raw.
            report(TagStep("Checking the tag's memory page by page", 6, ERASE_STEPS, writes = true))
            return TagResult.Erased(clearRest(tag, it))
        }
    }

    private val EMPTY = NdefMessage(NdefRecord(NdefRecord.TNF_EMPTY, null, null, null))

    /**
     * Board B32: a tag that refuses a write (a NAK: lock bits, or a password set with another tool) and a tag
     * pulled away both make the write throw, but only one of them changes anything. So, after a write that
     * threw, read the tag again over a new connection (a refused write ends the chip's session) and compare
     * with what it held [before] (null: no message) and with what was being written ([written]).
     */
    private fun afterFailedWrite(ndef: Ndef, before: ByteArray?, written: (NdefMessage?) -> Boolean): AfterWrite = try {
        ndef.close()
        ndef.connect()
        val now = ndef.ndefMessage
        AfterWrite.of(before, now?.toByteArray(), written(now))
    } catch (e: FormatException) {
        AfterWrite.Changed
    } catch (e: IOException) {
        AfterWrite.Unknown
    } catch (e: SecurityException) {
        AfterWrite.Unknown
    }

    /** Tags (UIDs, not secret) whose last write came back [AfterWrite.Unchanged], for as long as the app runs. */
    private val refusedOnce: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun uidOf(tag: Tag): String = TagUid.hex(tag.id)

    /**
     * A write of [what] the tag didn't take, nothing on it changed. Once may be a tag pulled away at the start;
     * the same tag again in a row, held still, refuses writes.
     */
    private fun refused(tag: Tag, what: String): TagResult.Failed {
        val again = !refusedOnce.add(uidOf(tag))
        return TagResult.Failed(
            if (again) {
                "The tag refused the write again, though Android says the tag can be written. Part of the tag may be " +
                    "read-only, or another app may have protected the tag with a password. Nothing on the tag " +
                    "changed. Use another tag."
            } else {
                "The tag didn't take $what. Nothing on the tag changed. Hold the tag to the phone again, and keep " +
                    "the tag still."
            },
        )
    }

    /**
     * The message as read now, for a read-back: [fresh] over a new connection. Null if it couldn't be read, or
     * had no message or a malformed one: never throws, since the write itself is done by then.
     */
    private fun readBack(ndef: Ndef, fresh: Boolean): ByteArray? = try {
        if (fresh) {
            ndef.close()
            ndef.connect()
        }
        ndef.ndefMessage?.toByteArray()
    } catch (e: IOException) {
        null
    } catch (e: FormatException) {
        null
    } catch (e: SecurityException) {
        null
    }

    /** [EraseFiller]'s record for an NDEF area of [maxSize] bytes. */
    private fun fillerFor(maxSize: Int): NdefMessage =
        NdefMessage(NdefRecord(NdefRecord.TNF_UNKNOWN, null, null, ByteArray(EraseFiller.payloadFor(maxSize))))

    /** What an interrupted erase leaves behind ([EraseFiller.isFiller]). */
    private fun isFiller(msg: NdefMessage): Boolean = msg.records.firstOrNull()
        ?.let { r -> EraseFiller.isFiller(msg.records.size, r.tnf.toInt(), r.type, r.payload) } ?: false

    private fun tooSmall(text: String, needed: Int, has: Int, estimated: Boolean): TagResult.Failed {
        val words = (runCatching { SeedBox.fromBase64(text).size }.getOrDefault(0) - SeedBox.OVERHEAD) * 3 / 4
        val fits =
            SeedBox.maxWordsFor(has)?.let { "This tag can hold a backup of up to $it words." }
                ?: "This tag is too small " +
                "for any backup."
        return TagResult.Failed(
            "This tag is too small for a $words-word backup. $fits Nothing was written. Cancel and use a bigger tag, " +
                "or hold another tag to the phone.",
            detail = "The backup needs $needed bytes of NDEF space; the tag has " +
                "${if (estimated) "about " else ""}$has. An NTAG215 has room for any backup.",
        )
    }

    private fun checkWritten(tag: Tag, expected: String): TagResult {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            val msg = readMessage(it) ?: return TagResult.Failed(NOT_READ)
            val wanted = messageFor(expected).toByteArray()
            if (!msg.toByteArray().contentEquals(wanted) && readBack(it, fresh = true)?.contentEquals(wanted) != true) {
                return TagResult.Failed(
                    "This tag doesn't hold what was just written. Hold the same tag to the phone again. If this " +
                        "keeps happening, the tag may be faulty.",
                )
            }
            if (!rawHoldsTwice(tag, it, wanted)) return TagResult.Failed(FAULTY, changedTag = true)
            return TagResult.Written(expected, clearRest(tag, it), TagUid.hex(tag.id))
        }
    }

    /**
     * Whether a Type 2 tag's memory, read raw, holds [wanted] as its NDEF message ([Type2Tlv.ndefMessage]):
     * Android's read-back after a write re-reads the data pages but keeps the TLV length it read when the tag
     * was found, so a wrong length on the tag goes unseen there (board I8). False only if the memory was read
     * and holds something else; null if it can't be checked (not Type 2, no capability container, a read that
     * fails). [ndef] is closed for the raw I/O. Never throws: what's checked is already written.
     */
    private fun rawHolds(tag: Tag, ndef: Ndef, wanted: ByteArray): Boolean? {
        val raw = Type2Raw.of(tag) ?: return null
        ndef.close()
        return try {
            raw.use {
                it.connect()
                val cc = it.read(3)
                if ((cc[0].toInt() and 0xFF) != 0xE1) return null
                Type2Tlv.ndefMessage(readDataArea(it, (cc[2].toInt() and 0xFF) * 8))?.contentEquals(wanted)
            }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }

    /** [rawHolds], read once more before a mismatch calls the tag faulty (as the NDEF read-back is, board B32). */
    private fun rawHoldsTwice(tag: Tag, ndef: Ndef, wanted: ByteArray): Boolean =
        rawHolds(tag, ndef, wanted) != false || rawHolds(tag, ndef, wanted) != false

    private fun clearRestOf(tag: Tag, expected: String): TagResult {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            val msg = readMessage(it) ?: return TagResult.Failed(NOT_READ)
            if (!msg.toByteArray().contentEquals(messageFor(expected).toByteArray())) {
                return TagResult.Failed("This isn't the tag you just wrote. Nothing was changed.")
            }
            return TagResult.RestCleared(clearRest(tag, it))
        }
    }

    /**
     * After a backup was written and checked, or a tag erased: overwrite with zeros the data area
     * after its TLVs' terminator, where Android's write leaves the old bytes, and read it back. Only
     * on a Type 2 tag ([Type2Raw]: NTAG, MIFARE Ultralight and compatible chips) whose layout
     * [Type2Memory.freePages] is sure of, and only those pages: never the lock or configuration
     * pages after the data area. [ndef] is closed for the raw I/O (one technology at a time). Never
     * throws: the backup, or the empty tag, is already fine.
     */
    private fun clearRest(tag: Tag, ndef: Ndef): Rest {
        val raw = Type2Raw.of(tag) ?: return Rest.NotPossible
        ndef.close()
        return try {
            raw.use {
                it.connect()
                val data: ByteArray
                val pages: IntRange
                try {
                    val cc = it.read(3)
                    if ((cc[0].toInt() and 0xFF) != 0xE1) return Rest.NotPossible
                    // A capability container claiming more than the chip has would put zeros on its lock and settings pages
                    // (boards H3, F16): only a chip whose real size is known is cleared.
                    val claimed = (cc[2].toInt() and 0xFF) * 8
                    if (claimed > (chipDataBytes(it) ?: 0)) return Rest.NotPossible
                    data = readDataArea(it, claimed)
                    pages = Type2Memory.freePages(data) ?: return Rest.NotPossible
                } catch (e: TagLostException) {
                    throw e
                } catch (e: IOException) {
                    return Rest.NotPossible // a page it won't read: not a layout to write to blindly
                }
                val zeros = ByteArray(4)
                fun clear(from: ByteArray) {
                    for (page in pages) if (!Type2Memory.page(from, page).contentEquals(zeros)) it.put(page, zeros)
                }
                try {
                    clear(data)
                } catch (e: TagLostException) {
                    throw e
                } catch (e: IOException) {
                    // Refused. Once may be a command that reached the chip damaged; a page that refuses twice is
                    // read-only, or protected: only then would trying again, with the password, do any good.
                    it.reselect()
                    try {
                        clear(readDataArea(it, data.size))
                    } catch (e: TagLostException) {
                        throw e
                    } catch (e: IOException) {
                        it.reselect()
                        val on = ntagState(it)?.config?.protection.let { p -> p != null && p != Protection.Off }
                        return if (on) Rest.Interrupted else Rest.NotPossible
                    }
                }
                if (Type2Memory.allZero(readDataArea(it, data.size), pages)) Rest.Cleared else Rest.Interrupted
            }
        } catch (e: IOException) {
            Rest.Interrupted
        } catch (e: SecurityException) {
            Rest.Interrupted // "tag out of date": it left the field
        }
    }

    /** On a connected [raw]: the bytes of data its chip really has room for, from where READ wraps; null if unknown. */
    private fun chipDataBytes(raw: Type2Raw): Int? {
        val pages = ntagState(raw)?.let { it.identity.lastPage + 1 } ?: Type2Memory.wrapPage(raw::read)
        return pages?.let(Type2Memory::dataBytes)
    }

    /**
     * [Ndef.getMaxSize], which Android takes from the capability container, but never more than the chip has (board F16):
     * Android would write a message that long over the lock and settings pages. As Android says if the chip's size isn't
     * known. [ndef] is closed for the raw reads and connected again afterwards.
     */
    private fun roomOn(tag: Tag, ndef: Ndef): Int {
        val raw = Type2Raw.of(tag) ?: return ndef.maxSize
        ndef.close()
        return try {
            raw.use {
                it.connect()
                val claimed = (it.read(3)[2].toInt() and 0xFF) * 8
                val over = claimed - (chipDataBytes(it) ?: claimed)
                if (over > 0) (ndef.maxSize - over).coerceAtLeast(0) else ndef.maxSize
            }
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            ndef.maxSize
        } finally {
            ndef.connect()
        }
    }

    /** The data area from page 4, [size] bytes; READ returns four pages at a time. */
    private fun readDataArea(raw: Type2Raw, size: Int): ByteArray {
        val out = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val pages = raw.read(Type2Memory.FIRST_DATA_PAGE + offset / 4)
            pages.copyInto(out, offset, 0, minOf(pages.size, size - offset))
            offset += pages.size
        }
        return out
    }

    /**
     * A Type 2 tag's raw READ and WRITE ([Type2Memory]'s commands) through NfcA, so they work on any
     * Type 2 chip. Android offers MifareUltralight only when the UID starts with 04h (NXP), so
     * NTAG213-compatible chips from other makers would be left out (board finding B12). Type 2
     * chips answer with SAK 00h; [of] is null for any other tag.
     */
    private class Type2Raw(private val nfcA: NfcA) :
        Closeable,
        ChipLink,
        ChipReader {
        /** The tag's UID in hex (not secret), to remember what a chip answered. */
        val uid: String = TagUid.hex(nfcA.tag.id)

        fun connect() = nfcA.connect()

        /**
         * 16 bytes (4 pages) from [page]. AOSP reports a NAK as a plain IOException, other phones as a reply of one byte:
         * [ChipRefused] either way. No answer is a TagLostException.
         */
        override fun read(page: Int): ByteArray {
            val r = try {
                nfcA.transceive(Type2Memory.readCommand(page))
            } catch (e: TagLostException) {
                throw e
            } catch (e: IOException) {
                throw ChipRefused("READ $page: ${e.message}")
            }
            if (r.size < 16) throw ChipRefused("READ $page: ${r.size} bytes")
            return r.copyOf(16)
        }

        /** Throws if the chip refused it. The reply isn't relied on: whatever is written is read back afterwards. */
        fun put(page: Int, data: ByteArray) {
            nfcA.transceive(Type2Memory.writeCommand(page, data))
        }

        /**
         * AOSP hands over an ACK as the byte 0Ah, and reports a NAK as a plain IOException; some phones pass a NAK on as
         * another byte. No answer is a TagLostException, which goes to the caller.
         */
        override fun write(page: Int, data: ByteArray): ChipLink.Reply = try {
            val r = nfcA.transceive(Type2Memory.writeCommand(page, data))
            when {
                r.size != 1 -> ChipLink.Reply.Unclear
                (r[0].toInt() and 0x0F) == 0x0A -> ChipLink.Reply.Accepted
                else -> ChipLink.Reply.Refused
            }
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            ChipLink.Reply.Refused
        }

        override fun auth(pwd: ByteArray): ByteArray? = pwdAuth(pwd)

        /** Android selects the tag anew; the field stays on. */
        override fun reselect() {
            nfcA.close()
            nfcA.connect()
        }

        /**
         * GET_VERSION's 8 bytes, or null if the chip refused it (a MIFARE Ultralight or Ultralight C
         * does). A refused command ends the chip's session: send nothing after a null.
         */
        override fun version(): ByteArray? =
            refusedAsNull { nfcA.transceive(NtagChip.GET_VERSION) }?.takeIf { it.size == 8 }

        /**
         * PWD_AUTH with [pwd]: the chip's PACK if it accepted it, null if it refused (the wrong password,
         * or no password support). As with [version], a refusal ends the session.
         */
        fun pwdAuth(pwd: ByteArray): ByteArray? =
            refusedAsNull { nfcA.transceive(byteArrayOf(0x1B) + pwd) }?.takeIf { it.size == 2 }

        /**
         * Android reports a chip's NAK as an IOException (or, on some phones, a reply of one byte); a tag
         * that left the field is a TagLostException, which is passed on.
         */
        private fun refusedAsNull(command: () -> ByteArray): ByteArray? = try {
            command()
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            null
        }

        override fun close() = nfcA.close()

        companion object {
            fun of(tag: Tag): Type2Raw? = NfcA.get(tag)?.takeIf { it.sak.toInt() == 0 }?.let(::Type2Raw)
        }
    }

    private fun read(tag: Tag, withInfo: Boolean): TagResult {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            val msg = readMessage(it) ?: return TagResult.Failed(
                "The tag is empty, or couldn't be read properly. Hold the tag still against the phone and try again.",
            )
            val text = firstText(msg) ?: return TagResult.Failed("There's no SeedTag backup on this tag.")
            // The message as Android parsed it can match while the bytes on the tag don't (board H2: a record
            // header encoded differently, room for hidden bytes): on a Type 2 tag, compare its memory as well.
            val read = differences(msg, text)
            // Null if the bytes couldn't be compared.
            val raw = if (read.isEmpty()) rawHolds(tag, it, messageFor(text).toByteArray()) else null
            return TagResult.Read(
                text,
                if (raw == false) listOf(RAW_DIFFERS) else read,
                if (withInfo) chipInfo(tag, it) else null,
                TagUid.hex(tag.id),
                memoryCompared = raw != null,
            )
        }
    }

    /** Which chip each tag is, for as long as the app runs. */
    private val chips = ChipCheck()

    /** On a connected [raw], just before writing: which chip it is and its settings, from READs only ([ChipCheck.state]). */
    private fun ntagState(raw: Type2Raw): NtagState? = chips.state(raw.uid, raw)

    /**
     * The chip and its protection against changes ([ChipCheck.check]), for the end of every scan that only reads: Back up's
     * and Erase's first, and Check a tag's. Never fails: a tag that moved away meanwhile has [TagInfo.checked] false.
     * [ndef] is closed for the raw I/O and stays closed.
     */
    private fun chipInfo(tag: Tag, ndef: Ndef): TagInfo {
        // Read first, with the NDEF connection still open: from the capability container, already read.
        val readOnly = !ndef.isWritable
        val raw = Type2Raw.of(tag) ?: return TagInfo(null, readOnly = readOnly)
        return try {
            ndef.close()
            raw.use {
                it.connect()
                chips.check(it.uid, it).info
            }
        } catch (e: Exception) {
            ChipCheck.Found.Unsure.info
        }.copy(readOnly = readOnly)
    }

    /**
     * Whether the tag has a write password in force, just before writing to it: plain READs only
     * ([ntagState]). False if unknown. [ndef] is closed
     * for the raw reads and connected again afterwards.
     */
    private fun isProtected(tag: Tag, ndef: Ndef): Boolean {
        val raw = Type2Raw.of(tag) ?: return false
        ndef.close()
        return try {
            raw.use {
                it.connect()
                ntagState(it)?.let { st -> st.config.protection != Protection.Off } ?: false
            }
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            false
        } finally {
            ndef.connect()
        }
    }

    /** As a [differences] line: the message reads like SeedTag's, but the tag's memory holds other bytes for it. */
    private const val RAW_DIFFERS = "the backup's record stored with other bytes in the tag's memory (Android reads " +
        "both as the same)"

    /**
     * How [msg], whose first Text record holds [text], differs from what SeedTag writes ([messageFor] with
     * the exact Base64), each as the end of "This tag has …". Empty for a tag SeedTag wrote. Only the
     * message: what's on the tag outside it needs a raw read (TODO.md, H3 and H4).
     */
    private fun differences(msg: NdefMessage, text: String): List<String> {
        val out = mutableListOf<String>()
        val record =
            msg.records.first { it.tnf == NdefRecord.TNF_WELL_KNOWN && it.type.contentEquals(NdefRecord.RTD_TEXT) }
        val others = msg.records.filter { it !== record }
        // Board C6: what makes any phone open something when it touches the tag, said on its own.
        if (others.any(::opensSomething)) {
            out += NdefText.OPENS_SOMETHING
        } else if (others.isNotEmpty()) {
            out += "other records besides the backup"
        }
        if (record.id.isNotEmpty()) out += "an ID on the backup's record"
        out += NdefText.differences(record.payload)
        if (out.isEmpty() && !msg.toByteArray().contentEquals(messageFor(text).toByteArray())) {
            out += "a record laid out differently"
        }
        return out
    }

    /** A link, a Smart Poster, an Android Application Record or a MIME record: Android acts on any of them. */
    private fun opensSomething(r: NdefRecord): Boolean = when (r.tnf) {
        NdefRecord.TNF_ABSOLUTE_URI, NdefRecord.TNF_MIME_MEDIA, NdefRecord.TNF_EXTERNAL_TYPE -> true

        NdefRecord.TNF_WELL_KNOWN -> r.type.contentEquals(NdefRecord.RTD_URI) ||
            r.type.contentEquals(NdefRecord.RTD_SMART_POSTER)

        else -> false
    }

    private fun lock(tag: Tag, req: TagRequest.Lock, report: (TagStep) -> Unit): TagResult {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            // Locking is permanent: only the tag that was just written or verified.
            val msg = readMessage(it) ?: return TagResult.Failed(NOT_READ)
            if (firstText(msg) != req.expected) {
                return TagResult.Failed("This isn't the tag you last wrote or checked. Nothing was changed.")
            }
            // Board C6: whatever else is on the tag would stay there for good.
            if (!msg.toByteArray().contentEquals(messageFor(req.expected).toByteArray())) {
                return TagResult.Failed(
                    MORE_THAN_BACKUP,
                )
            }
            // An NTAG21x, or a lookalike with its layout: SeedTag writes the lock itself and reads it back.
            Type2Raw.of(tag)?.let { raw ->
                it.close()
                lockNtag(raw, req, report)?.let { result -> return result }
                it.connect() // not one: Android's lock, below
            }
            // Android reports a tag as not writable from its capability container alone, which can be
            // set without the lock bits: SeedTag made no change and can't tell whether it's permanent.
            if (!it.isWritable) return TagResult.AlreadyReadOnly(checked = false)
            if (!it.canMakeReadOnly()) return TagResult.CantMakeReadOnly
            report(TagStep("Making the tag read-only", 2, LOCK_STEPS, writes = true))
            return try {
                if (it.makeReadOnly()) {
                    TagResult.Locked(checked = false)
                } else {
                    TagResult.Failed(
                        "Android couldn't make the tag read-only. If an earlier try was cut short, part of the tag " +
                            "may already be read-only for good. Reading the tag works either way.",
                    )
                }
            } catch (e: IOException) {
                // The lock bits and the capability container are separate writes: some may be done, for good.
                TagResult.Failed(
                    "The tag moved away before the tag was fully read-only, so part of the tag may already be " +
                        "read-only for good. Reading the tag still works either way. Check the tag again, then hold " +
                        "the same tag still and tap **Make tag read-only** again.",
                    changedTag = true,
                )
            }
        }
    }

    /**
     * Make tag read-only on an NTAG21x layout (board B2, B3, #11): the settings frozen (CFGLCK, AUTH0 FFh),
     * the dynamic lock bytes on the chip's own page (Android's lock puts them after the capability container's
     * data area, which misses them on an NTAG215/216 without a Lock Control TLV), the capability container's
     * read-only byte, then the static lock bytes, which also lock page 3. Only what [NtagLock.missing] says is
     * written: lock bits can only be set, so a lock cut short is finished by the next tap. Everything is read
     * back after a new session. Null if [raw] isn't an NTAG21x layout: Android's lock then.
     */
    private fun lockNtag(raw: Type2Raw, req: TagRequest.Lock, report: (TagStep) -> Unit): TagResult? {
        var wrote = false
        try {
            raw.use { r ->
                r.connect()
                // Writes follow: no GET_VERSION here. Verify identified the chip just before.
                val state = ntagState(r) ?: return null
                val chip = state.identity.chip
                if (!state.identity.genuine && !req.lookalike) {
                    // Verify didn't show it as a lookalike, but only GET_VERSION there tells NXP's chips apart.
                    return TagResult.Failed(
                        "SeedTag couldn't confirm that this is an original chip. Nothing was changed. Check the tag " +
                            "again, holding the tag still, then decide.",
                        detail = "GET_VERSION didn't identify NXP's chip on this tap – it may be an NTAG21x lookalike",
                    )
                }
                if (state.config.protection != Protection.Off) {
                    // Made read-only, its settings frozen: the protection goes first, with this backup's password.
                    val unlock = req.unlock ?: return TagResult.Failed(PROTECTED_LOCK)
                    switchOff(r, state, unlock, LOCK_STEPS, report)?.let { failed -> return failed }
                    wrote = true
                }
                if (r.read(3).let { (it[0].toInt() and 0xFF) == 0xE1 && (it[3].toInt() and 0xFF) == 0 }) {
                    onlyTheBackup(r, chip, req.expected, report) { wrote = true }?.let { return it }
                }
                fun read() =
                    NtagLock(chip, r.read(0), r.read(chip.dynLockPage), state.config.reread(r.read(chip.cfgPage)))
                val before = read()
                if (before.complete) return TagResult.AlreadyReadOnly(checked = true)
                report(TagStep("Making the tag read-only", 2, LOCK_STEPS, writes = true))
                try {
                    for (part in before.missing) {
                        val (page, data) = before.write(part)
                        wrote = true
                        r.put(page, data)
                    }
                } catch (e: TagLostException) {
                    throw e
                } catch (e: IOException) {
                    // Refused: the read-back says what's still missing.
                }
                // A fresh session: after a refused write the chip has ended this one.
                r.close()
                r.connect()
                val after = read()
                if (after.complete) return TagResult.Locked(checked = true)
                return TagResult.Failed(
                    "Not every part of the tag stayed read-only (" +
                        after.missing.map { LOCK_PARTS_PLAIN.getValue(it) }.distinct().joinToString() +
                        "). What's done stays done – hold the same tag still to finish.",
                    detail = "Missing: " + after.missing.joinToString { LOCK_PARTS.getValue(it) } + ".",
                    changedTag = true,
                )
            }
        } catch (e: Exception) {
            // After a write, whatever broke the session: part of the lock may be on the tag for good.
            if (!wrote) throw e
            return TagResult.Failed(
                "The tag moved away too early, and isn't fully read-only yet. What's done stays done, and the rest " +
                    "can be finished – hold the same tag still.",
                changedTag = true,
            )
        }
    }

    /**
     * Before the first lock write, in the same session (board F26): nothing but the backup, stored as SeedTag writes it,
     * between page 4 and the lock page. What lies after it is zeroed and read back; the lock would keep it for good, and on
     * an NTAG215 or 216 no other step reaches the last pages. Null if that's all there is. Not asked of a tag already marked
     * read-only, whose pages may be locked: only the rest of its lock is left to do. [wrote]: called before the first write.
     */
    private fun onlyTheBackup(
        r: Type2Raw,
        chip: NtagChip,
        expected: String,
        report: (TagStep) -> Unit,
        wrote: () -> Unit,
    ): TagResult? {
        val message = messageFor(expected).toByteArray()
        fun look() = Type2Memory.frozen(readDataArea(r, (chip.dynLockPage - Type2Memory.FIRST_DATA_PAGE) * 4), message)
        val before = look()
        if (before !is Type2Memory.Frozen.Clean) return TagResult.Failed(MORE_THAN_BACKUP)
        if (before.clear.isEmpty()) return null
        report(TagStep(CLEARING, 2, LOCK_STEPS, writes = true))
        wrote()
        try {
            before.clear.forEach { r.put(it, ByteArray(4)) }
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            // Refused: the next look says what's left. A refusal ends the session.
            r.reselect()
        }
        if (look() == Type2Memory.Frozen.Clean(emptyList())) return null
        return TagResult.Failed(
            "This tag still holds something besides the backup, and SeedTag couldn't clear that data. SeedTag didn't " +
                "make the tag read-only, because read-only would keep that data for good. Write the backup to a new " +
                "tag instead.",
            changedTag = true,
        )
    }

    /** What each part of [NtagLock] is, in plain words. */
    private val LOCK_PARTS_PLAIN = mapOf(
        NtagLock.Part.Settings to "the tag's settings",
        NtagLock.Part.Data to "part of the tag's data",
        NtagLock.Part.Marked to "the read-only mark",
        NtagLock.Part.Static to "part of the tag's data",
    )

    /** What each part of [NtagLock] is, for the technical detail. */
    private val LOCK_PARTS = mapOf(
        NtagLock.Part.Settings to "the tag's settings",
        NtagLock.Part.Data to "the dynamic lock bytes (data from page 16 on)",
        NtagLock.Part.Marked to "the read-only mark",
        NtagLock.Part.Static to "the static lock bytes (data up to page 15)",
    )

    private const val CANT_PROTECT = "This tag can't be protected against changes. Nothing was changed."
    private const val PROTECTED_BACKUP =
        "This tag is protected against changes, so nothing can be written over the backup without the backup's " +
            "password. Nothing was changed."
    private const val PROTECTED_ERASE =
        "This tag is protected against changes – type the backup's password first. Nothing was changed."

    /**
     * Its protection came off on this tap, and then the tag refused the write: like switching it on, that may count only
     * once the chip restarts (board F5). Not a tag that refuses writes.
     */
    private const val JUST_OFF =
        "The tag's protection is off now. Take the tag a hand's width away, wait two seconds, then hold the tag to " +
            "the phone again to finish."
    private const val PROTECTED_LOCK =
        "This tag is protected against changes – check the tag again with the backup's password, then make the tag " +
            "read-only. Nothing was changed."
    private const val NOT_OURS =
        "This tag's protection has a password that doesn't belong to this backup, so SeedTag can't remove the " +
            "protection. Nothing was changed."

    /** The view model zeroed the secret (a wipe) after this scan was armed. */
    private const val CLEARED = "SeedTag cleared the opened backup in the meantime. Nothing was changed. Check the " +
        "tag again."
    private const val CLEARED_SECRET = "SeedTag cleared the password in the meantime. Nothing was changed."
    private const val CLEARED_BACKUP =
        "SeedTag cleared the password in the meantime. The backup is on the tag. Open **Check a tag** to see whether " +
            "the tag is protected."
    private const val REST_LEFT =
        "The backup is on the tag, but the tag moved while SeedTag was clearing older data. Hold the tag still to " +
            "finish."
    private const val NOT_THIS_TAG = "This isn't the tag you just checked. Nothing was changed."

    /**
     * The first part of every Protect and Unprotect tap: the tag holds exactly [expected] (an NDEF read,
     * which a write password never blocks). Null if it does; the NDEF connection is closed either way.
     */
    private fun notHolding(tag: Tag, expected: String, exact: Boolean = false): TagResult? {
        val ndef = Ndef.get(tag) ?: return TagResult.Failed(NOT_READ)
        ndef.use {
            it.connect()
            val msg = readMessage(it) ?: return TagResult.Failed(NOT_READ)
            if (firstText(msg) != expected) return TagResult.Failed(NOT_THIS_TAG)
            // Board C6: protecting a tag that holds more than the backup would protect that too.
            if (exact && !msg.toByteArray().contentEquals(messageFor(expected).toByteArray())) {
                return TagResult.Failed(MORE_THAN_BACKUP)
            }
            return null
        }
    }

    private const val MORE_THAN_BACKUP =
        "This tag holds something besides the backup, exactly as SeedTag writes it, and SeedTag won't make that " +
            "permanent. Write the backup to a new tag instead. Nothing was changed."

    /**
     * Before a content check: the chip's UID or NFC counter mirror switched off, if it's on (board C2). A torn CFG0
     * write can switch it on; the chip then shows ASCII in place of the backup's bytes, so the tag no longer reads as
     * the backup and every content check would refuse it for good. Only CFG0's mirror bits change; on a protected
     * tag only with this backup's password ([pwd], [pack]). Null when there was nothing to do (or nothing SeedTag
     * can do), so the content check decides.
     */
    private fun mirrorOff(tag: Tag, pwd: ByteArray?, pack: ByteArray?): TagResult.Failed? {
        val raw = Type2Raw.of(tag) ?: return null
        raw.use { r ->
            r.connect()
            val state = ntagState(r) ?: return null
            val config = state.config
            if (!config.mirrorOn || config.settingsLocked) return null
            if (config.protection != Protection.Off) {
                if (pwd == null || pack == null) return null
                val answer = r.pwdAuth(pwd)
                if (answer == null || !answer.contentEquals(pack)) return null
            }
            val cfgPage = state.identity.chip.cfgPage
            val cfg0 = config.cfg0With(config.auth0)
            r.put(cfgPage, cfg0)
            if (!config.reread(r.read(cfgPage)).settingsAre(cfg0, config.cfg1)) {
                return TagResult.Failed(
                    "Couldn't put the tag's settings right. Hold the tag still and try again.",
                    changedTag = true,
                )
            }
        }
        return null
    }

    /**
     * One tap of protecting the tag that holds the backup, or of testing its protection ([Protector]), from Check a tag.
     * Protection covers writes only (PROT 0) and never locks anyone out (AUTHLIM 0), from page 2 on
     * ([NtagConfig.AUTH0_ON]): reading stays open to every phone. The secret is copied, and the copies zeroed.
     */
    private fun protect(tag: Tag, req: TagRequest.Protect, report: (TagStep) -> Unit): TagResult {
        val raw = Type2Raw.of(tag) ?: return TagResult.Failed(CANT_PROTECT)
        val pwd = TagKey.ntagPwd(req.secret)
        val pack = TagKey.ntagPack(req.secret)
        try {
            if (pwd.all { it == 0.toByte() } && pack.all { it == 0.toByte() }) return TagResult.Failed(CLEARED)
            mirrorOff(tag, pwd, pack)?.let { return it }
            notHolding(tag, req.expected, exact = true)?.let { return it }
            raw.use { r ->
                r.connect()
                // Writes follow: no GET_VERSION here. Verify identified the chip just before.
                val state = ntagState(r) ?: return TagResult.Failed(CANT_PROTECT)
                if (!state.identity.genuine && !req.otherMaker && state.config.protection == Protection.Off) {
                    return TagResult.OtherMaker(state.identity.chip)
                }
                return when (val step = protector(r, state, pwd, pack, report).tap(req.misses, clearAll = false)) {
                    Protector.Step.SwitchedOn -> TagResult.ProtectSwitchedOn
                    else -> undecided(step) ?: TagResult.ProtectChecked(step.guarded ?: Guarded.Untested)
                }
            }
        } finally {
            pwd.fill(0)
            pack.fill(0)
        }
    }

    private fun protector(r: Type2Raw, state: NtagState, pwd: ByteArray, pack: ByteArray, report: (TagStep) -> Unit) =
        Protector(r, state.identity, pwd, pack) { doing ->
            val label = when (doing) {
                Protector.Doing.Clearing -> CLEARING
                Protector.Doing.SwitchingOn -> "Switching the protection on"
                Protector.Doing.Testing -> "Checking that the tag refuses changes without your password"
            }
            report(TagStep(label, 2, PROTECT_STEPS, writes = true))
        }

    /** What Protect and Back up's last taps make of a [Protector] step that decided nothing; null for the others. */
    private fun undecided(step: Protector.Step): TagResult? = when (step) {
        Protector.Step.HoldAgain -> TagResult.ProbeTaken

        Protector.Step.OtherPassword ->
            TagResult.Failed(
                "This tag is already protected with another password. SeedTag can't change that password. " +
                    "Nothing was changed.",
            )

        Protector.Step.NotStored ->
            TagResult.Failed(
                "The tag didn't accept the password just stored. Hold the tag still to store the password again.",
                changedTag = true,
            )

        else -> null
    }

    /**
     * Back up's last taps ([TagRequest.Finish]), each with the tag taken away and held again: the backup read afresh and
     * compared, as after formatting a blank tag, the old data after it cleared, then, with a guard, one [Protector] tap:
     * switched on, or tested. A chip that isn't NXP's is protected only if the user said so ([Guard.otherMaker]).
     */
    private fun finish(tag: Tag, req: TagRequest.Finish, report: (TagStep) -> Unit): TagResult {
        val guard = req.guard
        val pwd = guard?.let { TagKey.ntagPwd(it.secret) }
        val pack = guard?.let { TagKey.ntagPack(it.secret) }
        try {
            mirrorOff(tag, pwd, pack)?.let { return it }
            val checked = checkWritten(tag, req.expected)
            if (checked !is TagResult.Written) return checked
            val rest = checked.rest
            val raw = Type2Raw.of(tag) ?: return TagResult.BackupChecked(Guarded.NotPossible, rest)
            raw.use { r ->
                r.connect()
                // The whole check: a copy's tag wasn't scanned before, and NXP's chip or not decides the question.
                val first = when (val found = chips.check(r.uid, r)) {
                    is ChipCheck.Found.Ntag -> found.state

                    ChipCheck.Found.Other, ChipCheck.Found.Unreadable -> return TagResult.BackupChecked(
                        Guarded.NotPossible,
                        rest,
                    )

                    ChipCheck.Found.Unsure -> throw TagLostException()
                }
                val on = first.config.protection != Protection.Off
                if (guard == null || pwd == null || pack == null) {
                    // On although there's no password for it now: an earlier tap switched it on, and it was cleared since.
                    return TagResult.BackupChecked(if (on) Guarded.Untested else Guarded.Declined, rest)
                }
                if (pwd.all { it == 0.toByte() } && pack.all { it == 0.toByte() }) {
                    return TagResult.Failed(CLEARED_BACKUP)
                }
                if (!first.identity.genuine && !guard.otherMaker && !on) {
                    return TagResult.OtherMaker(first.identity.chip)
                }
                // A protected tag refuses the clearing too, so none is protected while old data is left on it.
                if (rest == Rest.Interrupted && !on) return TagResult.Failed(REST_LEFT)
                r.reselect() // the check may have ended the session
                val step = protector(r, first, pwd, pack, report).tap(req.misses, clearAll = true)
                undecided(step)?.let { return it }
                val cleared = if (rest == Rest.Interrupted) Rest.Cleared else rest // by the step, with the password
                return step.guarded?.let { TagResult.BackupChecked(it, cleared) } ?: TagResult.BackupSwitchedOn(cleared)
            }
        } finally {
            pwd?.fill(0)
            pack?.fill(0)
        }
    }

    /** Switch the write password off (AUTH0 past the last page). PWD and PACK stay on the chip, unused. */
    private fun unprotect(tag: Tag, req: TagRequest.Unprotect, report: (TagStep) -> Unit): TagResult {
        val raw = Type2Raw.of(tag) ?: return TagResult.Failed(CANT_PROTECT)
        if (req.secret.all { it == 0.toByte() }) return TagResult.Failed(CLEARED)
        val pwd = TagKey.ntagPwd(req.secret)
        val pack = TagKey.ntagPack(req.secret)
        try {
            mirrorOff(tag, pwd, pack)?.let { return it }
        } finally {
            pwd.fill(0)
            pack.fill(0)
        }
        notHolding(tag, req.expected)?.let { return it }
        raw.use { r ->
            r.connect()
            // Writes follow: no GET_VERSION here. Verify identified the chip just before.
            val state = ntagState(r) ?: return TagResult.Failed(CANT_PROTECT)
            return switchOff(r, state, req.secret, PROTECT_STEPS, report) ?: TagResult.Unprotected
        }
    }

    /**
     * The protection against changes switched off with the password from [secret] (a backup's, [TagKey]), checked by
     * reading the settings back, in [r]'s session, which stays authenticated for writes that follow. Null when it's
     * off (or was already); a failure, with nothing changed, if the password isn't this backup's or the settings are
     * frozen. [steps]: the tap's step count, for the progress line.
     */
    private fun switchOff(
        r: Type2Raw,
        state: NtagState,
        secret: ByteArray,
        steps: Int,
        report: (TagStep) -> Unit,
    ): TagResult.Failed? {
        val chip = state.identity.chip
        val config = state.config
        val pwd = TagKey.ntagPwd(secret)
        val pack = TagKey.ntagPack(secret)
        try {
            if (secret.all { it == 0.toByte() }) return TagResult.Failed(CLEARED_SECRET)
            if (config.protection == Protection.Off) {
                clearOurPack(r, chip, config, pack) // a retry after the tag moved away
                return null
            }
            if (config.settingsLocked) {
                return TagResult.Failed(
                    "This tag's settings are frozen for good, so the protection can't be removed. " +
                        "Nothing was changed.",
                )
            }
            val answer = r.pwdAuth(pwd)
            if (answer == null || !answer.contentEquals(pack)) return TagResult.Failed(NOT_OURS)
            report(TagStep("Removing the protection against changes", 2, steps, writes = true))
            val cfg0 = config.cfg0With(NtagConfig.AUTH0_OFF)
            r.put(chip.cfgPage, cfg0)
            val after = config.reread(r.read(chip.cfgPage))
            if (!after.settingsAre(cfg0, config.cfg1)) {
                return TagResult.Failed(
                    "Removing the protection didn't go through. Hold the tag still and try again.",
                    changedTag = true,
                )
            }
            clearOurPack(r, chip, after, pack)
            return null
        } finally {
            pwd.fill(0)
            pack.fill(0)
        }
    }

    /**
     * Before a write over Android's NDEF connection [ndef] to a protected tag: its protection switched off ([switchOff])
     * with [secret], so the write needs no password. [ndef] is closed for the raw I/O and connected again afterwards.
     */
    private fun removeProtection(
        tag: Tag,
        ndef: Ndef,
        secret: ByteArray?,
        steps: Int,
        report: (TagStep) -> Unit,
    ): TagResult.Failed? {
        if (secret == null) return TagResult.Failed(PROTECTED_BACKUP)
        val raw = Type2Raw.of(tag) ?: return TagResult.Failed(CANT_PROTECT)
        ndef.close()
        try {
            raw.use { r ->
                r.connect()
                val state = ntagState(r) ?: return TagResult.Failed(NOT_READ)
                return switchOff(r, state, secret, steps, report)
            }
        } finally {
            ndef.connect()
        }
    }

    /**
     * On a lookalike that lets anyone read the PACK back: zero it once the password is off, if it's this
     * backup's, so the tag reads as it did before Protect. (The password itself stays stored, unreadable,
     * as on an NXP chip.) Best effort: the password is already off, so a refused write changes nothing.
     */
    private fun clearOurPack(r: Type2Raw, chip: NtagChip, config: NtagConfig, pack: ByteArray) {
        if (config.protection != Protection.Off || !config.packReadable || !config.packIs(pack)) return
        try {
            r.put(chip.packPage, ByteArray(4))
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            // Refused: left as it is.
        }
    }

    /**
     * getNdefMessage() returns null both for an empty tag and for a failed read when the tag is
     * still in range afterwards. So: read twice, then fall back to the message Android read at
     * discovery (same tap). Null only if all three say the tag is empty.
     */
    private fun readMessage(ndef: Ndef): NdefMessage? = ndef.ndefMessage ?: ndef.ndefMessage ?: ndef.cachedNdefMessage

    /**
     * For a tag that every NDEF read called empty ([readMessage] null): on a Type 2 tag ([Type2Raw]),
     * read the TLVs from page 4 directly, and say whether an NDEF message is there after all. Then the reads failed
     * rather than found nothing, and writing without asking could destroy a backup. Other tag types,
     * and TLVs too odd to tell, count as empty, as before. [ndef] is closed for the raw read (one
     * technology at a time) and connected again afterwards.
     */
    private fun type2HoldsData(tag: Tag, ndef: Ndef): Boolean = (type2NdefLength(tag, ndef) ?: 0) > 0

    /** The NDEF TLV's length in a Type 2 tag's raw data area; null if it isn't one or the TLVs can't be read. */
    private fun type2NdefLength(tag: Tag, ndef: Ndef): Int? {
        val raw = Type2Raw.of(tag) ?: return null
        ndef.close()
        try {
            val data = raw.use {
                it.connect()
                it.read(4) + it.read(8) // pages 4 to 11
            }
            return Type2Tlv.ndefLength(data)
        } finally {
            ndef.connect()
        }
    }

    /**
     * Android offers only NdefFormatable when its NDEF check at discovery failed, which a too-quick
     * tap can cause on a tag that already holds data. The capability container says whether it's
     * NDEF-formatted: on a Type 2 tag (MIFARE Ultralight, NTAG and compatible chips), byte 0 of page 3 is E1h; on a
     * Type 5 tag (ICODE, ST25TV), byte 0 of block 0 is E1h or E2h. On a MIFARE Classic, the
     * application directory (sector 0, readable with its public key A0A1A2A3A4A5h only once it's NDEF-formatted)
     * lists NDEF's application ID, 03E1h, for some sector. Other tag types can't be checked and are formatted
     * as before.
     */
    private fun looksNdefFormatted(tag: Tag): Boolean {
        MifareClassic.get(tag)?.use {
            it.connect()
            // A factory-fresh tag keeps its transport keys: the directory's key doesn't open sector 0.
            if (!it.authenticateSectorWithKeyA(0, MifareClassic.KEY_MIFARE_APPLICATION_DIRECTORY)) return false
            return MifareMad.listsNdef(it.readBlock(1), it.readBlock(2))
        }
        Type2Raw.of(tag)?.use {
            it.connect()
            return (it.read(3)[0].toInt() and 0xFF) == 0xE1
        }
        NfcV.get(tag)?.use {
            it.connect()
            // READ SINGLE BLOCK 0, unaddressed, high data rate. Reply: flags, then the block.
            val r = it.transceive(byteArrayOf(0x02, 0x20, 0x00))
            if (r.size < 2 || (r[0].toInt() and 0x01) != 0) throw IOException("block 0 not readable")
            val cc0 = r[1].toInt() and 0xFF
            return cc0 == 0xE1 || cc0 == 0xE2
        }
        return false
    }

    /**
     * Where an empty NDEF message would go on a Type 2 tag set up for NDEF that holds none ([Type2Tlv.preparePosition],
     * as an offset into the data area), null if that isn't such a tag. Reads only.
     */
    private fun type2PreparePosition(tag: Tag): Int? {
        Type2Raw.of(tag)?.use {
            it.connect()
            val cc = it.read(3)
            if ((cc[0].toInt() and 0xFF) != 0xE1) return null
            return Type2Tlv.preparePosition(readDataArea(it, (cc[2].toInt() and 0xFF) * 8))
        }
        return null
    }

    /**
     * [TagRequest.Prepare]: on the tag with [uid], if it's still set up for NDEF without an NDEF message, write
     * `03 00 FE` (an empty NDEF TLV and the terminator) where its TLVs end, only in its data area, and read it back.
     */
    private fun prepare(tag: Tag, uid: ByteArray): TagResult {
        if (!(tag.id ?: ByteArray(0)).contentEquals(uid)) {
            return TagResult.Failed(
                "This isn't the tag you scanned. Nothing was changed. Tap **Cancel** and scan the tag again.",
            )
        }
        val raw = Type2Raw.of(tag) ?: return TagResult.Failed(NOT_READ)
        raw.use {
            it.connect()
            val cc = it.read(3)
            if ((cc[0].toInt() and 0xFF) != 0xE1) return TagResult.Failed(NOT_READ)
            val size = (cc[2].toInt() and 0xFF) * 8
            val data = readDataArea(it, size)
            val at = Type2Tlv.preparePosition(data)
                ?: return TagResult.Failed("This tag doesn't need preparing any more. Nothing was changed.")
            val wanted = data.copyOf()
            byteArrayOf(0x03, 0x00, 0xFE.toByte()).copyInto(wanted, at)
            // Only the pages the three bytes touch, each read first: the rest of each page stays as it was.
            for (page in at / 4..(at + 2) / 4) {
                it.put(Type2Memory.FIRST_DATA_PAGE + page, wanted.copyOfRange(page * 4, page * 4 + 4))
            }
            val back = readDataArea(it, size)
            return if (back.contentEquals(wanted)) {
                TagResult.Prepared
            } else {
                TagResult.Failed(
                    "The tag didn't take the data – the tag's content isn't what SeedTag wrote. The tag may be " +
                        "read-only. Use another tag.",
                )
            }
        }
    }

    /** UIDs (not secret) of blank tags that didn't answer the size probe: they're formatted without one. */
    private val unprobeable: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * NDEF bytes a blank Type 2 tag will have once formatted, or null if unknown. A blank tag has no
     * capability container to say, so the size comes from where READ wraps back to page 0, probed
     * from small to large so that a known chip is never asked for a page it doesn't have. 7 bytes
     * are kept for the TLVs, as on a formatted tag (137 of the Ultralight C's 144). An unknown chip
     * may refuse a probe, which ends the session: it's remembered and not probed again.
     */
    private fun blankCapacity(tag: Tag): Int? {
        val raw = Type2Raw.of(tag) ?: return null
        val uid = TagUid.hex(tag.id)
        if (uid in unprobeable) return null
        return try {
            raw.use {
                it.connect()
                val pages = Type2Memory.wrapPage(it::read)
                if (pages == null) unprobeable += uid
                pages?.let(Type2Memory::dataBytes)?.minus(7)
            }
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            unprobeable += uid
            null
        }
    }

    private fun firstText(msg: NdefMessage?): String? = msg?.records?.firstOrNull {
        it.tnf == NdefRecord.TNF_WELL_KNOWN && it.type.contentEquals(NdefRecord.RTD_TEXT)
    }?.let { NdefText.decodePayload(it.payload) }
}
