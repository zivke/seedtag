// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rs.zivke.seedtag.core.BackAction
import rs.zivke.seedtag.core.Bip39
import rs.zivke.seedtag.core.EraseCheck
import rs.zivke.seedtag.core.Guard
import rs.zivke.seedtag.core.Guarded
import rs.zivke.seedtag.core.Haptic
import rs.zivke.seedtag.core.NtagChip
import rs.zivke.seedtag.core.NtagConfig
import rs.zivke.seedtag.core.Passphrase
import rs.zivke.seedtag.core.PasswordFix
import rs.zivke.seedtag.core.Pending
import rs.zivke.seedtag.core.Protection
import rs.zivke.seedtag.core.Rest
import rs.zivke.seedtag.core.SafetyLevel
import rs.zivke.seedtag.core.ScanPrompt
import rs.zivke.seedtag.core.Sealed
import rs.zivke.seedtag.core.SecretChars
import rs.zivke.seedtag.core.SeedBox
import rs.zivke.seedtag.core.SeedTagException
import rs.zivke.seedtag.core.TagCheck
import rs.zivke.seedtag.core.TagContent
import rs.zivke.seedtag.core.TagEffect
import rs.zivke.seedtag.core.TagFlow
import rs.zivke.seedtag.core.TagInfo
import rs.zivke.seedtag.core.TagNotice
import rs.zivke.seedtag.core.WordEntry
import rs.zivke.seedtag.core.changesTag
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * The four tasks, opened from the start page one at a time. [label]: the start page's button, which the app's text
 * names; [title]: the top bar's, shorter.
 */
enum class Screen(val label: String, val title: String) {
    Backup("Back up my seed phrase", "Back up"),
    Verify("Check a tag", "Check a tag"),
    Restore("Show the seed phrase on a tag", "Show seed phrase"),
    Erase("Erase a tag", "Erase a tag"),
}

/** Pages shown over the start page or a task: the NFC-spot finder (a link on each task's first step) and About (ⓘ). */
enum class Page(val title: String) {
    Antenna("Where to hold the tag"),
    About("About"),
}

/** What the NFC-spot finder saw, from the tag's discovery info only: nothing is read from its memory. */
data class ProbeResult(
    val count: Int,
    val ndef: Boolean,
    val formatable: Boolean,
    val ndefSize: Int?,
    val writable: Boolean?,
)

/** [Tag]: scan the tag first, to see whether it can take a backup, and how many words. */
enum class BackupStep { Tag, Length, Words, Review, Password, Done }

/** The password fields: the new password and its repeat (Back up), Verify / Restore, and the Erase tag check. */
enum class PwField { Password, Repeat, Read, Erase, Old }

sealed interface MnemonicStatus {
    data class Incomplete(val count: Int) : MnemonicStatus
    data class Invalid(val reason: String, val detail: String? = null) : MnemonicStatus
    data class Valid(val count: Int) : MnemonicStatus
}

/**
 * [matchesBackup]: compared with the backup written in this session ([backupFingerprint]), null if
 * there was none.
 * [passwordFix]: what had to be ignored in the typed password before it matched.
 * [restored]: from Restore rather than Verify, so each tab shows only its own result.
 * [tagDifferences]: how the tag's message differs from what SeedTag writes, empty if it doesn't.
 */
data class VerifyResult(
    val wordCount: Int,
    val fingerprint: String,
    val matchesBackup: Boolean? = null,
    val backupFingerprint: String? = null,
    val passwordFix: PasswordFix = PasswordFix.None,
    val restored: Boolean = false,
    val tagDifferences: List<String> = emptyList(),
    /** The message's bytes in the tag's memory were compared too ([TagResult.Read.memoryCompared]). */
    val memoryCompared: Boolean = true,
    /** The tag's text (the Base64 blob, not secret): which tag this result is about. */
    val tagText: String? = null,
    /** Verify only: the chip and its write protection, null if not known. */
    val tagInfo: TagInfo? = null,
)

/** A system Settings screen the app links to. */
enum class SettingsPage { Nfc, Accessibility, Developer }

sealed interface Dialog {
    /**
     * A question the user answers (every Confirm…): [SeedTagViewModel.wipeAll] closes them all, so nobody picking up
     * the phone later can answer one (board C23: a list kept by hand had missed one).
     */
    sealed interface Question : Dialog

    /** [differences]: how the tag that failed to open differs from what SeedTag writes (board C6). */
    data class Error(val message: String, val detail: String? = null, val differences: List<String> = emptyList()) :
        Dialog

    /**
     * The password didn't open the tag, even with spaces collapsed and lower-cased. [nonWords]: the
     * positions of words that aren't BIP39 words, if it looks like a word passphrase
     * ([Passphrase.nonWordPositions]); [erase]: on the Erase tab. [checkCode]: the tag's check code.
     */
    data class WrongPassword(
        val nonWords: List<Int>?,
        val erase: Boolean,
        val differences: List<String> = emptyList(),
        val checkCode: String? = null,
    ) : Dialog

    /** [detail]: the technical side, shown only with technical details on. */
    data class Info(val title: String, val message: String, val detail: String? = null) : Dialog
    data class ConfirmOverwrite(val looksLikeSeedTag: Boolean) : Question

    /** A copy of the backup [text] is on another tag ([TagNotice.CopyWritten]); [rest]: its old data after it. */
    data class CopyWritten(val text: String, val rest: Rest, val guarded: Guarded?, val uid: String? = null) : Dialog

    /**
     * The backup's tag (or a copy's) is a chip that isn't NXP's ([TagNotice.ConfirmUnprotected]): protect it anyway, or
     * leave it unprotected, knowing what that means.
     */
    data object ConfirmUnprotected : Question

    /** Back up's protection switch turned off (technical details): what that means, first. */
    data object ConfirmNoProtection : Question

    /**
     * Make the verified tag read-only. [ntag]: Verify found an NTAG21x layout, which SeedTag locks itself, data
     * and settings; [lookalike]: one not made by NXP, so the question carries a warning; [protected]: it has the backup's write
     * password on, which comes off first.
     */
    data class ConfirmLock(val ntag: Boolean, val lookalike: Boolean, val protected: Boolean = false) : Question

    /**
     * Give the verified tag a write password. [otherMaker]: Verify found a chip that answers like [chip] but
     * isn't NXP's, so the question carries a warning.
     */
    data class ConfirmProtect(val chip: NtagChip, val otherMaker: Boolean) : Question

    /** Erase the scanned tag, which holds [content]; [checked] if its backup was decrypted with its password first. */
    data class ConfirmErase(val content: TagContent, val checked: Boolean, val fingerprint: String?) : Question

    /** Generate a passphrase over a password that's already there; [generated] if that one was generated too. */
    data class ConfirmNewPassphrase(val generated: Boolean) : Question

    /** *Type my own instead*: clears the generated passphrase, which may already be written down. */
    data object ConfirmOwnPassword : Question

    /** Back would drop what was entered: [toReview] for the Password step's Back (clears the passwords), else leaving the app. */
    data class ConfirmBack(val toReview: Boolean) : Question

    /**
     * Close SeedTag: clear everything and end the process, so the copies [wipeAll] can't zero go with it
     * (board B4). MainActivity does the closing; this only asks.
     */
    data object ConfirmClose : Question

    /** A tag set up for NDEF without an NDEF message: prepare it ([TagNotice.ConfirmPrepare])? */
    data object ConfirmPrepare : Question

    /** Opening Settings at [page] would leave the app, which drops what was entered or restored. */
    data class ConfirmSettings(val page: SettingsPage) : Question

    /** Opening [url] in the browser would leave the app too: the same question. */
    data class ConfirmLink(val url: String) : Question

    /** The Words step's Clear would drop the [count] words entered so far. */
    data class ConfirmClearWords(val count: Int) : Question
    /**
     * Switching to tab [to] would hide the restored [words] and/or clear a typed [password]; from Back up
     * ([backup]), [words] are the seed words typed for the backup.
     */

    /** Leaving a task for [to] (null: the start page) clears what's listed. */
    data class ConfirmLeaveTask(
        val to: Screen?,
        val words: Boolean,
        val password: Boolean,
        val backup: Boolean = false,
    ) : Question

    /** Nothing was touched for [IDLE_WARN_MS] while secrets are in memory: they're wiped [IDLE_GRACE_MS] later. */
    data object StillThere : Dialog
    /**
     * A password the user typed (not the generated passphrase): the app can't rate it, so writing
     * always needs a confirmation. [bits] is the estimate, an upper bound; [sharesSeedWords] if it
     * reuses words of the seed.
     */

    /** [dice]: rated as a passphrase made with coins or dice, as the Paranoid and Maximum levels ask. */
    data class ConfirmWeakPassword(
        val bits: Int,
        val sharesSeedWords: Boolean,
        val dice: Boolean = false,
        val words: Boolean = false,
    ) : Question {
        val weak: Boolean get() = bits < Passphrase.MIN_BITS || sharesSeedWords
    }
}

const val STRAY_SPACES =
    "The password starts or ends with a space, or has two spaces in a row. A written copy rarely shows such spaces, and the " +
        "tag could only be opened with exactly those spaces. Put one space between words, and none at the start or end."

/** Argon2id needs 64 MiB of heap at once; a low-memory phone may not have it. */
private const val OUT_OF_MEMORY =
    "There wasn't enough free memory – the encryption needs 64 MiB at once. Nothing was written or kept. " +
        "Close other apps and try again."

/**
 * While secrets are in memory the screen stays on (see [SeedTagViewModel.holdsSecrets]), so the app keeps its
 * own idle timeout instead: after this long without a touch it asks whether the user is still there...
 */
const val IDLE_WARN_MS = 3 * 60_000L

/** ...and wipes everything if there's no answer within this. */
const val IDLE_GRACE_MS = 60_000L

class SeedTagViewModel : ViewModel() {

    /** The task open, or null for the start page; changed with [openTask] and [goHome]. */
    var tab by mutableStateOf<Screen?>(null)
        private set

    /** A task on the start page was tapped. */
    fun openTask(to: Screen) = leaveTask(to)

    /** The top bar's ← or system Back on a task: to the start page. */
    fun goHome() = leaveTask(null)

    /**
     * Leaving a task, for [to] (null: the start page), clears its secrets: Back up loses the words and password typed
     * for the backup, Check a tag and Show the seed phrase lose the typed password and hide the words, Erase loses its
     * password (and starts afresh: scan canceled, result gone). If any of that is in memory, ask first
     * ([Dialog.ConfirmLeaveTask]).
     */
    private fun leaveTask(to: Screen?) {
        val from = tab ?: run {
            tab = to
            return
        }
        if (to == from) return
        val words = when (from) {
            Screen.Restore -> restoredWords != null
            Screen.Backup -> words.isNotEmpty() || prefixLength > 0
            else -> false
        }
        val password = when (from) {
            Screen.Verify, Screen.Restore -> !readPassword.isEmpty()
            Screen.Erase -> !erasePassword.isEmpty()
            Screen.Backup -> !this.password.isEmpty() || !passwordRepeat.isEmpty() || !oldPassword.isEmpty()
        }
        if (words ||
            password
        ) {
            dialog = Dialog.ConfirmLeaveTask(to, words, password, backup = from == Screen.Backup)
        } else {
            switchTask(to)
        }
    }

    /** *Clear and leave* in [Dialog.ConfirmLeaveTask]. */
    fun confirmLeaveTask(to: Screen?) {
        dialog = null
        switchTask(to)
    }

    private fun switchTask(to: Screen?) {
        when (tab) {
            // The tag's write-password secret too (board C23): it isn't counted in holdsSecrets, so the idle wipe
            // wouldn't reach it on another screen. Back on Check a tag, scanning again brings it back.
            Screen.Verify, Screen.Restore -> {
                clearPasswords(PwField.Read)
                restoredWords = null
                setTagSecret(null)
            }

            Screen.Erase -> resetErase()

            Screen.Backup -> {
                wipeBackup()
                if (step == BackupStep.Words || step == BackupStep.Review ||
                    step == BackupStep.Password
                ) {
                    step = BackupStep.Length
                }
                apply(flow.forgetGuard())
            }

            null -> {}
        }
        tab = to
    }

    /** An open top-bar page, or null for the tabs. */
    var page by mutableStateOf<Page?>(null)

    /**
     * How careful the user wants to be (SAFETY-LEVELS.md), picked in Before you start: it chooses the advice, never
     * a warning about a live problem. Not a secret and never stored, so it isn't wiped either; a new run starts at
     * [SafetyLevel.DEFAULT].
     */
    var safetyLevel by mutableStateOf(SafetyLevel.DEFAULT)

    /**
     * No advice (the safety advice level slider's red end, in Before you start): the checklist keeps only the warnings about a problem right
     * now and what the steps are, the password step shows no level advice, and Backup written lists no next steps.
     * Nothing else changes. Not stored either.
     */
    var adviceOff by mutableStateOf(false)

    /** The level whose advice shows, or null when it's off. */
    val adviceLevel: SafetyLevel? get() = if (adviceOff) null else safetyLevel

    // ---- back up --------------------------------------------------------------
    val words = mutableStateListOf<String>()

    /** The words and the letters being typed ([WordEntry], tested in core); changed only through [enter]. */
    private val entry = WordEntry(words)

    /** Bumped on every change, so Compose redraws what depends on [entry]. */
    private var entryEdits by mutableIntStateOf(0)
    private inline fun <T> enter(change: WordEntry.() -> T): T {
        entryEdits++
        return entry.change()
    }
    private inline fun <T> entered(look: WordEntry.() -> T): T {
        entryEdits
        return entry.look()
    }
    val prefixLength: Int get() = entered { length }

    /** The letters typed as text, only for showing them while Show words is on. */
    fun revealPrefix(): String = entered { reveal() }

    /** The entered word being typed again (its index in [words]), or null. */
    val retyping: Int? get() = entered { retyping }

    /** The letters typed are a word, and also begin a longer one ([WordEntry.needsTap]). */
    val wordNeedsTap: Boolean get() = entered { needsTap }

    /** Mask the words already entered (on by default, back on after wipeAll). */
    var hideWords by mutableStateOf(true)
    var step by mutableStateOf(BackupStep.Tag)
        private set

    /** What the first step found out about the tag (nothing secret). Kept until Back up starts over. */
    val tagCheck: TagCheck? get() = flow.tagCheck

    /** Number of words chosen before typing; one of Bip39.validWordCounts. */
    val wordCount: Int get() = entered { count }
    private var generated by mutableStateOf(false)

    /** The password is a generated passphrase. A new one, or none any more: the password field again. */
    var generatedPassphrase: Boolean
        get() = generated
        private set(value) {
            generated = value
            passwordField = PwField.Password
        }

    /**
     * The field the password step's keyboard types into, Password or Repeat. Here, not in the screen: a large
     * screen on Android 16 may rotate despite the portrait lock, and a reset field would show a passphrase that's
     * hidden while it's typed back (board B25).
     */
    var passwordField by mutableStateOf(PwField.Password)

    /** Fingerprint of the backup last written and read back in this session. */
    val backupFingerprint: String? get() = flow.backupFingerprint

    /** The old data after the backup just written (shown on Done). */
    val backupRest: Rest? get() = flow.backupRest

    /** The backup last written and read back (not secret): what Done's copy writes. */
    val writtenText: String? get() = flow.writtenText

    // ---- passwords ------------------------------------------------------------
    // Zeroable char buffers, edited in place by the app's keyboard: never Strings, which would
    // leave a copy on the heap for every key typed.
    private val password = SecretChars()
    private val passwordRepeat = SecretChars()
    private val readPassword = SecretChars()
    private val erasePassword = SecretChars()

    /** Back up's first step: the password of the protected backup on the tag, to replace it. */
    private val oldPassword = SecretChars()

    /** Bumped on every password change, so Compose redraws what depends on the buffers. */
    private var passwordEdits by mutableIntStateOf(0)

    private fun buffer(f: PwField) = when (f) {
        PwField.Password -> password
        PwField.Repeat -> passwordRepeat
        PwField.Read -> readPassword
        PwField.Erase -> erasePassword
        PwField.Old -> oldPassword
    }

    fun passwordLength(f: PwField): Int {
        passwordEdits
        return buffer(f).length
    }

    /** The password as text, only while the user has asked to see it. */
    fun revealPassword(f: PwField): String {
        passwordEdits
        return buffer(f).reveal()
    }

    /**
     * A generated passphrase is never edited in place (board B30): a stray key would quietly make it a typed
     * password that's no longer what the user wrote down. *Type my own instead* clears it first.
     */
    private fun editable(f: PwField): Boolean = !(f == PwField.Password && generatedPassphrase)

    fun typePassword(f: PwField, c: Char) {
        if (editable(f) && buffer(f).type(c)) passwordChanged(f)
    }

    fun backspacePassword(f: PwField) {
        if (!editable(f)) return
        buffer(f).removeLast()
        passwordChanged(f)
    }

    /** One repeat of a held ⌫ on the password keyboard: false once the field is empty. */
    fun backspacePasswordHeld(f: PwField): Boolean {
        if (!editable(f) || buffer(f).isEmpty()) return false
        backspacePassword(f)
        return true
    }

    /** Replaces the word being typed with [word] (a tapped BIP39 suggestion). */
    fun completePasswordWord(f: PwField, word: String) {
        if (!editable(f)) return
        val b = buffer(f)
        if (Bip39.isWord(word) && b.completeWord(word)) passwordChanged(f)
    }

    /** BIP39 completions of the word being typed, if it's lower-case letters only. */
    fun passwordSuggestions(f: PwField): List<String> {
        passwordEdits
        val b = buffer(f)
        val start = b.lastTokenStart()
        return b.use { chars, n ->
            if (start == n || (start until n).any { chars[it] !in 'a'..'z' }) {
                emptyList()
            } // The typed word too: tapping it puts the space after it ([SecretChars.completeWord]).
            else {
                Bip39.suggestShortestFirst(chars, start, n, 6)
            }
        }
    }

    val passwordsMatch: Boolean get() {
        passwordEdits
        return password.contentEquals(passwordRepeat)
    }

    /** The new password starts or ends with a space, or has two in a row: refused, see [Passphrase.hasStraySpaces]. */
    val passwordHasStraySpaces: Boolean get() {
        passwordEdits
        return password.use(Passphrase::hasStraySpaces)
    }

    private fun passwordChanged(f: PwField) {
        passwordEdits++
        // Typing the generated passphrase back into Repeat is the point; only editing it makes it typed.
        if (f == PwField.Password) generatedPassphrase = false
    }

    private fun clearPasswords(vararg fields: PwField) {
        fields.forEach { buffer(it).clear() }
        passwordEdits++
    }

    // ---- verify / restore -----------------------------------------------------
    var verifyResult by mutableStateOf<VerifyResult?>(null)
        private set
    var restoredWords by mutableStateOf<List<String>?>(null)
        private set

    // ---- erase ----------------------------------------------------------------

    /** What the Erase scan found (nothing secret), null before the scan. */
    val eraseCheck: EraseCheck? get() = flow.eraseCheck

    /** The backup on [eraseCheck], decrypted with the password typed: word count and fingerprint. */
    var eraseVerified by mutableStateOf<VerifyResult?>(null)
        private set

    /** The user chose to check the backup's password before erasing it. */
    var eraseWithPassword by mutableStateOf(false)
        private set

    fun checkErasePasswordFirst() {
        eraseWithPassword = true
    }

    /** "Don't check the password": the field goes away, and so does what was typed in it. */
    fun skipErasePassword() {
        eraseWithPassword = false
        clearPasswords(PwField.Erase)
    }

    /** Bumped by [resetErase]: a password check that finishes after it is thrown away. */
    private var eraseSession = 0L

    // ---- shared ---------------------------------------------------------------
    var busy by mutableStateOf<String?>(null)
        private set
    val scanPrompt: ScanPrompt? get() = flow.prompt

    /** The dialog under [Dialog.StillThere]: comes back after Keep, and late results land here, not over it. */
    private var below by mutableStateOf<Dialog?>(null)

    /** *Still there?* is up, on top of [below]. */
    private var idle by mutableStateOf(false)

    /**
     * The dialog shown: [Dialog.StillThere] while the idle timeout asks, on top of whatever was open.
     * Setting [Dialog.StillThere] raises it; anything else replaces the dialog under it.
     */
    var dialog: Dialog?
        get() = if (idle) Dialog.StillThere else below
        set(
            value,
        ) {
            if (value ==
                Dialog.StillThere
            ) {
                idle = true
            } else {
                below = value ?: afterwards
                if (value == null) afterwards = null
            }
        }

    /** A message waiting for the one on screen to be closed ([idleTimeout]). */
    private var afterwards: Dialog? = null

    private val _haptics = MutableSharedFlow<Haptic>(extraBufferCapacity = 8)

    /** Played by the UI; emitted on the main thread. */
    val haptics: SharedFlow<Haptic> = _haptics

    /**
     * The tag flow: scans, what they found, and what a tag's result does ([TagFlow], tested in core).
     * Main thread only; changed through [apply].
     */
    private var flow by mutableStateOf(TagFlow())

    /** [TagFlow.pending], for the NFC binder thread to take atomically. */
    private val pending = AtomicReference<Pending?>(null)

    /** Takes [next]'s flow, then carries out its effects in order. */
    private fun apply(next: TagFlow.Next) {
        val before = flow
        flow = next.flow
        if (next.flow.pending !== before.pending) pending.set(next.flow.pending)
        if (next.flow.guard == null) setGuardSecret(null)
        if (next.flow.unlock == null) setUnlockSecret(null)
        next.effects.forEach { effect ->
            when (effect) {
                is TagEffect.Buzz -> _haptics.tryEmit(effect.haptic)

                is TagEffect.Notify -> dialog = dialogFor(effect.notice)

                is TagEffect.Decrypt -> decrypt(
                    effect.text,
                    effect.reveal,
                    effect.differences,
                    effect.info,
                    effect.uid,
                    effect.memoryCompared,
                )

                is TagEffect.ProtectionChanged -> verifyResult?.let { r ->
                    val info = r.tagInfo
                    if (r.tagText == effect.text && info != null) {
                        verifyResult = r.copy(
                            tagInfo = when {
                                effect.protection == Protection.Off -> info.copy(
                                    protection = Protection.Off,
                                    auth0 = NtagConfig.AUTH0_OFF,
                                    proven = false,
                                )

                                // Switched on (or put right) with this backup's password: SeedTag's own settings.
                                else -> info.copy(
                                    protection = Protection.Write,
                                    auth0 = NtagConfig.AUTH0_ON,
                                    writesOnly = true,
                                    mirrorOn = false,
                                    proven = effect.proven,
                                )
                            },
                        )
                    }
                }

                is TagEffect.MadeReadOnly -> verifyResult?.let { r ->
                    val info = r.tagInfo
                    if (r.tagText == effect.text && info != null) {
                        // Locked by SeedTag on an NTAG21x layout: its protection against changes came off first.
                        val frozen = effect.frozen && info.identity != null
                        verifyResult = r.copy(
                            tagInfo = info.copy(
                                readOnly = true,
                                settingsLocked = info.settingsLocked || frozen,
                                protection = if (frozen) Protection.Off else info.protection,
                            ),
                        )
                    }
                }

                TagEffect.BackupWritten -> {
                    // A Verify or Restore from before this backup describes another tag, or compared
                    // with an older backup: clear it, and a password typed there.
                    readAnother()
                    wipeBackup()
                    step = BackupStep.Done
                }

                TagEffect.EraseDone -> clearEraseState()

                is TagEffect.Emptied -> {
                    if (effect.wasBackup && step == BackupStep.Done) step = BackupStep.Tag
                    if (effect.wasOpened &&
                        verifyResult?.tagText == effect.text
                    ) {
                        verifyResult = null
                        restoredWords = null
                    }
                }
            }
        }
    }

    /** The NFC-spot finder is open: tags that arrive with no scan pending are only counted. */
    private val probing = AtomicBoolean(false)
    var probe by mutableStateOf<ProbeResult?>(null)
        private set

    fun startProbe() {
        probe = null
        probing.set(true)
    }
    fun stopProbe() {
        probing.set(false)
        probe = null
        stopChipTest()
        stopRestartTest()
    }

    /** Debug builds only ([RestartTest]): what to do with a tag while that test runs, on the NFC thread; null when it doesn't. */
    private val restartTest = AtomicReference<((Tag) -> String)?>(null)

    /** Its results; null when it isn't running. */
    var restartLines by mutableStateOf<List<String>?>(null)
        private set

    fun startRestartTest(run: (Tag) -> String) {
        if (!RestartTest.AVAILABLE) return
        stopChipTest()
        restartLines = emptyList()
        restartTest.set(run)
    }

    fun stopRestartTest() {
        restartTest.set(null)
        restartLines = null
    }

    /** Debug builds only ([ChipTest]): the NFC-spot finder sends one raw command per tap instead of counting. */
    private val chipTesting = AtomicBoolean(false)
    private val chipTestNext = java.util.concurrent.atomic.AtomicInteger(0)
    var chipTestLines by mutableStateOf<List<String>>(emptyList())
        private set
    var chipTestNextLabel by mutableStateOf<String?>(null)
        private set

    fun startChipTest() {
        if (!ChipTest.AVAILABLE) return
        stopRestartTest()
        chipTestNext.set(0)
        chipTestLines = emptyList()
        chipTestNextLabel = ChipTest.labels.first()
        chipTesting.set(true)
    }

    fun stopChipTest() {
        chipTesting.set(false)
        chipTestLines = emptyList()
        chipTestNextLabel = null
    }

    private fun chipTested(tag: Tag) {
        val i = chipTestNext.getAndIncrement()
        val line = ChipTest.run(tag, i)
        viewModelScope.launch {
            if (!chipTesting.get()) return@launch
            chipTestLines = chipTestLines + "${chipTestLines.size + 1}. $line"
            chipTestNextLabel = ChipTest.labels[(i + 1) % ChipTest.labels.size]
            _haptics.tryEmit(Haptic.Found)
        }
    }

    /** Bumped by wipeAll(): Argon2 work that finishes after it is thrown away. */
    private var wipes = 0L

    // =========================================================== word entry ===

    val suggestions: List<String> get() = entered { suggestions }

    val mnemonicStatus: MnemonicStatus
        get() {
            val n = words.size
            if (n != wordCount) return MnemonicStatus.Incomplete(n)
            return try {
                Bip39.wordsToEntropy(words.toList()).fill(0)
                MnemonicStatus.Valid(n)
            } catch (e: SeedTagException) {
                MnemonicStatus.Invalid(e.message ?: "invalid", e.detail)
            }
        }

    // The keypad's keys work on its own step only: a late tap must not change words already checked (board AN-7).
    private inline fun typing(change: WordEntry.() -> Boolean): Boolean = step == BackupStep.Words && enter(change)

    /** False if the letter leads to no word, and is ignored. */
    fun typeLetter(c: Char): Boolean = typing { type(c) }
    fun backspace() {
        typing { backspace() }
    }

    /** One repeat of a held ⌫ on the word keypad: letters only. */
    fun backspaceLetter(): Boolean = typing { backspaceHeld() }
    fun pickWord(w: String) {
        typing { pick(w) }
    }

    /** A tap on entered word [i]: type it again (tapping the same word again keeps it). */
    fun retypeWord(i: Int) {
        typing {
            tap(i)
            true
        }
    }

    /** *Keep it*: the word being typed again stays as it was. */
    fun keepWord() {
        typing {
            stop()
            true
        }
    }

    /** Check your words: a tap on word [i] goes back to the keypad to type that word again. */
    fun fixWord(i: Int) {
        if (step != BackupStep.Review || i !in words.indices) return
        step = BackupStep.Words
        enter {
            stop()
            tap(i)
        }
    }

    /** The Words step's Clear: asks first ([Dialog.ConfirmClearWords]) when there are words to lose. */
    fun requestClearWords() {
        if (words.isEmpty()) clearWords() else dialog = Dialog.ConfirmClearWords(words.size)
    }

    /** "Clear words" in [Dialog.ConfirmClearWords]. */
    fun confirmClearWords() {
        dialog = null
        clearWords()
    }

    private fun clearWords() = enter { clear() }

    /** Word counts the checked tag has room for (all of them if its size is unknown). */
    fun fitsTag(n: Int): Boolean = tagCheck?.maxWords?.let { n <= it } ?: true

    fun scanToCheck() {
        cancelOldPassword()
        apply(flow.scanToCheck())
    }

    fun continueAfterCheck() {
        if (tagCheck?.usable == true || oldBackupUnlocked) step = BackupStep.Length
    }

    // ---- replacing a protected backup -------------------------------------------

    /** Back up's first step: the password of the protected backup on the checked tag is being typed. */
    var typingOldPassword by mutableStateOf(false)
        private set

    /** The checked tag's protected backup may be replaced: its password gave the secret ([TagFlow.unlock]). */
    val oldBackupUnlocked: Boolean get() = tagCheck?.replaceable == true && flow.unlock != null

    /** That secret, while the tag flow holds it; zeroed as soon as it doesn't ([apply]). */
    private var unlockSecret: ByteArray? = null

    private fun setUnlockSecret(secret: ByteArray?) {
        if (unlockSecret !== secret) zero(unlockSecret)
        unlockSecret = secret
    }

    fun typeOldPassword() {
        if (tagCheck?.replaceable == true) typingOldPassword = true
    }

    fun cancelOldPassword() {
        typingOldPassword = false
        clearPasswords(PwField.Old)
    }

    /** Decrypts the protected backup the scan read (no second scan): its password removes the protection later. */
    fun checkOldPassword() {
        val check = tagCheck?.takeIf { it.replaceable } ?: return
        val text = check.text ?: return
        if (oldPassword.isEmpty()) return showError("Enter the password first.")
        val pw = oldPassword.copy()
        runKdf(
            "Checking the password… (this takes a few seconds, longer if the password needs a second try)",
            pw,
            current = { tagCheck === check && typingOldPassword },
            wrongPassword = Dialog.WrongPassword(
                Passphrase.nonWordPositions(pw),
                erase = false,
                checkCode = SeedBox.checkCodeOf(text),
            ),
            work = {
                val opened = SeedBox.openForgiving(SeedBox.fromBase64(text), pw, withTagSecret = true)
                opened.entropy.fill(0)
                opened.tagSecret
            },
            dropped = { it?.fill(0) },
        ) { secret ->
            if (secret != null) {
                setUnlockSecret(secret)
                apply(flow.unlocked(secret))
            }
            cancelOldPassword()
            _haptics.tryEmit(Haptic.Success)
        }
    }

    /** "Check another tag" / "Change tag": back to the first step. */
    fun checkAnotherTag() {
        apply(flow.checkAnotherTag())
        enter { stop() }
        step = BackupStep.Tag
    }

    fun chooseLength(n: Int) {
        if (n !in Bip39.validWordCounts || n < words.size || !fitsTag(n)) return
        enter { choose(n) }
        step = BackupStep.Words
    }

    fun backToLength() {
        enter { stop() }
        step = BackupStep.Length
    }

    /** The Words step's Next: a valid phrase goes to Check your words, where the user compares it (board B6). */
    fun toReviewStep() {
        if (retyping == null && mnemonicStatus is MnemonicStatus.Valid) {
            enter { stop() }
            step = BackupStep.Review
        }
    }

    /**
     * Check your words' *They match*. Only while the words are shown: a wrong word can be another valid word
     * and still pass the checksum (1 in 16 for 12 words), so only comparing them catches it.
     */
    fun toPasswordStep() {
        if (step == BackupStep.Review && !hideWords &&
            mnemonicStatus is MnemonicStatus.Valid
        ) {
            step = BackupStep.Password
        }
    }

    /** Check your words' *Fix a word*: back to the keypad, every word kept. */
    fun backToWords() {
        enter { stop() }
        step = BackupStep.Words
    }

    fun backToReview() {
        step = BackupStep.Review
        clearPasswords(PwField.Password, PwField.Repeat)
        generatedPassphrase = false
    }

    /** The Password step's Back: asks first if that would clear a password. */
    fun requestBackToReview() {
        if (password.isEmpty() &&
            passwordRepeat.isEmpty()
        ) {
            backToReview()
        } else {
            dialog = Dialog.ConfirmBack(toReview = true)
        }
    }

    /**
     * Generate a passphrase into the password field. Repeat is left empty, for the user to type it back
     * from the written copy, which checks that copy. If there's a password already, ask first: it may
     * already be written down.
     */
    fun generatePassphrase() {
        if (!password.isEmpty()) {
            dialog = Dialog.ConfirmNewPassphrase(generatedPassphrase)
            return
        }
        newPassphrase()
    }

    /**
     * *Show it again*, while Repeat is typed from the written copy: Repeat is cleared, so it's typed from the copy
     * again rather than from the screen (board B30).
     */
    fun showPassphraseAgain() {
        clearPasswords(PwField.Repeat)
        passwordField = PwField.Password
    }

    /** *Type my own instead*: asks first, since the passphrase may be written down already. */
    fun requestOwnPassword() {
        if (generatedPassphrase) dialog = Dialog.ConfirmOwnPassword
    }

    /** "Clear it" in that dialog: both fields empty, for a password of the user's own. */
    fun confirmOwnPassword() {
        dialog = null
        clearPasswords(PwField.Password, PwField.Repeat)
        generatedPassphrase = false
    }

    /** "Replace" in the new-passphrase dialog. */
    fun confirmNewPassphrase() {
        dialog = null
        newPassphrase()
    }

    /** Counts generated passphrases, so the screen can show each new one. */
    var passphrasesGenerated by mutableIntStateOf(0)
        private set

    private fun newPassphrase() {
        val p = Passphrase.generate(exclude = words.toSet())
        password.set(p)
        passwordRepeat.clear()
        p.fill(' ')
        passphrasesGenerated++
        passwordEdits++
        generatedPassphrase = true
    }

    /**
     * From Paranoid on (not with the advice off), a typed password of BIP39 words only is taken as chosen with coins or dice, as those levels
     * ask (SAFETY-LEVELS.md), and rated at 11 bits a word: otherwise the passphrase the level asks for would be
     * called weak. Below, words typed by hand count as picked by hand.
     */
    val passwordCountsAsDice: Boolean
        get() {
            passwordEdits
            val level = adviceLevel ?: return false
            return !generatedPassphrase && level >= SafetyLevel.Paranoid &&
                password.use { c, n -> Passphrase.isWordPassphrase(c, n) }
        }

    /**
     * Words from the list, typed, below Paranoid: maybe a passphrase SeedTag generated earlier, retyped for a second
     * tag (board B7), which is as strong as it was; SeedTag can't tell, so it says so instead of only "Weak".
     */
    val passwordIsWords: Boolean
        get() {
            passwordEdits
            return !generatedPassphrase && !passwordCountsAsDice &&
                password.use { c, n -> Passphrase.isWordPassphrase(c, n) }
        }

    val passwordBits: Int
        get() {
            passwordEdits
            val random = generatedPassphrase || passwordCountsAsDice
            return password.use { c, n -> Passphrase.estimateBits(c, n, words.toSet(), random = random) }
        }

    /** Words of the seed in the password: whoever sees the password learns part of the seed. */
    val passwordSharesSeedWords: Boolean
        get() {
            passwordEdits
            return password.use { c, n -> Passphrase.sharesWords(c, n, words.toSet()) }
        }

    // ================================================================ flows ===

    fun encryptAndWrite() {
        if (busy != null) return // a second tap before the busy dialog showed
        if (password.isEmpty()) return showError("Enter a password.")
        if (!password.contentEquals(passwordRepeat)) return showError("The passwords don't match.")
        if (passwordHasStraySpaces) return showError(STRAY_SPACES)
        // Only the generated passphrase is known to be random; anything typed is confirmed, however
        // long, since the estimate can't recognise a well-known phrase.
        if (!generatedPassphrase) {
            dialog =
                Dialog.ConfirmWeakPassword(
                    passwordBits,
                    passwordSharesSeedWords,
                    dice = passwordCountsAsDice,
                    words = passwordIsWords,
                )
            return
        }
        encrypt()
    }

    /** "Write anyway" in the weak-password dialog. */
    fun confirmWeakPassword() {
        dialog = null
        if (!password.isEmpty() && password.contentEquals(passwordRepeat)) encrypt()
    }

    private fun encrypt() {
        val snapshot = words.toList()
        val pw = password.copy()
        runKdf(
            "Encrypting and checking… (this takes a few seconds)",
            pw,
            work = {
                // Once per run, before the first seal: a known answer for Argon2id and AES-GCM (board B21).
                if (!SeedBox.selfTest()) throw SeedTagException.SelfTestFailed()
                val entropy = Bip39.wordsToEntropy(snapshot)
                try {
                    val text = SeedBox.toBase64(SeedBox.seal(entropy, pw))
                    // Decrypt exactly what will be written, with a second, independent key derivation,
                    // so a fault on this device can't produce a backup nobody can open. Its key also gives the
                    // password that protects the tag ([TagKey]).
                    decryptsTo(text, pw, entropy)?.let { secret ->
                        Encrypted(Sealed(text, SeedBox.fingerprint(entropy)), secret)
                    }
                } finally {
                    entropy.fill(0)
                }
            },
            dropped = { it?.secret?.fill(0) },
        ) { encrypted ->
            if (encrypted == null) {
                showError(
                    "Self-check failed – the encrypted backup didn't open again. Nothing was written to the tag. Try again, " +
                        "and if the self-check keeps failing, don't make backups on this phone.",
                )
            } else {
                setGuardSecret(encrypted.secret)
                apply(flow.write(encrypted.sealed, if (protectBackup) Guard(encrypted.secret) else null))
            }
        }
    }

    /** What Back up's encryption hands to the tag flow: the backup, and the secret its protection comes from. */
    private class Encrypted(val sealed: Sealed, val secret: ByteArray)

    /**
     * The secret the backup's protection against changes comes from ([TagKey.secret]), while Back up may still need it
     * (its last tap, a copy). Zeroed as soon as the tag flow lets go of it ([apply]), so a scan still holding it is
     * refused by tag I/O.
     */
    private var guardSecret: ByteArray? = null

    private fun setGuardSecret(secret: ByteArray?) {
        if (guardSecret !== secret) zero(guardSecret)
        guardSecret = secret
    }

    /**
     * Back up protects the tag against changes ([TagRequest.Finish]). On by default; only technical details show the
     * switch, and turning it off asks first ([Dialog.ConfirmNoProtection]). Not stored: back on at every wipe.
     */
    var protectBackup by mutableStateOf(true)
        private set

    fun switchProtectBackup(on: Boolean) {
        if (on) protectBackup = true else dialog = Dialog.ConfirmNoProtection
    }

    /** *I understand, leave it unprotected* in [Dialog.ConfirmNoProtection]. */
    fun confirmNoProtection() {
        dialog = null
        protectBackup = false
    }

    /** *Protect it* in [Dialog.ConfirmUnprotected]. */
    fun protectAnyway() {
        dialog = null
        apply(flow.protectAnyway())
    }

    /** *I understand, leave it unprotected* in [Dialog.ConfirmUnprotected]. */
    fun leaveUnprotected() {
        dialog = null
        apply(flow.leaveUnprotected())
    }

    /** [Dialog.ConfirmUnprotected] closed without an answer (Back, a tap next to it): nothing decided. */
    fun leaveUnanswered() {
        dialog = null
        apply(flow.leaveUnanswered())
    }

    /** Whether the backup's password is still at hand to protect its tag, or to go on testing that. */
    val canProtect: Boolean get() = flow.backupGuard != null

    /** Done's *Check the tag*: the last taps, when they didn't happen. */
    fun checkBackup() = apply(flow.checkBackup())

    /** How Back up's last tap left the tag; null until it's done. */
    val backupGuarded: Guarded? get() = flow.backupGuarded

    /** The answer about the checked tag, a chip that isn't NXP's: protect it (true) or not (false); null, not asked. */
    val otherMakerAnswer: Boolean? get() = flow.otherMakerAnswer

    /**
     * Show technical details (the start page's switch): off at every start, at every level, and only the user turns it
     * on. Not stored, and not a secret, so a wipe leaves it.
     */
    var showTechnical by mutableStateOf(false)

    /**
     * Runs [work] (Argon2id, 64 MiB) off the main thread, never two at once, with [label] in the
     * progress dialog, then [done] with its result on the main thread. If the app wiped meanwhile, or
     * [current] has turned false, nothing is shown: neither the result nor an error. Every exception
     * becomes an error dialog, never a crash. [pw] is zeroed at the end, also when nothing runs.
     */
    private fun <T> runKdf(
        label: String,
        pw: CharArray,
        current: () -> Boolean = { true },
        wrongPassword: Dialog.WrongPassword? = null,
        /** How the tag being opened differs from what SeedTag writes, for the dialog if it doesn't open (board C6). */
        differences: List<String> = emptyList(),
        work: () -> T,
        /** The result came after a wipe or a newer step, so [done] isn't called: zero what it holds. */
        dropped: (T) -> Unit = {},
        done: (T) -> Unit,
    ) {
        if (busy != null) {
            pw.fill(' ')
            return showError(
                "SeedTag is still busy with the previous step. Wait until that step is done, then try again.",
            )
        }
        val wipesAtStart = wipes
        fun stale() = wipes != wipesAtStart || !current()
        busy = label
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) { work() }
                if (!stale()) done(result) else dropped(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeedTagException.WrongPassword) {
                if (!stale()) dialog = wrongPassword ?: Dialog.Error(e.message ?: "Wrong password.")
            } catch (e: SeedTagException) {
                if (!stale()) {
                    dialog =
                        Dialog.Error(
                            e.message ?: "Something went wrong. Nothing was written to a tag. Try again.",
                            e.detail,
                            differences,
                        )
                    _haptics.tryEmit(Haptic.Failure)
                }
            } catch (e: OutOfMemoryError) {
                if (!stale()) showError(OUT_OF_MEMORY)
            } catch (e: Exception) {
                // Only the type: another library's message isn't known to be free of secrets.
                if (!stale()) {
                    showError(
                        "Something went wrong. Nothing was written to a tag. Try again.",
                        detail = e.javaClass.simpleName,
                    )
                }
            } finally {
                pw.fill(' ')
                busy = null
            }
        }
    }

    /** [text] opens with [pw] and gives [entropy]: then the tag's protection secret, which the caller zeroes; else null. */
    private fun decryptsTo(text: String, pw: CharArray, entropy: ByteArray): ByteArray? = try {
        val back = SeedBox.openWithTagSecret(SeedBox.fromBase64(text), pw)
        val secret = back.tagSecret
        try {
            if (back.entropy.contentEquals(entropy)) {
                secret
            } else {
                secret?.fill(0)
                null
            }
        } finally {
            back.entropy.fill(0)
        }
    } catch (e: SeedTagException) {
        null
    }

    fun confirmOverwrite() {
        dialog = null
        apply(flow.overwrite())
    }

    fun scanForVerify() = scanForRead(reveal = false)
    fun scanForRestore() = scanForRead(reveal = true)

    private fun scanForRead(reveal: Boolean) {
        if (readPassword.isEmpty()) return showError("Enter the password first.")
        verifyResult = null
        restoredWords = null
        apply(flow.scanToRead(reveal))
    }

    fun requestLock() {
        if (flow.lockTarget == null) return showError("Write or check the tag first.")
        val identity = verifyResult?.tagInfo?.identity
        val protected = identity != null && verifyResult?.tagInfo?.protection == Protection.Write
        dialog =
            Dialog.ConfirmLock(ntag = identity != null, lookalike = identity?.genuine == false, protected = protected)
    }

    fun confirmLock(lookalike: Boolean) {
        dialog = null
        // Protected: the decrypt's secret switches the protection off first (tag I/O ignores it otherwise).
        val protected = verifyResult?.tagInfo?.let { it.identity != null && it.protection != Protection.Off } == true
        apply(flow.lock(lookalike, tagSecret.takeIf { protected }))
    }

    /** Done's "Clear old data", after [Rest.Interrupted]: only the tag that holds the backup just written. */
    fun clearRest() = apply(flow.clearRest())

    /**
     * Board B7: *Write a copy to another tag*, from Done (the backup just written) or from a Verify result (the
     * tag just decrypted). Only the tag's text: no words or password needed, and the copy opens with the same one.
     */
    fun copyBackup() {
        val verified = verifyResult?.takeIf { tab == Screen.Verify }
        val sealed = when {
            verified?.tagText != null -> Sealed(verified.tagText, verified.fingerprint)

            tab == Screen.Backup && step == BackupStep.Done -> flow.writtenText?.let {
                Sealed(it, flow.backupFingerprint ?: "")
            }

            else -> null
        } ?: return showError("Write or check the tag first.")
        // A copy is protected like the backup's tag: with the secret from Verify's decrypt, or Back up's.
        val guard = if (verified?.tagText != null) tagSecret?.let(::Guard) else flow.guard
        apply(flow.copyTo(sealed, guard))
    }

    /** *Clear old data* in the copy's dialog. */
    fun clearCopyRest(text: String, uid: String?) {
        dialog = null
        apply(flow.clearCopyRest(text, uid))
    }

    fun cancelScan() = apply(flow.cancel())

    // ---- erase ----------------------------------------------------------------

    /** Erase, first tap: see what the tag holds. Nothing is written. */
    fun scanToErase() {
        resetErase()
        apply(flow.scanToErase())
    }

    /** Decrypts the backup the scan read (no second scan), to be sure it's the one to erase. */
    fun checkErasePassword() {
        val text = eraseCheck?.text ?: return
        val protected = eraseCheck?.protected == true
        if (erasePassword.isEmpty()) return showError("Enter the password first.")
        val pw = erasePassword.copy()
        val session = eraseSession
        runKdf(
            "Checking the password… (this takes a few seconds, longer if the password needs a second try)",
            pw,
            current = { session == eraseSession },
            // A protected tag can't be erased without its password: the general advice, not "erase without checking".
            wrongPassword = Dialog.WrongPassword(
                Passphrase.nonWordPositions(pw),
                erase = !protected,
                checkCode = SeedBox.checkCodeOf(text),
            ),
            work = {
                // A protected tag: its password also gives the secret that removes the protection before erasing.
                val opened = SeedBox.openForgiving(SeedBox.fromBase64(text), pw, withTagSecret = protected)
                try {
                    ErasePassword(
                        Bip39.entropyToWords(opened.entropy).size,
                        SeedBox.fingerprint(opened.entropy),
                        opened.fix,
                        opened.tagSecret,
                    )
                } finally {
                    opened.entropy.fill(0)
                }
            },
            dropped = { it.secret?.fill(0) },
        ) { r ->
            eraseVerified =
                VerifyResult(
                    r.count,
                    r.fingerprint,
                    backupFingerprint?.let { it == r.fingerprint },
                    backupFingerprint,
                    r.fix,
                )
            zero(eraseSecret)
            eraseSecret = r.secret
            clearPasswords(PwField.Erase)
            _haptics.tryEmit(Haptic.Success)
        }
    }

    private class ErasePassword(val count: Int, val fingerprint: String, val fix: PasswordFix, val secret: ByteArray?)

    /** The checked backup's secret ([TagKey]), for a protected tag: Erase switches its protection off with it. */
    private var eraseSecret: ByteArray? = null

    fun requestErase() {
        val c = eraseCheck ?: return
        if (c.target == null) return
        dialog = Dialog.ConfirmErase(c.content, eraseVerified != null, eraseVerified?.fingerprint)
    }

    fun confirmErase() {
        dialog = null
        apply(flow.erase(eraseSecret))
    }

    /** Back to the start of Erase: nothing scanned, no password, and its scan canceled. */
    private fun resetErase() {
        apply(flow.resetErase())
        clearEraseState()
    }

    /** The Erase tab's own state, outside [TagFlow]: the password, the decrypted check, the confirmation. */
    private fun clearEraseState() {
        eraseSession++
        eraseVerified = null
        eraseWithPassword = false
        zero(eraseSecret)
        eraseSecret = null
        clearPasswords(PwField.Erase)
        if (below is Dialog.ConfirmErase) below = null
    }

    fun hideRestored() {
        restoredWords = null
    }

    /** "Check another tag" / "Show another tag": back to the password step, nothing kept. */
    fun readAnother() {
        verifyResult = null
        restoredWords = null
        clearPasswords(PwField.Read)
        setTagSecret(null)
    }

    /**
     * The verified tag's write-password secret ([TagKey.secret]), from Verify's decrypt; zeroed by
     * [readAnother], [wipeAll] and leaving the task. A Protect scan refers to this very array: a wipe before the scan
     * reaches tag I/O (which then refuses a zeroed secret), one during it waits for its end ([zero]).
     */
    private var tagSecret: ByteArray? = null

    private fun setTagSecret(secret: ByteArray?) {
        if (tagSecret !== secret) zero(tagSecret)
        tagSecret = secret
    }

    /** Verify's [PROTECT_BUTTON]: ask first, with a warning for a chip that isn't NXP's. */
    fun requestProtect() {
        val identity = verifyResult?.tagInfo?.identity
        if (tagSecret == null || flow.lockTarget == null || identity == null) return showError("Check the tag first.")
        dialog = Dialog.ConfirmProtect(identity.chip, otherMaker = !identity.genuine)
    }

    /** *Prepare it* in [Dialog.ConfirmPrepare]. */
    fun confirmPrepare() {
        dialog = null
        apply(flow.prepare())
    }

    fun confirmProtect() {
        val d = dialog as? Dialog.ConfirmProtect
        dialog = null
        val secret = tagSecret ?: return
        apply(flow.protect(secret, otherMaker = d?.otherMaker == true))
    }

    /** Verify's *Test the protection* (board C2): proves it's this backup's password, and puts a half-on one right. */
    fun testProtection() {
        val secret = tagSecret ?: return showError("Check the tag first.")
        apply(flow.testProtection(secret))
    }

    /** Verify's "Remove write password". Nothing is lost by it, so no question. */
    fun unprotect() {
        val secret = tagSecret ?: return showError("Check the tag first.")
        apply(flow.unprotect(secret))
    }

    fun startOver() {
        wipeBackup()
        step = BackupStep.Tag
        apply(flow.startOver())
    }

    // ================================================================= NFC ===

    /**
     * Board C27: SeedTag shares the screen with another app (split screen or a pop-up window), set by MainActivity.
     * The other app may get a tag held to the phone too, so a scan that may write waits, armed, for the full screen.
     */
    var splitScreen by mutableStateOf(false)

    /** The scan waiting for a tag has to wait for the full screen as well. */
    val scanNeedsFullScreen: Boolean get() = splitScreen && flow.waitsToWrite

    /** Called on the NFC reader thread. Blocking I/O is fine here. */
    fun onTagDiscovered(tag: Tag) {
        // Before the scan is taken: putting it back could arm a write that was just canceled (board F23).
        if (splitScreen && pending.get()?.request?.changesTag == true) {
            viewModelScope.launch { apply(flow.notShared(SHARED_SCREEN)) }
            return
        }
        val p = synchronized(scanLock) { pending.getAndSet(null)?.also { inFlight = it } }
        if (p == null) {
            val restart = restartTest.get()?.takeIf { RestartTest.AVAILABLE }
            if (restart != null) {
                val line = restart(tag)
                viewModelScope.launch { restartLines = restartLines?.let { it + "${it.size + 1}. $line" } }
            } else if (ChipTest.AVAILABLE && chipTesting.get()) {
                chipTested(tag)
            } else if (probing.get()) {
                probed(tag)
            }
            return
        }
        // Posted to the main thread in order: the claim first, then the steps, the result last.
        viewModelScope.launch { apply(flow.claimed(p)) }
        val result = TagIo.perform(tag, p.request) { step -> viewModelScope.launch { apply(flow.working(p, step)) } }
        viewModelScope.launch {
            // Ended first: a failed scan is armed again by the next line, and a tap that takes it at once is a new flight.
            scanDone(p)
            apply(flow.handle(p, result))
        }
    }

    /**
     * Board C23: tag I/O derives the tag's password from a secret the view model owns, on the NFC thread. Zeroing it
     * on the main thread meanwhile could leave a half-zeroed copy, and a password on the tag nobody can derive. So
     * while a scan is in flight ([inFlight], set under [scanLock] together with taking [pending]), [zero] only queues
     * the array, and [scanDone] zeroes it once the scan's result is handled.
     */
    private val scanLock = Any()
    private var inFlight: Pending? = null // guarded by scanLock
    private val zeroLater = ArrayList<ByteArray>() // guarded by scanLock

    private fun zero(secret: ByteArray?) {
        if (secret == null) return
        synchronized(scanLock) { if (inFlight != null) zeroLater += secret else secret.fill(0) }
    }

    /** [p]'s result was handled. A newer scan may already be in flight (the next tap): its arrays wait for it. */
    private fun scanDone(p: Pending) = synchronized(scanLock) {
        if (inFlight !== p) return@synchronized
        inFlight = null
        zeroLater.forEach { it.fill(0) }
        zeroLater.clear()
    }

    /** Only the info Android hands over with the tag (no I/O): its type, NDEF size and lock state. */
    private fun probed(tag: Tag) {
        val ndef = Ndef.get(tag)
        val formatable = NdefFormatable.get(tag) != null
        val size = ndef?.maxSize
        val writable = ndef?.isWritable
        viewModelScope.launch {
            if (!probing.get()) return@launch
            probe = ProbeResult((probe?.count ?: 0) + 1, ndef != null, formatable, size, writable)
            _haptics.tryEmit(Haptic.Found)
        }
    }

    /** The words for a dialog the tag flow asks for. */
    private fun dialogFor(n: TagNotice): Dialog = when (n) {
        is TagNotice.ConfirmOverwrite -> Dialog.ConfirmOverwrite(n.looksLikeSeedTag)

        is TagNotice.CopyWritten -> Dialog.CopyWritten(n.text, n.rest, n.guarded, n.uid)

        is TagNotice.ConfirmUnprotected -> Dialog.ConfirmUnprotected

        // Its message may say to tap again, but no scan is waiting any more.
        is TagNotice.LateFailure -> Dialog.Info(
            "The tag may have changed",
            n.message +
                "\n\nThis happened after the scan had ended (you left SeedTag, or tapped **Cancel**). Holding the tag " +
                "to the phone does nothing until you start that step again.",
            n.detail,
        )

        is TagNotice.Locked -> if (n.checked) {
            Dialog.Info(
                "Tag is now read-only",
                "SeedTag made the tag's data read-only, froze the tag's settings, and checked both – nobody can ever rewrite " +
                    "or erase the tag, or put a password on the tag. Reading stays open to any phone. Keep your other " +
                    "backups – a chip can still fail.",
            )
        } else {
            Dialog.Info(
                "Tag is now read-only",
                "Android made the tag's data read-only, so the data can't be rewritten or erased. SeedTag can't check the " +
                    "result on this chip. Keep the tag where strangers can't reach the tag – on many chips, someone holding " +
                    "the tag could still lock the tag against reading.",
            )
        }

        is TagNotice.AlreadyReadOnly -> if (n.checked) {
            Dialog.Info(
                "Already read-only",
                "This tag was already read-only for good – SeedTag checked the tag, and nothing was left to do. SeedTag " +
                    "didn't change anything.",
            )
        } else {
            Dialog.Info(
                "Already read-only",
                "This tag was already read-only, so SeedTag didn't change the tag. SeedTag can't tell whether the tag is " +
                    "read-only for good – some tags are only marked read-only and can still be rewritten with other tools.",
            )
        }

        TagNotice.CantMakeReadOnly -> Dialog.Info(
            "Can't be made read-only",
            "This tag can't be made read-only from this phone. Nothing was changed – the backup is still on the tag.",
            detail = "Android offers makeReadOnly() mostly for NFC Forum Type 1 and 2 tags (NTAG, MIFARE Ultralight).",
        )

        is TagNotice.ConfirmOtherMaker -> Dialog.ConfirmProtect(n.chip, otherMaker = true)

        is TagNotice.ProtectChecked -> when (n.guarded) {
            Guarded.Protected -> Dialog.Info(
                "Protected against changes",
                "The tag now refuses every change without your password, and SeedTag tested the protection. Reading the tag " +
                    "works as before, on any phone. SeedTag removes the protection when you erase the tag, write a new " +
                    "backup over the old backup or make the tag read-only.",
                detail =
                "The write password comes from the backup's key – seedtag.py tag-key works out the write password " +
                    "from your password, and **Remove write password** in **Check a tag** switches the write password off.",
            )

            Guarded.NotEnforced -> Dialog.Info(PROTECTION_FAILED, NOT_ENFORCED)

            Guarded.NotEnforcedOn -> Dialog.Info(PROTECTION_FAILED, NOT_ENFORCED_ON)

            Guarded.Partly -> Dialog.Info(PARTLY_PROTECTED, PARTLY)

            Guarded.Untested -> Dialog.Info("Protection on, not tested yet", CANT_TEST)

            Guarded.NotPossible, Guarded.Declined, Guarded.NotYet -> Dialog.Info(
                "Not protected against changes",
                NOT_PROTECTABLE_PLAIN,
            )
        }

        TagNotice.ProtectUnchecked -> Dialog.Info(
            "Protection on, not tested yet",
            "The protection was switched on, but the scans ended before SeedTag could check that the tag refuses " +
                "changes without your password. Check the tag in **Check a tag** and tap **$TEST_PROTECTION**.",
        )

        TagNotice.ConfirmPrepare -> Dialog.ConfirmPrepare

        TagNotice.Prepared -> Dialog.Info(
            "Tag prepared",
            "The tag holds an empty message now, so SeedTag can use the tag. Scan the tag again.",
        )

        TagNotice.Unprotected -> Dialog.Info(
            "Write password removed",
            "Any phone can write to the tag, erase the tag or make the tag read-only again. The backup on the tag is unchanged.",
        )

        is TagNotice.Erased -> Dialog.Info(
            "Tag erased",
            when (n.rest) {
                Rest.Interrupted ->
                    "The tag is empty, but moved away before SeedTag finished checking – to be sure nothing is left, scan " +
                        "the tag and erase the tag once more."

                else -> "The tag is empty and can take a new backup."
            } +
                "\n\nErasing clears only this tag. Someone who copied the backup earlier (any phone can do that in a second) " +
                "still has that copy, and can open the copy with a known or guessed password. So if you think the tag may " +
                "have been copied and your password may be known or isn't strong, erasing doesn't protect you – move your " +
                "funds to a new seed.",
            detail = when (n.rest) {
                Rest.Cleared -> "The whole data area was overwritten with zeros, read back, and checked page by page."

                Rest.NotPossible ->
                    "The NDEF area was overwritten with zeros and read back; on this kind of tag SeedTag " +
                        "can't check the memory page by page."

                Rest.Interrupted ->
                    "The NDEF area was overwritten with zeros and read back; the page-by-page check of " +
                        "the data area didn't finish."
            },
        )
    }

    /** What a decrypt found; [tagSecret] (Verify only) is zeroed by whoever ends up with it. */
    private class Decrypted(
        val words: List<String>,
        val fingerprint: String,
        val fix: PasswordFix,
        val tagSecret: ByteArray?,
    )

    private fun decrypt(
        text: String,
        reveal: Boolean,
        differences: List<String>,
        info: TagInfo?,
        uid: String?,
        memoryCompared: Boolean,
    ) {
        val pw = readPassword.copy()
        runKdf(
            "Decrypting… (this takes a few seconds, longer if the password needs a second try)",
            pw,
            wrongPassword = Dialog.WrongPassword(
                Passphrase.nonWordPositions(pw),
                erase = false,
                differences,
                SeedBox.checkCodeOf(text),
            ),
            differences = differences,
            work = {
                // A wrong password is retried without extra spaces, then lower-cased. Verify also keeps the
                // tag's write-password secret, for Protect / Remove write password.
                val opened = SeedBox.openForgiving(SeedBox.fromBase64(text), pw, withTagSecret = !reveal)
                try {
                    Decrypted(
                        Bip39.entropyToWords(opened.entropy),
                        SeedBox.fingerprint(opened.entropy),
                        opened.fix,
                        opened.tagSecret,
                    )
                } catch (e: Throwable) {
                    opened.tagSecret?.fill(0)
                    throw e
                } finally {
                    opened.entropy.fill(0)
                }
            },
            dropped = { it.tagSecret?.fill(0) },
        ) { d ->
            val words = d.words
            val fp = d.fingerprint
            setTagSecret(d.tagSecret)
            verifyResult = VerifyResult(
                words.size, fp, backupFingerprint?.let { it == fp }, backupFingerprint, d.fix, restored = reveal,
                tagDifferences = differences, memoryCompared = memoryCompared, tagText = text, tagInfo = info,
            )
            apply(flow.opened(text, uid))
            if (reveal) restoredWords = words
            clearPasswords(PwField.Read)
            _haptics.tryEmit(Haptic.Success)
        }
    }

    // ======================================================== back and idle ===

    /**
     * Seed words, a password, or restored words are in memory. Leaving the app would wipe them, so
     * meanwhile the screen stays on (the idle timeout takes over) and Back asks before leaving.
     */
    val holdsSecrets: Boolean
        get() {
            entryEdits
            passwordEdits
            return words.isNotEmpty() || prefixLength > 0 || !password.isEmpty() || !passwordRepeat.isEmpty() ||
                !readPassword.isEmpty() || !erasePassword.isEmpty() || !oldPassword.isEmpty() || restoredWords != null ||
                flow.guard != null || flow.unlock != null
        }

    private val backAction: BackAction?
        get() = BackAction.of(
            pageOpen = page != null,
            onWordsStep = tab == Screen.Backup && step == BackupStep.Words,
            onReviewStep = tab == Screen.Backup && step == BackupStep.Review,
            onPasswordStep = tab == Screen.Backup && step == BackupStep.Password,
            onTask = tab != null,
            holdsSecrets = holdsSecrets,
        )

    /** System Back is handled by [back] rather than leaving the app. */
    val backStaysInApp: Boolean get() = backAction != null

    /**
     * System Back: closes a top-bar page, does what the step's own Back button does on the Words and
     * Password steps, and elsewhere asks before leaving the app with secrets in memory ([BackAction]).
     */
    fun back() {
        when (backAction) {
            BackAction.ClosePage -> page = null
            BackAction.BackToLength -> backToLength()
            BackAction.BackToWords -> backToWords()
            BackAction.BackToReview -> requestBackToReview()
            BackAction.ToHome -> goHome()
            BackAction.AskToLeave -> dialog = Dialog.ConfirmBack(toReview = false)
            null -> Unit
        }
    }

    /** A tag is being read or written right now: Close SeedTag waits for it ([requestClose]). */
    val tagWorking: Boolean get() = scanPrompt?.working != null

    /** Close SeedTag (top bar, Done, the Verify and Restore results): asks first, never during tag I/O. */
    fun requestClose() {
        if (!tagWorking) dialog = Dialog.ConfirmClose
    }

    /** Bumped by every touch (and Keep): restarts the idle timeout. */
    var touches by mutableIntStateOf(0)
        private set

    fun touched() {
        touches++
    }

    /** The idle timeout ran out: ask, with a scan that's waiting for a tag canceled. */
    fun idleWarning() {
        // A tag is being read or written right now: that isn't idle, and the scan mustn't be canceled.
        if (scanPrompt?.working != null) {
            touched()
            return
        }
        cancelScan()
        idle = true // over the dialog that's open, which comes back after Keep
        _haptics.tryEmit(Haptic.Found) // the longer buzz: felt even with the phone lying on the table
    }

    /** "Keep" in the still-there dialog. */
    fun stillThere() {
        idle = false
        touched()
    }

    /** No answer to the still-there dialog. */
    fun idleTimeout() {
        wipeAll()
        // How a copy was left (its scan ended with the idle warning) is said once this is read, not lost under it.
        afterwards = below as? Dialog.CopyWritten
        val minutes = (IDLE_WARN_MS + IDLE_GRACE_MS) / 60_000
        dialog = Dialog.Info(
            "Cleared",
            "Nothing was touched for $minutes minutes, so SeedTag cleared what you entered or restored. Start again " +
                "when you're ready.",
        )
    }

    // ============================================================== hygiene ===

    private fun wipeBackup() {
        enter { wipe() }
        clearPasswords(PwField.Password, PwField.Repeat)
        hideWords = true
        generatedPassphrase = false
        cancelOldPassword()
    }

    /** Called when the app leaves the foreground: drop every secret from the UI state. */
    fun wipeAll() {
        wipes++
        apply(flow.wiped())
        if (step != BackupStep.Done && step != BackupStep.Tag) step = BackupStep.Length
        wipeBackup()
        clearPasswords(PwField.Read)
        restoredWords = null
        setTagSecret(null)
        protectBackup = true
        clearEraseState() // its scan went with the flow's wipe
        // Every question goes, so nobody picking up the phone later can answer one. Messages stay.
        idle = false
        if (below is Dialog.Question) below = null
    }

    private fun showError(msg: String, detail: String? = null) {
        dialog = Dialog.Error(msg, detail)
        _haptics.tryEmit(Haptic.Failure)
    }
}
