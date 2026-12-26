// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rs.zivke.seedtag.core.ChipCheck.Found
import java.io.IOException
import kotlin.random.Random

/** [ChipCheck] on simulated chips that lose commands, or have them damaged, at every point and at random (board F6, F17). */
class ChipCheckTest {

    private class Gone : IOException("no answer")

    /** What happens to one command on its way. */
    private enum class Fate { Fine, Lost, Damaged }

    private enum class Version { Ntag, Refuses, Silent, SilentAndEnds, Another }

    private class Chip(
        maker: Int = 0x04,
        val version: Version = Version.Ntag,
        val ccSize: Int = 0x12,
        val layout: Boolean = true,
        val readableTo: Int = 0x2C,
        val fate: (Int) -> Fate = { Fate.Fine },
    ) : ChipReader {
        val uid = "%02X112233445566".format(maker)
        private val memory = ByteArray(45 * 4)
        var commands = 0
        private var ended = false
        private var endedForGood = false

        init {
            byteArrayOf(maker.toByte(), 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77).copyInto(memory, 0)
            byteArrayOf(0xE1.toByte(), 0x10, ccSize.toByte(), 0).copyInto(memory, 12)
            if (layout) memory[0x28 * 4 + 3] = 0xBD.toByte()
            memory[0x29 * 4 + 3] = 0xFF.toByte()
        }

        private fun command() {
            if (ended) throw Gone()
            when (fate(commands++)) {
                Fate.Fine -> Unit

                Fate.Lost -> {
                    ended = true
                    throw Gone()
                }

                Fate.Damaged -> {
                    ended = true
                    throw ChipRefused("damaged")
                }
            }
        }

        override fun read(page: Int): ByteArray {
            command()
            if (page > readableTo) {
                ended = true
                throw ChipRefused("page $page")
            }
            return ByteArray(16) { memory[(page * 4 + it) % memory.size] }
        }

        override fun version(): ByteArray? {
            try {
                command()
            } catch (e: ChipRefused) {
                return null
            }
            return when (version) {
                Version.Ntag -> byteArrayOf(0, memory[0], 4, 2, 1, 0, 0x0F, 3)

                Version.Another -> byteArrayOf(0, 4, 3, 1, 1, 0, 0x0B, 3)

                Version.Refuses -> {
                    ended = true
                    null
                }

                Version.Silent -> {
                    ended = true
                    throw Gone()
                }

                Version.SilentAndEnds -> {
                    ended = true
                    endedForGood = true
                    throw Gone()
                }
            }
        }

        override fun reselect() {
            if (endedForGood) throw Gone()
            ended = false
        }

        fun nextTap() {
            ended = false
            endedForGood = false
        }
    }

    private fun ChipCheck.of(chip: Chip): Found {
        chip.nextTap()
        return check(chip.uid, chip)
    }
    private val Found.genuine get() = (this as Found.Ntag).state.identity.genuine

    @Test
    fun aSteadyTag() {
        assertTrue(ChipCheck().of(Chip()).genuine)
        assertEquals(Found.Other, ChipCheck().of(Chip(layout = false)))
        assertEquals(Found.Other, ChipCheck().of(Chip(ccSize = 0x06)))
        assertEquals(Found.Other, ChipCheck().of(Chip(version = Version.Another)))
    }

    @Test
    fun anotherMakersNumberIsNeverAskedForItsVersion() {
        for (v in Version.entries) {
            val chip = Chip(maker = 0x53, version = v)
            assertFalse(ChipCheck().of(chip).genuine)
            assertEquals(4, chip.commands) // pages 0, 28h, 2Ch, 29h
        }
    }

    @Test
    fun oneLostOrDamagedCommandChangesNothing() {
        for (fate in listOf(Fate.Lost, Fate.Damaged)) {
            for (at in 0..4) {
                assertTrue("$fate at $at", ChipCheck().of(Chip(fate = { if (it == at) fate else Fate.Fine })).genuine)
            }
        }
    }

    @Test
    fun aTagThatLeavesIsUnsureNotImpossible() {
        for (from in 0..4) {
            assertEquals(
                "$from",
                Found.Unsure,
                ChipCheck().of(Chip(fate = { if (it >= from) Fate.Lost else Fate.Fine })),
            )
        }
    }

    @Test
    fun aRealLookalikeWithNxpsNumber() {
        assertFalse(ChipCheck().of(Chip(version = Version.Refuses)).genuine)
        assertFalse(ChipCheck().of(Chip(version = Version.Silent)).genuine)
        // One that can't be reached again until the next tap: known after three of them, not never.
        val check = ChipCheck()
        val chip = Chip(version = Version.SilentAndEnds)
        assertEquals(listOf(Found.Unsure, Found.Unsure), List(2) { check.of(chip) })
        assertFalse(check.of(chip).genuine)
    }

    @Test
    fun partOfItUnreadable() {
        // Locked for reading from page 20h, or only the settings: the READs that begin there are refused.
        for (to in listOf(0x1F, 0x28)) assertEquals(Found.Unreadable, ChipCheck().of(Chip(readableTo = to)))
        assertTrue(ChipCheck().of(Chip(readableTo = 0x1F)).info.unreadable)
        // A smaller chip that refuses pages isn't one of these, and was never asked for them.
        assertEquals(Found.Other, ChipCheck().of(Chip(ccSize = 0x06, readableTo = 0x0F)))
    }

    @Test
    fun aKnownChipStaysWhatItIs() {
        val check = ChipCheck()
        assertTrue(check.of(Chip()).genuine)
        assertEquals(Found.Unsure, check.of(Chip(fate = { Fate.Damaged })))
        assertTrue(check.of(Chip()).genuine)
        assertTrue(check.state(Chip().uid, Chip())!!.identity.genuine)
        assertFalse(ChipCheck().state(Chip().uid, Chip())!!.identity.genuine) // not settled: a lookalike, to be safe
    }

    /** 10% of the commands lost and 3% damaged: a wrong answer is rare, and a "hold it still" not the rule. */
    @Test
    fun aTagAtTheEdgeOfTheField() {
        val random = Random(1)
        val found = List(20_000) {
            ChipCheck().of(
                Chip(
                    fate = {
                        random.nextInt(100).let { r ->
                            if (r < 10) {
                                Fate.Lost
                            } else if (r < 13) {
                                Fate.Damaged
                            } else {
                                Fate.Fine
                            }
                        }
                    },
                ),
            )
        }
        val wrong = found.count { it is Found.Other || it is Found.Unreadable || (it is Found.Ntag && !it.genuine) }
        val unsure = found.count { it == Found.Unsure }
        println("edge of the field: " + found.groupingBy { (it as? Found.Ntag)?.genuine ?: it }.eachCount())
        assertTrue("wrong: $wrong", wrong < 100) // 0.5%
        assertTrue("unsure: $unsure", unsure < 4_000)
    }
}
