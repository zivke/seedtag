// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The chip answered, and said no (a NAK, or a reply too short to be one), as opposed to a tag that didn't answer. */
class ChipRefused(message: String) : IOException(message)

/**
 * The commands [ChipCheck] needs, none of which writes. [ChipRefused] if the chip refused one; any other IOException
 * means that nothing came back, which says nothing about the chip: the tag may just have moved.
 */
interface ChipReader {
    /** READ: 16 bytes, 4 pages, from [page]. */
    fun read(page: Int): ByteArray

    /** GET_VERSION: its 8 bytes, null if the chip refused it. */
    fun version(): ByteArray?

    /** A new session; has to follow a refusal, which ends the session. */
    fun reselect()
}

/** An NTAG21x, or a chip with its layout: which it is, and its settings as READ returned them. */
class NtagState(val identity: NtagIdentity, val config: NtagConfig) {
    val info: TagInfo
        get() = TagInfo(
            identity,
            config.protection,
            config.settingsLocked,
            config.mirrorOn,
            auth0 = config.auth0,
            writesOnly = config.writesOnly,
        )
}

/**
 * Which chip a tag is, the same way for every scan (board F6, F17, F18). A phone and a tag lose commands all the time,
 * so nothing is concluded from one: only a refusal says something about a chip, and only when it's repeated.
 *
 * What GET_VERSION settled is remembered by UID (not secret) for as long as the app runs.
 */
class ChipCheck {
    private val identities = ConcurrentHashMap<String, NtagIdentity>()

    /** Chips without the NTAG21x layout, or with another chip's version. */
    private val others: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Times a chip, having answered every READ, went silent at GET_VERSION and wasn't there right after. */
    private val silent = ConcurrentHashMap<String, Int>()

    sealed interface Found {
        val info: TagInfo

        class Ntag(val state: NtagState) : Found {
            override val info get() = state.info
        }

        /** Not an NTAG21x, nor one that works like it. */
        data object Other : Found {
            override val info get() = TagInfo(null)
        }

        /** It says it's as big as an NTAG21x, but refuses to show part of its memory: another app's password, most likely (board F36). */
        data object Unreadable : Found {
            override val info get() = TagInfo(null, unreadable = true)
        }

        /** The tag moved too much to tell. */
        data object Unsure : Found {
            override val info get() = TagInfo(null, checked = false)
        }
    }

    /**
     * The whole check, on a connected [chip] whose UID is [uid] in hex: up to [TRIES] tries, each in a new session. It may
     * leave the session ended: start a new one before sending anything else.
     */
    fun check(uid: String, chip: ChipReader): Found {
        var refusedReads = 0
        var refusedVersion = 0
        var ntagSize = false
        for (n in 1..TRIES) {
            try {
                if (n > 1) chip.reselect()
                val head = chip.read(0)
                ntagSize = NtagChip.forCcSize(head[14].toInt() and 0xFF) != null
                val state = state(uid, chip, head) ?: return Found.Other
                if (identities.containsKey(uid)) return Found.Ntag(state)
                // Another maker's serial number: not NXP's, whatever it answers, and some don't answer at all.
                if ((head[0].toInt() and 0xFF) != NtagChip.NXP) return remember(uid, state)
                val version = try {
                    chip.version()
                } catch (e: IOException) {
                    // No answer. If the tag is still there, the chip has none to give; if not, it may have moved. One that
                    // goes quiet here on scan after scan doesn't know the command either.
                    if ((silent.merge(uid, 1, Int::plus) ?: 0) >= SILENCES) return Found.Ntag(state)
                    chip.reselect()
                    if (!chip.read(0).contentEquals(head)) throw e
                    null
                }
                if (version == null) {
                    if (++refusedVersion == TRIES) return remember(uid, state)
                    continue
                }
                val identity =
                    NtagIdentity.combine(head, state.identity, version) ?: run {
                        others += uid
                        return Found.Other
                    }
                return remember(uid, NtagState(identity, state.config))
            } catch (e: ChipRefused) {
                refusedReads++
            } catch (e: IOException) {
                // Nothing learned.
            }
        }
        // A chip that was identified before doesn't become another one.
        if (refusedReads < TRIES || identities.containsKey(uid)) return Found.Unsure
        return if (ntagSize) Found.Unreadable else Found.Other
    }

    private fun remember(uid: String, state: NtagState): Found {
        identities[uid] = state.identity
        silent -= uid
        return Found.Ntag(state)
    }

    /**
     * One look with READs only, just before writing: null if it isn't an NTAG21x or a lookalike with its layout. A chip
     * [check] hasn't settled counts as a lookalike here. Throws what [chip] throws.
     */
    fun state(uid: String, chip: ChipReader): NtagState? = state(uid, chip, chip.read(0))

    private fun state(uid: String, chip: ChipReader, head: ByteArray): NtagState? {
        if (uid in others) return null
        if ((head[12].toInt() and 0xFF) != 0xE1) return null // not formatted (yet): nothing to remember
        val size = head[14].toInt() and 0xFF
        identities[uid]?.takeIf {
            size == it.chip.ccSize
        }?.let { return NtagState(it, NtagConfig(it, chip.read(it.chip.cfgPage))) }
        val layout = NtagIdentity.byLayout(head, chip::read) ?: run {
            if (NtagChip.forCcSize(size) != null) others += uid
            return null
        }
        return NtagState(layout, NtagConfig(layout, chip.read(layout.chip.cfgPage)))
    }

    private companion object {
        /** All of them have to be refused at a READ, or all at GET_VERSION, for that to say something about the chip. */
        const val TRIES = 3

        /** As [silent]: a chip that ends its session there takes this many scans. */
        const val SILENCES = 3
    }
}
