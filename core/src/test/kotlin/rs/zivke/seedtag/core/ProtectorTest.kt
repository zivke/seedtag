// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rs.zivke.seedtag.core.Protector.Step
import java.io.IOException

/**
 * [Protector] against a simulated NTAG213: every kind of chip seen or feared, a tag pulled away at every write with
 * every kind of torn byte, and lifts too short for the chip to restart. It models the datasheet and the device tests so
 * far, not a real chip: what a phone and a tag do is in the manual test plan.
 */
class ProtectorTest {

    private class Gone : IOException("the tag left")

    private enum class Kind {
        /** Applies AUTH0 only when it restarts: the NXP NTAG213 and the NTAG215 lookalike tested. */
        Latched,
        AtOnce,

        /** Takes the password and AUTH0, and enforces nothing. */
        NeverEnforces,

        /** Acknowledges AUTH0 02h, and doesn't store it. */
        RejectsAuth0,

        /** Enforces the password for the data, not for the lock bytes' page (as with AUTH0 03h). */
        LeavesPage2Open,
    }

    /** How the phone reports the chip's answers. */
    private enum class Phone { PassesReplies, HidesReplies }

    private class Tear(val write: Int, val byte: Int)

    private inner class Chip(
        val kind: Kind,
        val phone: Phone = Phone.PassesReplies,
        val tear: Tear? = null,
        message: ByteArray = this@ProtectorTest.message,
    ) : ChipLink {
        val memory = ByteArray(45 * 4)
        private var auth0InForce = 0xFF
        private var authenticated = false
        private var dead = false // after a refusal, until reselect
        var writes = 0

        /** Every page written, in order. */
        val written = mutableListOf<Int>()

        init {
            byteArrayOf(0x04, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77).copyInto(memory, 0)
            byteArrayOf(0xE1.toByte(), 0x10, 0x12, 0).copyInto(memory, 12)
            message.copyInto(memory, 16)
            memory[0x29 * 4 + 3] = 0xFF.toByte()
        }

        var auth0: Int
            get() = memory[0x29 * 4 + 3].toInt() and 0xFF
            set(v) {
                memory[0x29 * 4 + 3] = v.toByte()
            }

        /** Away from the field long enough to restart. */
        fun restart() {
            auth0InForce = auth0
            authenticated = false
            dead = false
        }

        private fun page(p: Int) = memory.copyOfRange(4 * p, 4 * p + 4)
        private fun limit() = when (kind) {
            Kind.NeverEnforces -> 0xFF
            Kind.AtOnce -> auth0
            else -> auth0InForce
        }

        override fun read(page: Int): ByteArray {
            if (dead) throw Gone()
            val out = ByteArray(16)
            for (i in 0 until 4) {
                val p = (page + i) % 45
                if (p != 0x2B && p != 0x2C) page(p).copyInto(out, 4 * i)
            }
            return out
        }

        override fun write(page: Int, data: ByteArray): ChipLink.Reply {
            if (dead) throw Gone()
            assertTrue("a write outside the tag: $page", page in 2..0x2C && page != 3 && page != 0x28)
            val open = kind == Kind.LeavesPage2Open && page == 2
            if (page >= limit() && !authenticated && !open) {
                dead = true
                return if (phone == Phone.PassesReplies) ChipLink.Reply.Refused else ChipLink.Reply.Unclear
            }
            writes++
            written += page
            val torn = tear?.write == writes
            val now = page(page)
            // A tear can leave any byte that was changing; the others stay.
            val to = if (torn) {
                ByteArray(4) {
                    if (now[it] ==
                        data[it]
                    ) {
                        now[it]
                    } else {
                        tear!!.byte.toByte()
                    }
                }
            } else {
                data.copyOf()
            }
            if (page ==
                2
            ) {
                for (i in 0 until 4) to[i] = if (i < 2) now[i] else (now[i].toInt() or data[i].toInt()).toByte()
            }
            if (!(kind == Kind.RejectsAuth0 && page == 0x29 && to[3] == 0x02.toByte())) to.copyInto(memory, 4 * page)
            if (torn) {
                dead = true
                throw Gone()
            }
            return if (phone == Phone.PassesReplies) ChipLink.Reply.Accepted else ChipLink.Reply.Unclear
        }

        override fun auth(pwd: ByteArray): ByteArray? {
            if (dead) throw Gone()
            authenticated = pwd.contentEquals(page(0x2B))
            if (!authenticated) dead = true
            return if (authenticated) page(0x2C).copyOf(2) else null
        }

        override fun reselect() {
            authenticated = false
            dead = false
        }
    }

    private val pwd = byteArrayOf(1, 2, 3, 4)
    private val pack = byteArrayOf(5, 6)
    private val identity = NtagIdentity(NtagChip.Ntag213, genuine = true)

    /** A 24-word backup's TLV and the terminator; the length is all that matters here. */
    private val message = byteArrayOf(0x03, 111) + ByteArray(111) { (it + 1).toByte() } + 0xFE.toByte()
    private val lastSpare = 0x27

    private fun protector(c: Chip) = Protector(c, identity, pwd, pack)

    private val ends = setOf(
        Step.Protected,
        Step.Untested,
        Step.NotEnforced,
        Step.NotEnforcedOn,
        Step.Partly,
        Step.NotPossible,
        Step.OtherPassword,
    )

    /** Taps until something is decided; the first [short] lifts leave the chip powered. Fails after 12 taps. */
    private fun run(
        c: Chip,
        short: Int = 0,
        clearAll: Boolean = true,
        taps: MutableList<Step?> = mutableListOf(),
    ): Step {
        var misses = 0
        c.restart()
        for (tap in 1..12) {
            val r = try {
                protector(c).tap(misses, clearAll)
            } catch (e: Gone) {
                null
            }
            taps += r
            when (r) {
                in ends -> return r!!
                Step.HoldAgain -> misses++
                Step.SwitchedOn -> misses = 0
                else -> Unit
            }
            if (r == null || tap > short) c.restart() else c.reselect()
        }
        throw AssertionError("no end after ${taps.size} taps: $taps")
    }

    private fun assertBackupUntouched(what: String, c: Chip) {
        assertArrayEquals(what, message, c.memory.copyOfRange(16, 16 + message.size))
        assertTrue(what, c.memory.copyOfRange(33 * 4, 40 * 4).all { it == 0.toByte() }) // no test pattern left
        assertEquals("$what: lock bytes", 0, c.memory[10].toInt() or c.memory[11].toInt())
        assertEquals("$what: CFGLCK", 0, c.memory[0x2A * 4].toInt() and 0x40)
    }

    @Test
    fun switchedOnThenTested() {
        val taps = mutableListOf<Step?>()
        val c = Chip(Kind.Latched)
        assertEquals(Step.Protected, run(c, taps = taps))
        assertEquals(listOf(Step.SwitchedOn, Step.Protected), taps)
        assertEquals(NtagConfig.AUTH0_ON, c.auth0)
        // CFG1 already was what SeedTag wants: never written (F35).
        assertFalse(0x2A in c.written)
        assertBackupUntouched("once", c)
    }

    @Test
    fun aTestWritesNoSettings() {
        val c = Chip(Kind.Latched)
        c.restart()
        assertEquals(Step.SwitchedOn, protector(c).tap(0, true))
        // Not lifted at all: the test write goes through, and nothing else is written.
        c.reselect()
        c.written.clear()
        assertEquals(Step.HoldAgain, protector(c).tap(0, true))
        assertEquals(listOf(lastSpare), c.written)
        c.restart()
        c.written.clear()
        assertEquals(Step.Protected, protector(c).tap(1, true))
        assertEquals(listOf(lastSpare), c.written) // only the control
    }

    @Test
    fun everyTearAndShortLiftEndsRight() {
        for (kind in Kind.entries) {
            for (phone in Phone.entries) {
                val want = when (kind) {
                    Kind.Latched, Kind.AtOnce -> Step.Protected

                    Kind.NeverEnforces -> Step.NotEnforced

                    Kind.RejectsAuth0 -> Step.NotPossible

                    // A phone that hides the replies can't tell: the data is protected.
                    Kind.LeavesPage2Open -> if (phone == Phone.PassesReplies) Step.Partly else Step.Protected
                }
                val tears = listOf<Tear?>(null) + (1..14).flatMap { n ->
                    listOf(0, 1, 2, 3, 0x10, 0x29, 0x2C, 0x2D, 0x40, 0x80, 0xC0, 0xFE, 0xFF).map { Tear(n, it) }
                }
                for (tear in tears) {
                    for (short in 0..2) {
                        val what = "$kind, $phone, write ${tear?.write} torn to ${tear?.byte}, $short short lifts"
                        val c = Chip(kind, phone, tear)
                        val end = try {
                            run(c, short)
                        } catch (e: AssertionError) {
                            throw AssertionError("$what: ${e.message}")
                        }
                        assertEquals(what, want, end)
                        assertBackupUntouched(what, c)
                        assertEquals(what, if (want == Step.Protected || want == Step.Partly) 0x02 else 0xFF, c.auth0)
                    }
                }
            }
        }
    }

    @Test
    fun oldDataOnAProtectedTag() {
        for (clearAll in listOf(true, false)) {
            val c = Chip(Kind.Latched)
            run(c)
            // An earlier build's test cut short, and old data: both written with the password.
            Protector.PATTERN.copyInto(c.memory, 4 * lastSpare)
            c.memory[4 * 0x25] = 7
            c.restart()
            assertEquals(Step.Protected, protector(c).tap(0, clearAll))
            assertTrue(c.memory.copyOfRange(4 * lastSpare, 4 * lastSpare + 4).all { it == 0.toByte() })
            assertEquals(if (clearAll) 0 else 7, c.memory[4 * 0x25].toInt())
        }
    }

    @Test
    fun anotherPasswordOrFrozenSettings() {
        val c = Chip(Kind.Latched)
        run(c)
        c.memory[0x2B * 4] = 99
        for (auth0 in listOf(0x02, 0x10)) {
            c.auth0 = auth0
            c.restart()
            c.written.clear()
            assertEquals(Step.OtherPassword, protector(c).tap(0, true))
            assertTrue(c.written.isEmpty())
        }
        val frozen = Chip(Kind.Latched).apply { memory[0x2A * 4] = 0x40 }
        assertEquals(Step.NotPossible, run(frozen))
        assertTrue(frozen.written.isEmpty())
        // On, not as SeedTag sets it, and frozen: nobody can put it right.
        val half = Chip(Kind.Latched)
        run(half)
        half.auth0 = 0x10
        half.memory[0x2A * 4] = 0x40
        assertEquals(Step.Partly, run(half))
    }

    @Test
    fun aBackupThatFillsTheTag() {
        // No spare page: the lock bytes' page is what's tested, with its own bytes.
        val full = byteArrayOf(0x03, 141.toByte()) + ByteArray(141) { 1 } + 0xFE.toByte()
        val c = Chip(Kind.Latched, message = full)
        assertEquals(Step.Protected, run(c))
        assertEquals(0, c.memory[10].toInt() or c.memory[11].toInt())
        assertEquals(Step.NotEnforced, run(Chip(Kind.NeverEnforces, message = full)))
        assertEquals(Step.Untested, run(Chip(Kind.Latched, Phone.HidesReplies, message = full)))
    }

    @Test
    fun aPageThatTakesNoWritesProvesNothing() {
        // The spare page locked by someone: refused with and without the password.
        val c = object : ChipLink {
            val chip = Chip(Kind.NeverEnforces)
            override fun read(page: Int) = chip.read(page)
            override fun write(page: Int, data: ByteArray) = if (page in 4..lastSpare || page == 2 ||
                page == 0x29 && data[3] == 2.toByte() && chip.auth0 == 2
            ) {
                ChipLink.Reply.Refused
            } else {
                chip.write(page, data)
            }
            override fun auth(pwd: ByteArray) = chip.auth(pwd)
            override fun reselect() = chip.reselect()
        }
        val p = Protector(c, identity, pwd, pack)
        assertEquals(Step.SwitchedOn, p.tap(0, true))
        assertEquals(Step.Untested, p.tap(0, true))
    }
}
