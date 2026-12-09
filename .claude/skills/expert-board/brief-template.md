# <Nth> expert board review of <project> — shared brief

You are one seat on an expert board reviewing <project> at <absolute repo path> (branch `<branch>`, HEAD
`<short sha>`). <One or two sentences: what the project is and who relies on it.> Read <the project's instruction
files, e.g. `CLAUDE.md`> first: they describe the architecture, the rules and the conventions.

## What this pass is about

<If there was a previous board:> The previous board (`<path to its report>`, findings <X>1–<X>n) reviewed
`<branch>` at `<previous sha>`. Since then <count> commits (`git log <previous>..HEAD`, `git diff <previous>..HEAD`)
<what they did>. <For a first board: "This is the first board: review everything in your area with fresh eyes, and
skip part 1.">

Your job, within your seat's expertise:

1. **Check the fixes.** For each earlier item in your area that the log says was done, open the code and judge
   whether the fix is right and complete, or partial, wrong, or introduces a new problem. Owner's decisions to
   respect (not findings): <every standing decision, with its ID>.
2. **Review what is new**, especially:
   - <each significant change: commit, what it does, and the facts a reviewer needs, such as test results the owner
     reported, and what was and wasn't tested>
3. **Fresh eyes.** Anything else in your area the earlier boards missed. Don't repeat earlier findings unless their
   status changed; cite their ID when relevant.

## Rules (strict)

- **Read-only review.** Never edit, create, move or delete anything under <repo path>, never commit, and never run
  commands that change state: in git, checkout, reset, stash, commit or branch; anything else that changes a remote,
  a database or a deployment. Read-only git (log, show, diff, grep, blame) is fine. Put any scratch files you need
  in your own directory: `<scratchpad>/board-<date>/<SEAT>/`.
- You may run: <the setup's allowed commands>. Do **not** run: <the setup's forbidden commands>. Another seat may be
  running tests at the same time: if a lock blocks you, wait and retry, or skip. Don't install packages.
- **Never** read or open: <the setup's never-read list>, or any credentials.
- Network: <the setup's rule>. Never send any project content or the owner's details anywhere.
- Test data: <the setup's rule>.
- <What can't be tested here>: mark every claim about it as reasoned (R), unless you verified it in code or by
  running something (V).

## Output

Write your report to `<scratchpad>/board-<date>/<SEAT>.md` (SEAT = your seat code), in this shape:

```
# <SEAT> — <seat name>
## Verdict (3-6 lines: <the trust question>)
## Earlier items in my area: status
| ID | Status (Fixed / Partial / Wrong / Regressed) | Evidence (file:line) | Note |
## New findings
### <SEAT>-1 <short title>
- Severity: Critical / High / Medium / Low / Info
- Basis: V or R (say what you ran or opened)
- Where: file:line (several if needed)
- Failure scenario: concrete inputs/state → what goes wrong, and who is hurt
- Fix: concrete, smallest change first
...
## Manual / device tests I'd want (if any): numbered, each with the exact steps and the expected result
```

Be concrete and calibrated: rate severity by real-world impact on <what the trust question protects>, not by
theoretical purity. Prefer a few well-evidenced findings over many weak ones, and say "nothing found" where that's
true. Finish within your budget. When you're done, reply with only the path of your report and a one-line verdict.
