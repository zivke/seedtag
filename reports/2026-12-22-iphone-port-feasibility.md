# SeedTag on iPhones: is a port possible, and how hard?

- **Date:** 2026-12-22
- **Question:** can SeedTag run on iPhones too, and how hard would a port be?
- **Examined:** the code at `e500c63` (line counts, Java and Android imports) and public web pages (Sources, below).
- **Not done:** nothing was built or tried on an iPhone or with an iPhone and a tag. Statements marked **(unchecked)**
  come from general knowledge of iOS and must be confirmed before anyone relies on them.
- **Status:** analysis only. No decision has been made and no work has started.

## Answer

A port is possible, and most of the code could be shared. The coding is medium-hard. The harder part lies outside the
code: iPhones can't give two of SeedTag's main promises, and Apple may refuse the app because of who publishes it.

**Recommendation:** no full port yet. First settle the organization question (below), then build a tiny iPhone test
app that only reads, writes, protects and tests an NTAG213 and a lookalike. A port is realistic only if both work out.

iPhone owners can already **recover** a backup without SeedTag: a free NFC app reads the tag's text, and `seedtag.py`
opens the backup on a computer (README, *Recovering on a computer*).

## The code

SeedTag has about 11,900 lines of Kotlin, without tests. Compose Multiplatform, which shares Compose screens between
Android and iOS, has been stable on iOS since version 1.8.0 (May 2025) [1].

| Part | Lines | Effort |
|---|---|---|
| `core/`: words, blob format, tag flow, chip checks | 3,600 | Easy to medium. Mostly reusable; the Java calls need replacing |
| Screens (Compose) | 5,000 | Medium. Mostly reusable: few Android imports |
| `SeedTagViewModel.kt` | 1,500 | Medium. Mostly reusable |
| `TagIo.kt` | 1,400 | **Hard.** A rewrite for Core NFC, Apple's NFC interface |
| `MainActivity.kt`: screen protection, app lifecycle | 400 | A rewrite |

- **Encryption.** `core/` has no Android imports, but uses Java's: `javax.crypto` (AES-GCM, HMAC, 3DES),
  `MessageDigest`, `SecureRandom`, `Normalizer`, `Base64`, and Bouncy Castle for Argon2id. Bouncy Castle is Java-only,
  so Argon2id needs another library on iOS: a new crypto dependency, which needs the owner's approval. The existing
  vector files would show whether every replacement produces the same bytes.
- **Tags.** Core NFC has a call for raw commands to these chips (`sendMiFareCommand`), so existing tags should work.
  But developers report problems with the password command `PWD_AUTH`, such as timeouts [2]. How iOS treats lookalike
  chips is an open question.
- **Scanning.** Apple shows its own scan window, and a scan session lasts at most 60 seconds [3].

## What changes for safety

| Topic | On iPhones |
|---|---|
| *No internet* | **Lost.** iOS has no internet permission that an app can go without, so only airplane mode would protect users (unchecked) |
| Checking the app (`apk-cert`, the reproducible build) | **Lost.** Apple re-signs and encrypts App Store apps, so users couldn't compare the installed app with SeedTag's build (unchecked) |
| Blocking screenshots | **Weaker.** iOS has no official way to block screenshots, only workarounds (unchecked) |
| Overlays and accessibility services | **Better.** Other apps can't draw over SeedTag, or read SeedTag's screen through accessibility access (unchecked) |

## The organization question

Apple may refuse SeedTag because of **who publishes the app**, however good the app is.

**The rule.** App Review Guidelines, section 3.1.5, as quoted in 2018 [4]: "Apps may facilitate virtual currency
storage, provided they are offered by developers enrolled as an organization." **Today's wording hasn't been
checked.**

**The two account types** (unchecked):
- **Individual:** a person signs up, and the App Store shows that person's legal name as the seller.
- **Organization:** a registered legal entity signs up, such as a company or non-profit. Apple checks that the entity
  exists, normally through a D-U-N-S number (a free business ID). A sole trader generally counts as an individual.

**Does SeedTag count as a wallet?**
- **No:** SeedTag holds no coins, connects to no blockchain and makes no transactions. SeedTag is an encrypted backup
  tool, closer to a password manager.
- **Yes:** a seed phrase *is* the access to the money, and SeedTag's texts are all about seeds and wallets. A reviewer
  who sees "seed phrase" could easily apply the wallet rule.

A refusal under an individual account is a real risk, of unknown size. Reviewers can also decide differently from one
another, or change the decision at a later update.

**How to settle the question:**
1. Read today's section 3.1.5 of the App Review Guidelines [5].
2. Check whether similar seed backup apps are on the App Store with a person's name as the seller: encouraging, but no
   guarantee.
3. Ask Apple, describing exactly what SeedTag does. Apple's answer helps, but usually isn't binding: the real decision
   comes with the submission.

| Situation | What follows |
|---|---|
| The owner has a company, or would register one | This obstacle mostly goes away; review can still raise other issues |
| No company, and Apple says an individual is fine | Go on to the small NFC test app, accepting some risk |
| No company, and Apple says no or stays vague | Stop: running a company for a free app is probably not worth the effort |

## Other costs

- A Mac (or a rented one), an iPhone, and Apple's paid yearly developer account. A developer on a free account was
  refused NFC [6]. The dev container runs Linux and can't build iOS apps.
- **Licence.** The GPL and the App Store's terms conflict (unchecked). The owner is the only author today and can grant
  an exception; outside contributions would need the same permission.

## Open for the owner

- [ ] Is there a registered company, or would the owner want one?
- [ ] If not: read today's rule, look for similar apps, and ask Apple.
- [ ] Then: decide about the small NFC test app.

## Sources

1. JetBrains, [Compose Multiplatform 1.8.0](https://blog.jetbrains.com/kotlin/2025/05/compose-multiplatform-1-8-0-released-compose-multiplatform-for-ios-is-stable-and-production-ready/)
2. Apple Developer Forums, [timeouts with `sendMiFareCommand`](https://developer.apple.com/forums/thread/693964)
3. Apple, [WWDC 2019 session 715](https://developer.apple.com/videos/play/wwdc2019/715/)
4. iMore (2018), [the App Store's cryptocurrency guidelines](https://www.imore.com/apple-has-officially-revised-app-stores-cryptocurrency-guidelines)
5. Apple, [App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/) (not read for this report)
6. Apple Developer Forums, [Core NFC with a free account](https://developer.apple.com/forums/thread/824273)

Sources 1 to 4 and 6 were read as search results and excerpts, not as full pages.
