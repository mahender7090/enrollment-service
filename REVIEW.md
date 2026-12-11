# Code Review — enrollment-service

Reviewer stance: senior Java reviewer. Scope: all of `src/main`, `src/test`, `build.gradle.kts`, `.gitignore`.
Method: read every file, compiled with `-Xlint:all`, and probed the running app with malformed requests.
Baseline before review: 43 tests green. After fixes: 52 tests green (9 new tests), no compiler warnings.

Severity: **High** = can produce wrong behavior, **Medium** = correctness/robustness risk or clear standards breach, **Low** = polish.

## Fixed

| # | Sev | Finding | Fix | Verified by |
|---|---|---|---|---|
| F1 | High | **Lock lived in `EnrollmentService`, not the offering.** `CLAUDE.md` requires one lock *per offering*. Two service instances over the same `CourseOffering` (e.g. a second bean or a test) would use different locks and could oversell seats. | Lock moved into `CourseOffering`; the service uses `offering.lock`. State fields documented as guarded by it. | New `serviceInstancesSharingAnOfferingShareItsLockSoCapacityIsNeverExceeded`; fails if each service owns its lock. |
| F2 | High | **`{"learnerId":123}` / `true` was silently coerced to `"123"`/`"true"`**, so a malformed request got `404 UNKNOWN_LEARNER` (or could even match a real id) instead of `400`. Found by probing the live app. | `JacksonConfig` makes integer, float and boolean to String coercion fail, which yields the existing `400 INVALID_REQUEST`. | New parameterized `nonStringOrNonObjectBodiesReturn400WithResultCode`; confirmed with curl. |
| F3 | Medium | **Controller returned raw `Map<String, Object>`.** Untyped, loses the contract at compile time, and the `Map.of(...)` error body could not hold nulls. | Typed records `EnrollResponse`, `DropResponse`, `OfferingResponse`, `ErrorResponse`. `waitlistPosition` is `@JsonInclude(NON_NULL)`; `promoted` stays `null` and `removedIneligible` stays `[]`, as the OpenAPI spec says. | All 14 existing web tests unchanged and green; curl output identical. |
| F4 | Medium | **No null guards in the domain.** `enroll(null)`/`drop(null)` surfaced as an incidental `NullPointerException` deep in `ConcurrentHashMap.get`; constructor args unchecked. | `Objects.requireNonNull` on the service constructor and on `learnerId` in `enroll`/`drop`. | New `nullLearnerIdIsRejectedExplicitly`. |
| F5 | Low | **Lint was off.** Standard practice is to compile with warnings on. | `-Xlint:all,-processing` added to `JavaCompile`; the build is warning-free. | `compileJava --rerun-tasks`. |
| F6 | Low | **`.gitignore` missed IDE/build output** (`.idea/`, `*.iml`, `.vscode/`, `out/`). | Entries added. | — |

## Reported, not changed

| # | Sev | Finding | Why left |
|---|---|---|---|
| R1 | Medium | `CourseOffering` exposes package-private mutable fields that the service manipulates directly (weak encapsulation). | Moving the promotion logic into the offering is a larger refactor than "fix without breaking"; the domain package boundary and lock documentation contain the risk. Candidate for a follow-up. |
| R2 | Low | Framework errors (`415` missing content type, `405` wrong method) return Spring's default JSON, not `{ "result": ... }`. `CLAUDE.md` says bodies always include `result`. | The OpenAPI spec defines no such responses; adding a result code needs your decision. |
| R3 | Low | `GET /offering` has no `result` field (same `CLAUDE.md` wording). | Matches the reviewed OpenAPI spec. |
| R4 | Low | `CourseOffering.id` is stored but never read. | Part of the documented model; harmless. |
| R5 | Low | Waitlist is an `ArrayList`: `indexOf`, `remove(0)` and `remove(Object)` are O(n). | Irrelevant at this scale; clarity wins. Revisit only if waitlists grow large. |
| R6 | Low | Test code: `EnrollmentServiceTest.concurrentEnrollmentsNeverExceedCapacity` does not shut its pool down if an assertion throws (the newer tests use `shutdownNow` in `finally`); the helper reads two overlapping 50-thread patterns. | `CLAUDE.md` forbids editing existing tests without your agreement. Easy follow-up: reuse `runConcurrently`. |
| R7 | Low | `EnrollResult` does not enforce "`waitlistPosition` non-null iff waitlisted" in its constructor. | An existing web test builds `WAITLISTED` with a null position; enforcing it would break that test. |

## Checked and found sound
- Drop plus promotion is atomic under one lock; promotion re-reads each candidate's current record and handles several ineligible learners in a row.
- Capacity is derived from `enrolled.size()`; a negative capacity is rejected; capacity 0 waitlists everyone.
- Rejected operations leave state unchanged; `snapshot()` is an immutable copy taken under the lock.
- Mutation check: removing the lock from `drop` makes `newEnrollerNeverTakesSeatFreedByDropAheadOfWaitlistHead` fail.
- Dependencies are exactly the three starters; no persistence library, Lombok, or out-of-scope code.
