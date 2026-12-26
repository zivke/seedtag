// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * How careful the user wants to be (SAFETY-LEVELS.md). Chosen at the top of Before you start; it decides which
 * advice the checklist, the password step and Done's next steps give, and nothing else: SeedTag works the same at
 * every level and blocks nothing (the one other effect: from Paranoid on, BIP39 words are rated as made with dice). Never stored: like everything else, it's
 * gone when SeedTag closes, and the next run starts at [DEFAULT]. It never hides a warning about a live problem.
 */
enum class SafetyLevel(val title: String, val summary: String) {
    Basic(
        "Basic",
        "The Basic advice guards against a lost or found tag, a tag someone rewrote, a forgotten password and a dead phone. " +
            "Basic assumes that this phone and SeedTag are trustworthy.",
    ),
    Careful(
        "Careful",
        "The Careful advice also guards against snooping apps on this phone and people around you. Careful assumes that " +
            "SeedTag is genuine.",
    ),
    Paranoid(
        "Paranoid",
        "The Paranoid advice also guards against a fake or tampered SeedTag build, data hidden on the tag and a radio " +
            "receiver nearby picking up the password that protects the tag. Paranoid assumes that your computer can be kept " +
            "offline.",
    ),
    Maximum(
        "Maximum",
        "The Maximum advice also guards against losing a whole place (fire, flood), SeedTag or Android disappearing, and " +
            "mistakes noticed only years later. Maximum assumes that you'll rehearse the recovery.",
    ),
    ;

    /** Whether [step] is part of this level. */
    fun has(step: SafetyStep): Boolean = this >= step.from && this <= step.until

    /** This level's steps, in the order of SAFETY-LEVELS.md's table. */
    val steps: List<SafetyStep> get() = SafetyStep.entries.filter(::has)

    companion object {
        val DEFAULT = Basic
    }
}

/**
 * One row of SAFETY-LEVELS.md's table, in its order (a test reads the table): the lowest level it's part of
 * and, for the two that a higher level does differently ([REPLACED]), the highest.
 */
enum class SafetyStep(val from: SafetyLevel, val until: SafetyLevel = SafetyLevel.Maximum) {
    // Before you start
    OfficialRelease(SafetyLevel.Basic),
    CheckCertificate(SafetyLevel.Careful),
    ReproduceBuild(SafetyLevel.Paranoid),
    Offline(SafetyLevel.Basic),
    Private(SafetyLevel.Careful),
    FewerApps(SafetyLevel.Careful),
    SparePhone(SafetyLevel.Paranoid),
    NeverOnline(SafetyLevel.Maximum),
    RestartAfter(SafetyLevel.Careful),

    // Password
    GeneratedPassphrase(SafetyLevel.Basic, SafetyLevel.Careful),
    OwnPassphrase(SafetyLevel.Paranoid),
    TwoWrittenCopies(SafetyLevel.Basic),
    CopiesApart(SafetyLevel.Paranoid),

    // The tag
    Ntag(SafetyLevel.Basic),
    GenuineNxp(SafetyLevel.Paranoid),
    ProtectFromWrites(SafetyLevel.Basic, SafetyLevel.Careful),
    MakeReadOnly(SafetyLevel.Paranoid),
    SecondTag(SafetyLevel.Careful),
    ThreeTags(SafetyLevel.Maximum),

    // Checking
    VerifyOnPhone(SafetyLevel.Basic),
    RestoreAndCompare(SafetyLevel.Careful),
    NoteCodes(SafetyLevel.Careful),
    SeedtagPyVerify(SafetyLevel.Paranoid),
    DumpCheck(SafetyLevel.Paranoid),

    // Storing
    SeedCopy(SafetyLevel.Basic),
    Shielded(SafetyLevel.Careful),
    HeirSheet(SafetyLevel.Careful),
    ToolOnTwoMedia(SafetyLevel.Paranoid),

    // Later
    YearlyVerify(SafetyLevel.Paranoid),
    RecoveryDrill(SafetyLevel.Maximum),
    ;

    companion object {
        /** The steps a higher level does differently, and what it does instead. */
        val REPLACED = mapOf(GeneratedPassphrase to OwnPassphrase, ProtectFromWrites to MakeReadOnly)
    }
}
