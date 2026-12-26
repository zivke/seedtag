// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/** What the UI wants done with the next tag that touches the phone. */
sealed interface TagRequest {
    /** First Back up step: find out whether the tag can take a backup, and how big. Writes nothing. */
    data object Check : TagRequest

    /**
     * Write [text]; refuses to overwrite a non-empty tag unless it's the [overwrite] the user confirmed. [guard]:
     * protect the tag against changes on the next tap ([TagRequest.Finish]). [unlock]: the secret ([TagKey]) of the
     * backup on the tag, which switches its protection off first, once the overwrite is confirmed.
     */
    data class Write(
        val text: String,
        val overwrite: OverwriteTarget? = null,
        val guard: Guard? = null,
        val unlock: ByteArray? = null,
    ) : TagRequest

    /**
     * Back up's (and a copy's) last taps: read the tag afresh and check it holds exactly [expected], then, with [guard],
     * protect it against changes, one [Protector] tap each: switch it on ([TagResult.BackupSwitchedOn]), then test it
     * ([TagResult.BackupChecked]). [misses]: earlier tests the tag may not have been away for ([TagResult.ProbeTaken]).
     */
    class Finish(val expected: String, val guard: Guard?, val uid: String? = null, val misses: Int = 0) : TagRequest {
        fun accepting() = Finish(expected, guard?.copy(otherMaker = true), uid, misses)

        /** After a tap that wrote the settings: their test starts afresh. */
        fun switchedOn() = Finish(expected, guard, uid)
        fun missed() = Finish(expected, guard, uid, misses + 1)
    }

    /** Read the tag's text; with [withInfo], also its chip and write protection ([TagInfo]), for Verify. */
    data class Read(val withInfo: Boolean = false) : TagRequest

    /**
     * Make the tag that holds [expected] read-only. On an NTAG21x layout SeedTag writes the lock itself
     * ([NtagLock]); [lookalike]: the user accepted the warning for a chip that isn't NXP's. [unlock]: the backup's
     * secret ([TagKey]), which switches its protection against changes off first. [uid]: as [TagUid.admits].
     */
    data class Lock(
        val expected: String,
        val lookalike: Boolean = false,
        val unlock: ByteArray? = null,
        val uid: String? = null,
    ) : TagRequest

    /** The Erase tab, first tap: what the tag holds and whether it can be erased. Writes nothing. */
    data object Inspect : TagRequest

    /**
     * Erase [target]: overwrite all of its NDEF data with zeros, then leave it empty. [text]: its first
     * Text record when it was scanned (for a backup, the Base64 blob), so whatever describes that
     * backup can be cleared once it's gone; tag I/O doesn't use it. [unlock]: the backup's secret ([TagKey]), which
     * switches its protection against changes off first.
     */
    data class Erase(val target: OverwriteTarget, val text: String? = null, val unlock: ByteArray? = null) : TagRequest

    /** Finish [Rest.Interrupted]: clear the old data after the backup, if the tag holds exactly [expected]. */
    data class ClearRest(val expected: String, val uid: String? = null) : TagRequest

    /**
     * Write an empty NDEF message to the Type 2 tag with [uid], where its data area's TLVs end: it's set up for NDEF
     * (capability container E1h) but holds no NDEF message, which Android can't use (board B20e). Only while that's
     * still so; nothing else is written.
     */
    class Prepare(val uid: ByteArray) : TagRequest

    /**
     * Give the tag its write password ([TagKey]), only if it holds exactly [expected], or test the one it has: one
     * [Protector] tap, which goes by what the chip holds. [secret] is the view model's array (it zeroes it); tag I/O
     * copies it for each use. [otherMaker]: the user was warned that the chip isn't NXP's and went on; without it, such a
     * chip only gets [TagResult.OtherMaker] back. [misses]: as [Finish.misses].
     */
    class Protect(
        val expected: String,
        val secret: ByteArray,
        val otherMaker: Boolean = false,
        val uid: String? = null,
        val misses: Int = 0,
    ) : TagRequest {
        fun switchedOn() = Protect(expected, secret, otherMaker, uid)
        fun missed() = Protect(expected, secret, otherMaker, uid, misses + 1)
    }

    /** Switch the write password off again, only if the tag holds exactly [expected]. */
    class Unprotect(val expected: String, val secret: ByteArray, val uid: String? = null) : TagRequest
}

/**
 * Whether this request may write to the tag: everything but the reads ([TagRequest.Check], [TagRequest.Read],
 * [TagRequest.Inspect]). In split screen another app may get the tag too, so these wait for the full screen (board C27).
 */
val TagRequest.changesTag: Boolean
    get() = when (this) { // every kind named: a new one doesn't compile until it's sorted here
        TagRequest.Check, is TagRequest.Read, TagRequest.Inspect -> false

        is TagRequest.Write, is TagRequest.Finish, is TagRequest.Lock, is TagRequest.Erase, is TagRequest.ClearRest,
        is TagRequest.Prepare, is TagRequest.Protect, is TagRequest.Unprotect,
        -> true
    }

/**
 * The scans that follow a write or a read are bound to that tag (board C3), not only to its text: a copy holds the same
 * text as the original, so without the UID a copy's last scan would accept the original, and Lock, Protect or Erase's
 * relatives could act on whichever of the two came near the phone. UIDs are hex, as [hex]; not secret.
 */
object TagUid {
    fun hex(uid: ByteArray?): String = (uid ?: ByteArray(0)).joinToString("") { "%02x".format(it) }

    /** A UID that identifies the tag: not empty, and not a random one (4 bytes starting 08h, new on every tap). */
    fun fixed(uid: String?): Boolean = !uid.isNullOrEmpty() && !(uid.length == 8 && uid.startsWith("08"))

    /**
     * Whether a tag with [uid] may be the one with [expected]: the same UID, or [expected] doesn't identify a tag
     * (null: not bound; random: only its content can tell, which every scan checks as well).
     */
    fun admits(expected: String?, uid: String?): Boolean = !fixed(expected) || expected == uid
}

/**
 * Protection against changes for a backup being written: the write password from [secret] ([TagKey]), which the
 * view model owns and zeroes. [otherMaker]: the user chose to protect a chip that isn't NXP's anyway.
 */
data class Guard(val secret: ByteArray, val otherMaker: Boolean = false) {
    override fun equals(other: Any?) = other is Guard && other.secret === secret && other.otherMaker == otherMaker
    override fun hashCode() = System.identityHashCode(secret) * 31 + otherMaker.hashCode()
}

/** How a backup's tag ended up, as Back up's last tap found it ([TagResult.BackupChecked]). */
enum class Guarded {
    /** Protected against changes, and checked: writes are refused without the password, reading is open. */
    Protected,

    /** Switched on with this backup's password, but no later tap has tested that writes are refused. */
    Untested,

    /** The backup is protected, but the tag takes changes to its lock bytes or settings without the password. */
    Partly,

    /** Left unprotected: the user chose so, on a chip that isn't NXP's or (with technical details) on purpose. */
    Declined,

    /** This tag can't take a write password (not an NTAG21x layout, frozen settings, or a chip that doesn't take it). */
    NotPossible,

    /** The chip kept accepting a write without the password: it was switched off again. */
    NotEnforced,

    /** As [NotEnforced], but switching it off again didn't go through. */
    NotEnforcedOn,

    /**
     * Not protected yet: SeedTag cleared the password it needed (the app was left, or sat idle) before this tap.
     * *Check a tag* can protect it.
     */
    NotYet,
}

/** What a [Protector] tap decided about the tag; null if it takes another tap, or nothing was decided. */
val Protector.Step.guarded: Guarded?
    get() = when (this) {
        Protector.Step.Protected -> Guarded.Protected

        Protector.Step.Untested -> Guarded.Untested

        Protector.Step.Partly -> Guarded.Partly

        Protector.Step.NotEnforced -> Guarded.NotEnforced

        Protector.Step.NotEnforcedOn -> Guarded.NotEnforcedOn

        Protector.Step.NotPossible -> Guarded.NotPossible

        Protector.Step.SwitchedOn, Protector.Step.HoldAgain, Protector.Step.OtherPassword, Protector.Step.NotStored,
        -> null
    }

/**
 * The tag's data area after the backup, where Android's write leaves whatever was there before (the
 * end of a longer backup, or anything another app wrote).
 */
enum class Rest {
    /** Overwritten with zeros and read back, or zero already. */
    Cleared,

    /** Not a tag whose layout SeedTag knows (only NTAG and MIFARE Ultralight): older data may remain. */
    NotPossible,

    /** The tag moved away while it was being cleared: the backup is fine, older data may remain. */
    Interrupted,
}

/**
 * The non-empty tag the user agreed to overwrite: its UID and the NDEF message it held (not secret,
 * it's what anyone can read from the tag). Any other tag, or this one with different content, has
 * to be confirmed again.
 */
class OverwriteTarget(private val uid: ByteArray, private val message: ByteArray) {
    /** For [TagUid]. */
    val uidHex: String get() = TagUid.hex(uid)

    /**
     * Whether the tag with [uid] that holds [current] (its NDEF message's bytes; null if it holds
     * none, which matches a target that held none either) is this one.
     */
    fun matches(uid: ByteArray?, current: ByteArray?): Boolean =
        (current ?: ByteArray(0)).contentEquals(message) && (!uidStable || sameUid(uid))

    /**
     * Whether a tag with [uid] is certainly this tag, whatever it holds now: its UID is a fixed one and the same.
     * Erase uses it to finish an erase whose zero fill was cut short (board B20): the tag then holds no message
     * (the NDEF length is written as 0 first), which no longer matches what it held.
     */
    fun isSameTag(uid: ByteArray?): Boolean = uidStable && sameUid(uid)

    // Random UIDs (ISO 14443-3 NUIDs start with 08h) change on every tap: only the content can tell.
    private val uidStable = uid.isNotEmpty() && !(uid.size == 4 && uid[0] == 0x08.toByte())

    private fun sameUid(other: ByteArray?) = (other ?: ByteArray(0)).contentEquals(uid)
}

enum class TagContent {
    Empty,
    Backup,
    NewerBackup,
    Other,
    ;

    companion object {
        /**
         * What a tag holds: [empty] if it has no NDEF message or only empty records, else by its first
         * Text record's [text] ([SeedBox.kindOf]; null if there's none).
         */
        fun of(empty: Boolean, text: String?): TagContent = if (empty) {
            Empty
        } else {
            when (SeedBox.kindOf(text)) {
                SeedBox.Kind.Current -> Backup
                SeedBox.Kind.Newer -> NewerBackup
                SeedBox.Kind.NotBackup -> Other
            }
        }
    }
}

/**
 * What the Erase tab's scan found. [ndef]: it's NDEF-formatted (a blank tag has nothing to erase).
 * [text]: the first Text record (for a backup, the Base64 blob: not secret, anyone can read it from
 * the tag), so the password check needs no second scan. [target]: the tag and content an erase is
 * bound to, null if it can't be erased. [protected]: it's protected against changes; only a SeedTag backup can be
 * erased then, with its password, which removes the protection first ([target] is null otherwise). [malformed]: its NDEF data can't be parsed, e.g. after
 * a write or erase cut short ([content] is [TagContent.Other]); erasing is what fixes it.
 */
data class EraseCheck(
    val supported: Boolean,
    val ndef: Boolean,
    val writable: Boolean,
    val content: TagContent,
    val capacity: Int?,
    val text: String?,
    val target: OverwriteTarget?,
    val protected: Boolean = false,
    val malformed: Boolean = false,
)

/**
 * What the first Back up step found. [supported]: the tag can hold NDEF at all. [ndef]: it's
 * NDEF-formatted; if not, it's blank and gets formatted on the first write. [capacity]: bytes
 * for the NDEF message, null if unknown; for a blank tag it's [estimated] from the chip's memory.
 * [classic]: a MIFARE Classic tag, which many phones can't read at all, so the backup might not be
 * readable when it's needed. [canMakeReadOnly]: whether this phone can make it read-only for good, null
 * for a blank tag (not known before it's formatted). [chip]: which chip it is, for a write password
 * ([TagInfo.identity] null: not one SeedTag can protect), null if that couldn't be checked. [text]: its first Text
 * record (for a backup, the Base64 blob, not secret), so a protected backup's password can be checked without a
 * second scan.
 */
data class TagCheck(
    val supported: Boolean,
    val ndef: Boolean,
    val capacity: Int?,
    val estimated: Boolean = false,
    val writable: Boolean = true,
    val content: TagContent = TagContent.Empty,
    val classic: Boolean = false,
    val canMakeReadOnly: Boolean? = null,
    val chip: TagInfo? = null,
    val text: String? = null,
) {
    /** It has a write password in force: nothing can be written until it's removed. */
    val protected: Boolean get() = chip?.identity != null && chip.protection != Protection.Off

    /**
     * Protected, but by SeedTag, for the backup it holds ([text]): its password removes the protection as the new
     * backup is written over it.
     */
    val replaceable: Boolean
        get() = protected && chip?.protection == Protection.Write && content == TagContent.Backup && text != null

    /** Longest backup that fits, null if none does or the size is unknown. */
    val maxWords: Int? get() = capacity?.let(SeedBox::maxWordsFor)
    val tooSmall: Boolean get() = capacity != null && maxWords == null
    val usable: Boolean get() = supported && writable && !tooSmall && !protected
}

/**
 * What the tag I/O is doing right now, for the scan prompt: [step] of [of], or a single read when [of]
 * is 0. [writes]: the operation changes the tag, so it mustn't be interrupted (no Cancel meanwhile).
 */
data class TagStep(val label: String, val step: Int = 0, val of: Int = 0, val writes: Boolean = false)

sealed interface TagResult {
    data class Checked(val check: TagCheck) : TagResult

    /** [text] was written and read back; [rest]: what happened to the old data after it. */
    data class Written(val text: String, val rest: Rest, val uid: String? = null) : TagResult

    /** The result of [TagRequest.ClearRest]. */
    data class RestCleared(val rest: Rest) : TagResult

    /** A blank tag was formatted with [text], but couldn't be read back on the same tap. */
    data class WrittenUnchecked(val text: String, val uid: String? = null) : TagResult

    /**
     * [differences]: how the tag's message differs from what SeedTag writes; empty if it doesn't. [memoryCompared]: its
     * bytes in the chip's memory were compared too, not only what Android makes of them (board F28).
     */
    data class Read(
        val text: String,
        val differences: List<String> = emptyList(),
        val info: TagInfo? = null,
        val uid: String? = null,
        val memoryCompared: Boolean = true,
    ) : TagResult

    /**
     * Made read-only. [checked]: SeedTag wrote the lock itself and read every part back ([NtagLock]): data and
     * settings locked for good. Otherwise Android did it, and SeedTag can't check this chip's lock bits.
     */
    data class Locked(val checked: Boolean) : TagResult

    /**
     * Lock found the tag already not writable: nothing was changed. [checked]: SeedTag read its lock bits and
     * it's read-only for good; otherwise it can't tell whether that's permanent.
     */
    data class AlreadyReadOnly(val checked: Boolean) : TagResult

    /**
     * Lock found the right tag, but this phone can't make it read-only: nothing was changed, and holding
     * it again wouldn't help, so the scan ends.
     */
    data object CantMakeReadOnly : TagResult

    /** Tag already holds data; [existing] is its text if it was a Text record; [target] identifies it. */
    data class NotEmpty(val existing: String?, val target: OverwriteTarget) : TagResult
    data class Inspected(val check: EraseCheck) : TagResult

    /**
     * Every byte of the tag's NDEF data was overwritten with zeros, and the tag is now empty. [rest]:
     * whether its data area was then checked page by page ([Rest.Cleared]), couldn't be on this kind
     * of tag, or the tag moved away first.
     */
    data class Erased(val rest: Rest) : TagResult

    /**
     * [changedTag]: the tag may already have been changed (a write or an erase was interrupted), so the
     * message matters even when it arrives for a canceled scan. [retry]: the scan stays armed with this
     * request instead of the same one (Protect going back a step). [message] is plain; [detail], if any, is its
     * technical side (an exception's type, the chip's answer), shown only with technical details on.
     */
    data class Failed(
        val message: String,
        val changedTag: Boolean = false,
        val retry: TagRequest? = null,
        val detail: String? = null,
    ) : TagResult

    /**
     * Protect's first tap, or Back up's last: the chip isn't NXP's ([NtagIdentity.genuine]); no password was written,
     * the user decides.
     */
    data class OtherMaker(val chip: NtagChip) : TagResult

    /**
     * [TagRequest.Finish]: the tag holds exactly the backup, and [guarded] says how it's protected. [rest]: the old
     * data after the backup, cleared again on this tap.
     */
    data class BackupChecked(val guarded: Guarded, val rest: Rest) : TagResult

    /** Back up's or Erase's scan: set up for NDEF, but no NDEF message in its data area ([TagRequest.Prepare]). */
    class NoNdefData(val uid: ByteArray) : TagResult

    /** [TagRequest.Prepare] wrote the empty message and read it back. */
    data object Prepared : TagResult

    /** [TagRequest.Finish] switched the protection on; the next tap tests it. [rest]: as [BackupChecked.rest]. */
    data class BackupSwitchedOn(val rest: Rest) : TagResult

    /** [TagRequest.Protect] switched it on (or put it right); the next tap tests it. */
    data object ProtectSwitchedOn : TagResult

    /**
     * Finish or Protect: the test write went through, and changed nothing. Perhaps the tag wasn't away, so that its chip
     * could restart: the same again ([Protector.Step.HoldAgain]).
     */
    data object ProbeTaken : TagResult

    /** [TagRequest.Protect] ended; [guarded] is one of [Protector.Step.guarded]. */
    data class ProtectChecked(val guarded: Guarded) : TagResult
    data object Unprotected : TagResult
}

/** The record Erase fills a tag's NDEF area with: TNF unknown, no type, no ID, a payload of zeros. */
object EraseFiller {
    const val TNF_UNKNOWN = 5

    /** Bytes of a message holding the one filler record with [payload] bytes: short record up to 255. */
    fun messageSize(payload: Int): Int = payload + if (payload <= 255) 3 else 6

    /**
     * The payload size whose message is as close to [maxSize] bytes as an NDEF record can be: exactly,
     * except for a few sizes just above 255 bytes, where the short record format ends and up to 3
     * bytes at the end stay as they were.
     */
    fun payloadFor(maxSize: Int): Int {
        var n = (maxSize - 3).coerceAtLeast(0)
        while (n > 0 && messageSize(n) > maxSize) n--
        return n
    }

    /** A message of [records] records whose only one is a filler: what an interrupted erase leaves behind. */
    fun isFiller(records: Int, tnf: Int, type: ByteArray, payload: ByteArray): Boolean =
        records == 1 && tnf == TNF_UNKNOWN && type.isEmpty() && payload.all { it == 0.toByte() }
}

/**
 * Type 2 tag memory (NTAG, MIFARE Ultralight and compatible chips): 4-byte pages, the data area from
 * page 4, read with READ (16 bytes, 4 pages, from a page on) and written with WRITE (one page). Raw
 * commands, so they work on any Type 2 chip, also those Android doesn't offer as MifareUltralight.
 */
object Type2Memory {
    /** The data area starts here. */
    const val FIRST_DATA_PAGE = 4

    /** READ (30h): 16 bytes from [page]. The reader adds the CRC. */
    fun readCommand(page: Int): ByteArray {
        require(page in 0..255) { "page $page" }
        return byteArrayOf(0x30, page.toByte())
    }

    /** WRITE (A2h): [data] (4 bytes) to [page]. */
    fun writeCommand(page: Int, data: ByteArray): ByteArray {
        require(page in 0..255 && data.size == 4) { "page $page, ${data.size} bytes" }
        return byteArrayOf(0xA2.toByte(), page.toByte()) + data
    }

    /**
     * The tag pages Back up and Erase zero: the whole pages after the one that holds the TLVs'
     * terminator, to the end of the data area [data] (from page 4). Never the terminator's own page:
     * a write torn there could damage the message before it, and Android fills the rest of it with
     * zeros. Empty if the message runs to the end; null if [Type2Tlv.freeAfterTerminator] isn't sure
     * of the layout, so nothing may be written.
     */
    fun freePages(data: ByteArray): IntRange? {
        val free = Type2Tlv.freeAfterTerminator(data) ?: return null
        return FIRST_DATA_PAGE + (free + 3) / 4 until FIRST_DATA_PAGE + data.size / 4
    }

    /** The 4 bytes of tag page [page] in the data area [data] (from page 4). */
    fun page(data: ByteArray, page: Int): ByteArray =
        data.copyOfRange(4 * (page - FIRST_DATA_PAGE), 4 * (page - FIRST_DATA_PAGE) + 4)

    /** Whether every page of [pages] in the data area [data] is zero. */
    fun allZero(data: ByteArray, pages: IntRange): Boolean = pages.all { p -> page(data, p).all { it == 0.toByte() } }

    /**
     * What making a tag read-only would freeze besides the backup [message] (board F26): [data] is everything from page 4
     * up to the lock page, past the end the capability container gives on an NTAG215 and 216.
     */
    sealed interface Frozen {
        /** The message isn't stored as SeedTag writes it, or the layout is one SeedTag isn't sure of. */
        data object NotAsWritten : Frozen

        /** Only the backup, once these whole pages are zero; empty if they are already. */
        data class Clean(val clear: List<Int>) : Frozen

        /** Bytes right after the backup, in its own last page, that aren't zero: Android fills them with zeros. */
        data object Leftover : Frozen
    }

    fun frozen(data: ByteArray, message: ByteArray): Frozen {
        if (Type2Tlv.ndefMessage(data)?.contentEquals(message) != true) return Frozen.NotAsWritten
        val free = Type2Tlv.freeAfterTerminator(data) ?: return Frozen.NotAsWritten
        val pages = freePages(data) ?: return Frozen.NotAsWritten
        if ((free until minOf(data.size, (free + 3) / 4 * 4)).any { data[it] != 0.toByte() }) return Frozen.Leftover
        return Frozen.Clean(pages.filter { p -> page(data, p).any { it != 0.toByte() } })
    }

    /** Memory a Type 2 chip has for data, by its page count ([wrapPage]). */
    private val DATA_BYTES = mapOf(
        16 to 48, // MIFARE Ultralight
        20 to 48, // NTAG210, Ultralight EV1 MF0UL11
        41 to 128, // NTAG212, Ultralight EV1 MF0UL21
        42 to 144, // NTAG203
        44 to 144, // Ultralight C (READ goes up to 2Bh)
        45 to 144, // NTAG213
        46 to 144, // an NTAG213 lookalike with one more page (the FM11NT021)
        60 to 144, // Ultralight AES
        135 to 504, // NTAG215
        136 to 504, // a lookalike with one more page
        231 to 888, // NTAG216
        232 to 888, // a lookalike with one more page
    )

    /** How many bytes of data a chip of [pages] pages has room for, whatever its capability container says; null if unknown. */
    fun dataBytes(pages: Int): Int? = DATA_BYTES[pages]

    /** Pages probed for the wrap, from small chips to large, each a few pages before a known chip's end. */
    private val PROBES = intArrayOf(0x0D, 0x11, 0x27, 0x2A, 0x2B, 0x39, 0x84, 0x85, 0xE4, 0xE5)

    /**
     * The page count a blank Type 2 chip has, from where READ wraps back to page 0: [read] returns the
     * 16 bytes from a page. Null if a read doesn't give 16 bytes or there's no wrap in the probes. Its
     * exceptions (a lost tag, a refused page) go to the caller.
     */
    fun wrapPage(read: (Int) -> ByteArray): Int? {
        val head = read(0)
        if (head.size != 16) return null
        for (p in PROBES) {
            val r = read(p)
            if (r.size != 16) return null
            for (k in 1..3) if ((4 * k until 16).all { r[it] == head[it - 4 * k] }) return p + k
        }
        return null
    }
}

/**
 * What a write that threw left on the tag, from a read over a new connection (board B32): a tag that refuses
 * a write and one pulled away both make it throw, but only one of them changes anything.
 */
enum class AfterWrite {
    /** It holds what was being written: the write went through, only its reply was lost. */
    Written,

    /** It reads as before: the tag refused the write, or was pulled away before any of it. */
    Unchanged,

    /** Something else, or a malformed message: part of the write is on it. */
    Changed,

    /** It couldn't be read again: gone, most likely. */
    Unknown,
    ;

    companion object {
        /**
         * [before] and [now]: the message's bytes before the write and after it (null: no message); [written]:
         * [now] is what was being written.
         */
        fun of(before: ByteArray?, now: ByteArray?, written: Boolean): AfterWrite = when {
            written -> Written
            now == null || before == null -> if (now == null && before == null) Unchanged else Changed
            now.contentEquals(before) -> Unchanged
            else -> Changed
        }
    }
}

/**
 * A MIFARE Classic tag's application directory (MAD1, sector 0; NXP AN10787), as far as SeedTag needs it: whether
 * some sector is NDEF's (application ID 03E1h, NFC Forum). Used only to double-check a tag that Android offered as
 * blank: a directory that lists NDEF means it's formatted, so it's not formatted again without asking.
 */
object MifareMad {
    /**
     * Whether [block1] and [block2] (sector 0's blocks 1 and 2: CRC and info byte, then two bytes per sector 1 to 15)
     * list NDEF for some sector. Written as 03h E1h; the other byte order is accepted too, which at worst calls a
     * tag unreadable rather than blank.
     */
    fun listsNdef(block1: ByteArray, block2: ByteArray): Boolean {
        require(block1.size >= 16 && block2.size >= 16) { "a MIFARE Classic block is 16 bytes" }
        val entries = block1.copyOfRange(2, 16) + block2.copyOf(16)
        return entries.toList().chunked(2).any { (a, b) ->
            val x = a.toInt() and 0xFF
            val y = b.toInt() and 0xFF
            (x == 0x03 && y == 0xE1) || (x == 0xE1 && y == 0x03)
        }
    }
}
