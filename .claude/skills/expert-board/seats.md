# Seat catalogue

Choose five to eight seats. Each seat is one agent, so more seats cost more and overlap more. Every seat is briefed
as an expert with 30+ years in its field.

## Always

| Seat | Expertise (specialities) | Typical area |
|---|---|---|
| **AR** | Architecture, testing, licensing and governance (state machines, test design, concurrency, docs–code consistency, licence headers) | the core logic and its tests (ideally a small harness that drives it), test gaps for the new commits, consistency of docs, changelog, TODO and instruction files with the code, the manual test plan, licensing |
| **RT** | Adversary / red team (realistic attack paths with cost and preconditions; phishing, tampering, supply-chain substitution, social engineering) | end to end, focused on what changed; hostile inputs to every parser and tool; a status for every earlier red-team item |
| **SC** | Supply chain and release engineering (reproducible builds, signing, CI hardening, dependency pinning, key custody) | build files, lockfiles and verification metadata, containers, CI workflows, release and signing scripts, release docs. Leave it out only if the project ships nothing (a private script) |
| **HF** | Human factors (usable security, error-proof flows, plain language, accessibility, the people who depend on the output) | every user-visible text and flow, the README and user docs, error messages; for a library, the API's ergonomics and its docs |

## By domain (add the ones this project's risks call for)

| Seat | Expertise (specialities) | When |
|---|---|---|
| **CR** | Applied cryptography and format longevity (KDFs, AEAD, signatures, randomness, archival formats, independent reimplementation from the spec) | anything that encrypts, signs, hashes passwords, or stores data that must stay readable for years. Ask it to reimplement the format from the docs alone |
| **AN** | Android platform security (lifecycle, intents, permissions, multi-window, overlays, accessibility abuse, WebView, memory hygiene, R8) | Android apps |
| **IO** | iOS platform security (entitlements, keychain, extensions, URL schemes, background modes, data protection classes) | iOS apps |
| **WB** | Web application security (OWASP top 10, authN/Z, sessions, CSRF/XSS/SSRF, CSP, CORS, multi-tenant isolation) | web apps and APIs |
| **DB** | Data and persistence (schema design, migrations, transactions, consistency, backups and restore, retention) | anything with a database or durable state |
| **PR** | Privacy and data protection (data minimisation, GDPR/CCPA, logging of personal data, third-party SDKs, telemetry) | anything that handles personal data or phones home |
| **OP** | Operations and reliability (deployment, observability, failure modes, rate limits, incident response, cost) | services that run in production |
| **PF** | Performance (profiling, algorithms, memory, startup, battery, network) | latency-, memory- or battery-sensitive code |
| **NF** | Hardware and firmware interfaces (protocols, datasheets, timing, tearing, vendor quirks and clones) | anything that talks to chips, devices or radios (NFC, BLE, USB, serial) |
| **EM** | Embedded and systems (memory safety, interrupts, bootloaders, OTA updates) | firmware and low-level code |
| **ML** | ML systems (data leakage, evaluation, prompt injection, model supply chain, LLM tool use) | anything that trains, serves or calls models |
| **LG** | Licensing and compliance (licence compatibility, SBOM, export rules, store policies) | when licensing is complex, or the project ships to app stores. Otherwise AR covers it |
| **FN** | Financial correctness (money arithmetic, rounding, idempotency, reconciliation, audit trails) | payments, accounting, trading |

## How to choose

- Start from the trust question: what would hurt the people relying on this most? Every such harm needs a seat
  whose expertise sees it first.
- Prefer a sharper seat to a broader one. "Android platform security" finds more than "mobile".
- If two seats would read mostly the same files, merge them.
- Keep seat codes stable across boards, so findings and their statuses line up from round to round.
