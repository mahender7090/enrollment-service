# AI Log

### Entry 1 — Initial design doc
- **Prompt (verbatim):** This project about an enrollment service which enables a learner to enroll for courses. Let's start with a minimum design for this requirement. Prepare a design.md with the policy table
- **AI response summary:** Created a design doc with a policy table, but it ignored CLAUDE.md (branch was missing it) and assumed JPA/H2 and a different API.
- **Files changed:** design.md
- **Decision:** Asked to rebase to main and re-do design.md.
- **Verification:** Observed that the design.md didn't adhere to my instructions on claude.md and asked it rebase the branch from master. 

### Entry 2 — Rename branch, sync CLAUDE.md, align design
- **Prompt (verbatim):** Give meaningful names for the branch and I see that CLAUDE.md from main is missing in the branch
- **AI response summary:** Rebased onto origin/main to pick up CLAUDE.md, renamed branch to claude/enrollment-service-design-doc, and rewrote the design as DESIGN.md to follow CLAUDE.md (prerequisites, result codes, HTTP mapping, in-memory, lock).
- **Files changed:** design.md → DESIGN.md, AI_LOG.md
- **Decision:** TODO (human)
- **Verification:** Observed a gap in eligibility check, resolved open questions and added a condition for capacity>=0.

### Entry 3 — Re-check eligibility at promotion, capacity >= 0, resolve open questions
- **Prompt (verbatim):** In P3,  eligibility is checked when a learner joins and this way an ineligible learner can never reach the waitlist. Correct this because the eligibility might change during waiting for example, a completed course is revoked after a record correction. Promotion should re-read the learner's current record instead of from the cache
In the open questions:
q1: That's right
q2: No max waitlist as of now. 
Lastly, capacity should always be >= 0. If it's 0, then every new enrollment goes to waitlist. Make this explicit
- **AI response summary:** Reworded P3 as an entry-only check and made P10 re-read the learner's current record at promotion. Added P0 (capacity >= 0, capacity 0 sends every eligible enroll to the waitlist) and P12a (re-enroll after drop allowed). Replaced open questions with recorded decisions.
- **Files changed:** DESIGN.md, AI_LOG.md

### Entry 4 — Assumptions and tradeoffs section
- **Prompt (verbatim):** Add an assumptions section and it's tradeoff too just to keep it clear.
- **AI response summary:** Added section 9 to DESIGN.md as a table of 12 assumptions, each with its tradeoff. Renumbered the decisions section to 10.
- **Files changed:** DESIGN.md, AI_LOG.md

### Entry 5 — OpenAPI spec
- **Prompt (verbatim):** Looks good. In previous edit, I deliberately removed Decision and Verification sections from CLAUDE.md as AI_LOG.md is already capturing it in my prompt and your response. So, adapt this and move to design the openAPI spec for this
- **AI response summary:** Wrote hand-authored docs/openapi.yaml for the three endpoints with all result codes and HTTP statuses per CLAUDE.md. Added `INVALID_REQUEST` for the 400 body and `promoted`/`removedIneligible`/`waitlistPosition` fields. Removed the stale Decision/Verification TODO lines from Entry 4.
- **Files changed:** docs/openapi.yaml, AI_LOG.md

### Entry 6 — Fix Redocly security errors
- **Prompt (verbatim):** The redocly linter shows 3 errors and they all point to security. As we don't need security for this api's, just add an empty security [] and commit it
- **AI response summary:** Added a top-level `security: []` to docs/openapi.yaml, declaring that no operation requires authentication. This addresses the three security-defined lint errors; I did not re-run Redocly.
- **Files changed:** docs/openapi.yaml, AI_LOG.md

### Entry 7 — Scaffold Spring Boot app with failing tests
- **Prompt (verbatim):** Okay. Now let's go ahead with the implementation. 
Scaffold a spring boot application with minimal dependecies required for this project and add failing test cases to it. Validate that the project builds and starts up correctly.
- **AI response summary:** Hand-wrote the Gradle Kotlin build (Spring Boot 3.5.0, Java 21, web/validation/test only), wrapper, domain/web/config skeleton whose methods throw "not implemented", and fixture data. Added 21 domain tests, 13 `@WebMvcTest` status-mapping tests and a context-load test. `./gradlew build -x test` passes, the app starts on :8080, and `./gradlew test` gives 35 tests with 34 failing and the context test passing.
- **Files changed:** build.gradle.kts, settings.gradle.kts, gradlew, gradlew.bat, gradle/wrapper/*, .gitignore, src/main/resources/application.properties, src/main/java/com/example/enrollment/** (EnrollmentApplication, domain/*, web/*, config/FixtureConfig), src/test/java/com/example/enrollment/** (EnrollmentServiceTest, EnrollmentControllerTest, EnrollmentApplicationTests), AI_LOG.md

### Entry 8 — Richer enroll result; nullable promoted on drop
- **Prompt (verbatim):** 1. Ok
2. Let enroll get a richer type. Let drop return promoted and removedIneligiible but as null and empty when not relevant.
- **AI response summary:** Split the enroll enum into `EnrollStatus` plus a new `EnrollResult(status, waitlistPosition)` record, and changed `DropResult.promoted` from `Optional<String>` to a nullable `String` with `removedIneligible` empty when not relevant. Updated the domain and web tests (position assertions, null promoted) and the OpenAPI descriptions. Still stubs only: 36 of 37 tests fail, the context test passes.
- **Files changed:** domain/EnrollStatus.java, domain/EnrollResult.java, domain/DropResult.java, EnrollmentServiceTest.java, EnrollmentControllerTest.java, docs/openapi.yaml, AI_LOG.md

### Entry 9 — Race-condition tests
- **Prompt (verbatim):** I see that the tests for race conditions are missing for example a leaner trying to enroll concurrently and if a drop executed outside a lock, a new enroller would get the freed seat before the first the person in the waitlist
- **AI response summary:** Added six concurrency tests with a shared start-latch helper: same learner enrolling or joining the waitlist concurrently, same learner dropped concurrently, a drop racing a new enroller (200 iterations, waitlist head must keep the freed seat), concurrent drops mixed with 20 newcomers (FIFO order preserved), and snapshots read during writes. They fail against the stubs (all 28 domain tests now fail); no logic implemented.
- **Files changed:** src/test/java/com/example/enrollment/domain/EnrollmentServiceTest.java, AI_LOG.md

### Entry 10 — Implement EnrollmentService
- **Prompt (verbatim):** Implement EnrollmentService to make the tests pass
- **AI response summary:** Implemented `enroll`, `drop`, `snapshot` and FIFO skip-and-remove promotion under a single `ReentrantLock`, re-reading each candidate from `LearnerDirectory`, and made `CourseOffering` reject negative capacity. 26 of 28 domain tests pass. The other 2 fail because the test helper `assertInvariants` calls AssertJ `doesNotContainAnyElementsOf`, which throws on an empty waitlist; a one-line test fix (`Collections.disjoint`) is pending your agreement. Controller tests are still stubbed.
- **Files changed:** domain/EnrollmentService.java, domain/CourseOffering.java, AI_LOG.md

### Entry 11 — Fix invariant helper in domain tests
- **Prompt (verbatim):** Yes, apply the fix
- **AI response summary:** Replaced `doesNotContainAnyElementsOf` with `Collections.disjoint` in the `assertInvariants` test helper (same check, but no longer throws on an empty waitlist). All 28 domain tests pass on three runs. As a mutation check, removing the lock from `drop` made `newEnrollerNeverTakesSeatFreedByDropAheadOfWaitlistHead` fail twice; the lock was then restored.
- **Files changed:** src/test/java/com/example/enrollment/domain/EnrollmentServiceTest.java, AI_LOG.md

### Entry 12 — Implement the controller
- **Prompt (verbatim):** Implement the controller to make the web tests pass
- **AI response summary:** Implemented `EnrollmentController` as a thin mapping layer (results to 201/202/200/404/422, drop to 200/404, GET snapshot) with `@NotBlank` on `EnrollRequest` and handlers returning 400 `INVALID_REQUEST` for blank, missing or malformed bodies. All 43 tests pass (28 domain, 14 web, 1 context), and a curl run against the started app returned the expected statuses and bodies.
- **Files changed:** web/EnrollmentController.java, web/EnrollRequest.java, AI_LOG.md

### Entry 13 — Senior Java code review with fixes
- **Prompt (verbatim):** Consider yourself as a Senior reviewer for java and spot bugs or non-adherence to Java coding standards and report them in a md file and also fix them immediately without breaking the functionality
- **AI response summary:** Reviewed all code, lint output and live-app probes; wrote REVIEW.md with 6 fixed findings and 7 reported-only items. Fixes: per-offering lock moved into `CourseOffering`, numeric/boolean `learnerId` now rejected with 400, typed response records instead of `Map<String,Object>`, null guards, `-Xlint:all`, IDE ignores. Added 9 tests (52 total, all green); existing tests untouched.
- **Files changed:** REVIEW.md, domain/CourseOffering.java, domain/EnrollmentService.java, web/EnrollmentController.java, config/JacksonConfig.java, build.gradle.kts, .gitignore, EnrollmentServiceHardeningTest.java, EnrollmentControllerEdgeCaseTest.java, AI_LOG.md

### Entry 14 — Test cleanup (R6)
- **Prompt (verbatim):** Go ahead and Do the test cleanup
- **AI response summary:** Rewrote `concurrentEnrollmentsNeverExceedCapacity` to use the shared `runConcurrently` helper instead of a hand-rolled executor that leaked on failure. Assertions are unchanged; 52 tests pass on three consecutive runs. Moved R6 to "Fixed" (F7) in REVIEW.md.
- **Files changed:** src/test/java/com/example/enrollment/domain/EnrollmentServiceTest.java, REVIEW.md, AI_LOG.md

### Entry 15 — Update README
- **Prompt (verbatim):** Update the readme
- **AI response summary:** Rewrote README.md with requirements, build/test/run commands, fixture data, API summary with curl examples, project layout and a concurrency note. Kept the original description and clarified that a dropped learner may re-enroll and that promotion re-checks eligibility.
- **Files changed:** README.md, AI_LOG.md

### Entry 16 — Open pull request, remove unused branch
- **Prompt (verbatim):** Create a pull request. I will review and merge it main. Delete the other branch which wasn't used
- **AI response summary:** Opened PR #1 from `claude/enrollment-service-design-doc` into `main`. Deleting the unused remote branch `claude/funny-einstein-lvjc9g` (it only holds the original pre-rebase design commit) was refused by the GitHub proxy (HTTP 403), so it still exists and needs deleting by the user.
- **Files changed:** AI_LOG.md
