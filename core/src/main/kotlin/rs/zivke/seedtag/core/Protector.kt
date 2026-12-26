// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * The raw commands [Protector] needs, on one tag held to the phone. A tag that leaves (or doesn't answer) makes any of
 * them throw, which ends the tap; nothing was learned about the chip then.
 */
interface ChipLink {
    /** READ: 16 bytes, 4 pages, from [page]. */
    fun read(page: Int): ByteArray

    /** WRITE: [data] (4 bytes) to [page], and what the chip answered. */
    fun write(page: Int, data: ByteArray): Reply

    /** PWD_AUTH: the chip's PACK, or null if it refused [pwd]. */
    fun auth(pwd: ByteArray): ByteArray?

    /**
     * A new session: ends an authentication, and has to follow a refusal, which ends the session. The chip keeps its
     * power, so settings it applies only when it restarts aren't applied by this.
     */
    fun reselect()

    enum class Reply {
        Accepted,

        /** The chip said no. */
        Refused,

        /** The phone passed on something that is neither. */
        Unclear,
    }
}

/**
 * One tap of protecting a tag against changes with the write password [pwd] / [pack] ([TagKey]), for Back up's last
 * taps and Check a tag's (board F3). Every tap starts from what the chip holds, so one cut short anywhere is finished
 * by the next.
 *
 * A chip may apply a new AUTH0 only once it restarts, which takes leaving the phone's field: both chips tested do. So a
 * tap that writes the settings tests nothing ([Step.SwitchedOn]), and one that tests writes no settings. A test that a
 * page fails may still mean the tag wasn't far enough away; only the [MAX_MISSES]th counts against the chip.
 *
 * The test writes a page's own bytes back without the password and goes by the reply: nothing on the tag changes,
 * whatever the chip does, and a tap cut short leaves nothing behind.
 */
class Protector(
    private val link: ChipLink,
    private val identity: NtagIdentity,
    private val pwd: ByteArray,
    private val pack: ByteArray,
    /** Called just before the first write of each kind, for the progress line. */
    private val report: (Doing) -> Unit = {},
) {
    enum class Doing { Clearing, SwitchingOn, Testing }

    enum class Step {
        /** The settings are on the chip. Whether it enforces them shows only after it was away: hold it again. */
        SwitchedOn,

        /** The test write went through: perhaps the tag hasn't been away. Count it, and hold it again. */
        HoldAgain,

        /** Writes are refused without the password and accepted with it. */
        Protected,

        /** On, with this password, but this phone and chip don't show whether it's enforced. */
        Untested,

        /** The chip takes writes without the password, however often it was away. Switched off again. */
        NotEnforced,

        /** As [NotEnforced], but switching it off didn't go through. */
        NotEnforcedOn,

        /** The backup's pages are refused without the password, but the lock bytes or the settings aren't. Left on. */
        Partly,

        /** This chip can't be protected: its settings are frozen, it shows its password, or it doesn't take the settings. */
        NotPossible,

        /** Protected with a password that isn't this one. Nothing was changed. */
        OtherPassword,

        /** The chip didn't accept the password just stored: the protection is off, and the next tap stores it again. */
        NotStored,
    }

    private val chip = identity.chip
    private val zeros = ByteArray(4)

    private fun settings() = NtagConfig(identity, link.read(chip.cfgPage))

    /**
     * [misses]: earlier taps that ended in [Step.HoldAgain]. [clearAll]: zero whatever is left after the backup on a tag
     * that's protected already (Back up; an unprotected one is cleared before this). Otherwise only [PATTERN], which only a
     * test cut short leaves, is cleared.
     */
    fun tap(misses: Int, clearAll: Boolean): Step {
        val config = settings()
        if (config.protection == Protection.Off) {
            if (config.settingsLocked || config.passwordReadable) return Step.NotPossible
            report(Doing.SwitchingOn)
            link.write(chip.pwdPage, pwd).orReselect()
            link.write(chip.packPage, pack + byteArrayOf(0, 0)).orReselect()
            link.reselect()
            // Before anything is switched on, the chip must accept the password just stored, and not show it.
            if (settings().passwordReadable) return Step.NotPossible
            if (!authenticate()) return Step.NotStored
            return switchOn(config)
        }
        val data = dataArea()
        // The whole pages after the backup; none if it fills the data area.
        val spare = Type2Memory.freePages(data)?.toList() ?: emptyList()
        val left =
            spare.filter { p ->
                Type2Memory.page(data, p).let { if (clearAll) !it.contentEquals(zeros) else it.contentEquals(PATTERN) }
            }
        if (left.isNotEmpty()) {
            if (!authenticate()) return Step.OtherPassword
            report(Doing.Clearing)
            for (p in left) link.write(p, zeros).orReselect(authenticated = true)
            link.reselect()
        }
        if (!config.asSeedTagSets) {
            if (!authenticate()) return Step.OtherPassword
            if (config.settingsLocked) return Step.Partly // nobody can put it right any more
            report(Doing.SwitchingOn)
            return switchOn(config)
        }
        return test(config, spare.lastOrNull(), misses)
    }

    /** A chip that refused a write ended the session: a new one, so what follows works. */
    private fun ChipLink.Reply.orReselect(authenticated: Boolean = false) {
        if (this != ChipLink.Reply.Refused) return
        link.reselect()
        if (authenticated) authenticate()
    }

    /** Twice, since a chip also refuses a command that reached it damaged. */
    private fun authenticate(): Boolean {
        repeat(2) {
            if (link.auth(pwd)?.contentEquals(pack) == true) return true
            link.reselect()
        }
        return false
    }

    /** In an authenticated session: CFG1 only if it differs, then CFG0 with AUTH0 on, read back. */
    private fun switchOn(config: NtagConfig): Step {
        val cfg0 = config.cfg0With(NtagConfig.AUTH0_ON)
        val cfg1 = config.cfg1WritesOnly()
        repeat(2) {
            // Only if it differs (board F35): a torn write there could freeze the settings for good.
            if (!settings().cfg1.contentEquals(cfg1)) {
                link.write(chip.cfgPage + 1, cfg1).orReselect(
                    authenticated = true,
                )
            }
            link.write(chip.cfgPage, cfg0).orReselect(authenticated = true)
            if (settings().settingsAre(cfg0, cfg1)) return Step.SwitchedOn
        }
        // The chip doesn't take what SeedTag sets. Off, rather than half on.
        return if (switchedOff(config)) Step.NotPossible else Step.NotEnforcedOn
    }

    private fun switchedOff(config: NtagConfig): Boolean {
        link.write(chip.cfgPage, config.cfg0With(NtagConfig.AUTH0_OFF)).orReselect()
        return settings().protection == Protection.Off
    }

    /** The data area, as long as [chip]'s own: [identity] was recognised by where its memory ends. */
    private fun dataArea(): ByteArray {
        val data = ByteArray(chip.ccSize * 8)
        for (o in data.indices step 16) {
            link.read(Type2Memory.FIRST_DATA_PAGE + o / 4).copyInto(
                data,
                o,
                0,
                minOf(16, data.size - o),
            )
        }
        return data
    }

    /** [spare]: the last whole page after the backup, null if there's none. */
    private fun test(config: NtagConfig, spare: Int?, misses: Int): Step {
        report(Doing.Testing)
        // The data; the lock bytes, with which anyone could make the tag read-only for good; and the settings.
        val pages = listOfNotNull(spare, LOCK_PAGE, chip.cfgPage)
        val taken = mutableListOf<Int>()
        var unclear = false
        for (page in pages) {
            when (link.write(page, link.read(page).copyOf(4))) {
                ChipLink.Reply.Accepted -> taken += page

                ChipLink.Reply.Refused -> link.reselect()

                ChipLink.Reply.Unclear -> {
                    unclear = true
                    link.reselect()
                }
            }
            if (taken.isNotEmpty()) break
        }
        if (taken.isNotEmpty()) {
            if (misses + 1 < MAX_MISSES) return Step.HoldAgain
            // The data pages were refused: they are protected, only the rest isn't.
            if (spare != null && taken.first() != spare) return Step.Partly
            return notEnforced(config)
        }
        // The other half: the same write with the password goes through. So it's the password the chip goes by, not a
        // page that takes no writes, or a phone that hides the replies.
        if (!authenticate()) return Step.OtherPassword
        val control = spare ?: LOCK_PAGE
        if (!unclear &&
            link.write(control, link.read(control).copyOf(4)) == ChipLink.Reply.Accepted
        ) {
            return Step.Protected
        }
        link.reselect()
        return if (spare == null) Step.Untested else testByContent(config, spare, misses)
    }

    /**
     * For a phone that doesn't pass the chip's replies on: write [PATTERN] to the [spare] page and read it back, first
     * without the password, then with it. Zeroed again at the end; if the tap is cut short, by the next one.
     */
    private fun testByContent(config: NtagConfig, spare: Int, misses: Int): Step {
        fun holds(data: ByteArray) = link.read(spare).copyOf(4).contentEquals(data)
        if (!holds(zeros)) return Step.Untested
        link.write(spare, PATTERN)
        link.reselect()
        val taken = holds(PATTERN)
        if (!authenticate()) return Step.OtherPassword
        if (!taken) {
            link.write(spare, PATTERN)
            link.reselect()
        }
        val withPassword = holds(PATTERN)
        if (!authenticate()) return Step.OtherPassword
        link.write(spare, zeros)
        return when {
            !taken -> if (withPassword) Step.Protected else Step.Untested
            misses + 1 < MAX_MISSES -> Step.HoldAgain
            else -> notEnforced(config)
        }
    }

    private fun notEnforced(config: NtagConfig): Step {
        authenticate()
        return if (switchedOff(config)) Step.NotEnforced else Step.NotEnforcedOn
    }

    companion object {
        /** Taps whose test write may go through before it counts against the chip. */
        const val MAX_MISSES = 3

        /** The static lock bytes' page. A write only ever sets bits there, so its own bytes change nothing. */
        private const val LOCK_PAGE = 2

        /** "STAG", for [testByContent]; earlier builds' only test. */
        val PATTERN: ByteArray get() = byteArrayOf(0x53, 0x54, 0x41, 0x47)
    }
}
