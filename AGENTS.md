# AGENTS.md

Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.

**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.

## 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

## 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

## 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

## 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:
- "Add validation" → "Write tests for invalid inputs, then make them pass"
- "Fix the bug" → "Write a test that reproduces it, then make it pass"
- "Refactor X" → "Ensure tests pass before and after"

For multi-step tasks, state a brief plan:
```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.

## 5. Git Worktrees for New Work

**Always isolate new work in a dedicated git worktree.**

- Do not make code changes directly in the primary working tree when starting a new feature, bug fix, or roadmap task.
- Create a new worktree and branch from `main` (e.g., `git worktree add ../RuneReader-Android-<task> -b feat/<task> main`) and perform all edits, builds, and tests there.
- Copy `local.properties` into the worktree if needed so Gradle can resolve the Android SDK and local test config.
- Start Claude Code from the worktree's root when using the `compose-hot-reload` MCP server. `.mcp.json` runs the `./gradlew` of the folder Claude was started in, so the server only sees a Desktop app launched from that same checkout.
- Keep commits scoped to the worktree's branch, and remove the worktree (`git worktree remove <path>`) once merged or no longer needed.

## 6. Prefer the Android CLI (`android`)

**Use the `android` CLI wherever it covers the task.**

- **Build, install, and launch:** `android build`, `android install`, `android run` (uses fast incremental delta installs).
- **Emulator management:** `android emulator list`, `android emulator start <avd>`, `android emulator stop <avd>`.
- **UI inspection and interaction:** `android layout`, `android screen capture`, `android screen resolve`, `android input` (`tap`, `text`, `swipe`, `scroll`, `key`).
- **Previews, docs, and SDK:** `android preview`, `android docs search`/`fetch`, `android analyze`, `android sdk`.
- Fall back to `./gradlew` or `adb` only for tasks the `android` CLI does not cover (e.g., `./gradlew test`, `./gradlew connectedAndroidTest`, `adb devices`, `adb logcat`).

## 7. Verify on an Emulator Before Declaring Done

**Do not declare an Android feature, bug fix, or UI/behavior change done until it is verified on an available emulator.**

Docs-only or non-Android changes (e.g., `desktopApp`-only) are exempt.

### Emulator Locking (Multi-Agent Coordination)

Because multiple agents may work in parallel across git worktrees on the same host, always coordinate emulator access with `scripts/emulator-lock.sh` (atomic lockfiles in `/tmp/android-emulator-locks`, defaulting to the current worktree path as owner with a 15-minute stale-lock expiry):

1. Check running emulators (`adb devices`) and lock status (`scripts/emulator-lock.sh status`).
2. If a running emulator is free, acquire it before deploying or interacting:
   `scripts/emulator-lock.sh acquire <serial>`
3. If all running emulators are locked by another agent, **do not boot another emulator** (to save host RAM/CPU). Wait briefly and retry with `--wait` (e.g., `scripts/emulator-lock.sh acquire <serial> --wait 60`). If it remains busy, stop and report blocked to the user.
4. If no emulator is running, start one with `android emulator list` and `android emulator start <avd>`, then acquire its lock once it appears in `adb devices`.
5. Always release the lock when done (including on failure):
   `scripts/emulator-lock.sh release <serial>`

### Emulator Verification Checklist

- Target the locked emulator explicitly (`--device=<serial>` for `android` commands, `-s <serial>` for `adb`).
- Deploy and launch the app with `android run --device=<serial>`.
- Exercise the changed flow with `android input` and verify expected UI/state using `android layout` and/or `android screen capture` (inspect captured PNGs visually).
- Check `adb -s <serial> logcat -d` for crashes or unexpected errors, and run relevant instrumented tests (`./gradlew connectedAndroidTest`) when applicable.

---

**These guidelines are working if:** fewer unnecessary changes in diffs, fewer rewrites due to overcomplication, and clarifying questions come before implementation rather than after mistakes.

All code should adhere to the `@specs/project_spec.md` and related specifications in `specs/`.
