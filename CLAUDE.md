# CLAUDE.md

## Project
A bounded course-registration slice: **enroll, drop, and FIFO waitlist promotion for ONE course offering.**
This is an interview exercise. It is judged on correct capacity/queue behavior, focused tests, small and
understandable changes, and evidence of review. It is NOT judged on feature count or infrastructure.

## Stack
- Java 21, Spring Boot 3.x, Gradle (Kotlin DSL: `build.gradle.kts`, `settings.gradle.kts`)
- Dependencies: `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-test` ONLY
- Storage: in-memory (plain Java objects / `ConcurrentHashMap`). No database of any kind.
- Scaffold: write the Gradle build files by hand (start.spring.io is not reachable from this environment).
  Use the `org.springframework.boot` and `io.spring.dependency-management` plugins, a Java 21 toolchain,
  and `tasks.test { useJUnitPlatform() }`. Generate the wrapper with `gradle wrapper` and commit
  `gradlew`, `gradlew.bat` and `gradle/wrapper/*`. Do not commit `.gradle/` or `build/` (add a `.gitignore`).

## Out of scope (do NOT add, even if it seems helpful)
- Frontend, UI, Swagger UI, catalog/course CRUD, learner CRUD, auth/identity, payments
- Multi-offering or multi-term logic, notifications, deployment, Docker, CI config
- H2, JPA, Spring Data, Flyway, or any persistence library
- OpenAPI code generation. `docs/openapi.yaml` is hand-written documentation only.
- A configurable policy engine, strategy interfaces for policies, or feature flags
- Lombok, MapStruct, or other libraries not listed above
If you believe something out of scope is needed, STOP and ask me instead of adding it.

## Architecture
- `domain/` — plain Java, NO Spring annotations. All business rules live here.
  - `Learner` (id, set of completed course IDs)
  - `CourseOffering` (id, capacity, prerequisite course IDs, enrolled set, waitlist in FIFO order)
  - `EnrollmentService` — `enroll(learnerId)`, `drop(learnerId)`, `snapshot()`
  - Result types: sealed interface / records or an enum-based result. Business outcomes are
    RETURNED as results, never thrown as exceptions.
- `web/` — thin controller that only maps request → service call → result → HTTP status. No logic.
- `config/` — fixture data loaded at startup (one offering, a few learners). No endpoints to create them.

## Business rules (authoritative — do not change without asking)
1. **Prerequisite rule:** a learner is eligible iff they have completed ALL prerequisite course IDs.
2. **Eligibility is checked twice:** when the learner tries to enroll/join the waitlist, AND again at promotion.
3. **Enroll:**
   - Unknown learner → `UNKNOWN_LEARNER`, no state change
   - Not eligible → `PREREQUISITE_NOT_MET`, never enrolled, never waitlisted
   - Already enrolled → `ALREADY_ENROLLED`, no state change
   - Already waitlisted → `ALREADY_WAITLISTED`, no state change
   - Seat available → `ENROLLED`
   - Full → appended to the end of the waitlist → `WAITLISTED`
4. **Drop:**
   - Enrolled learner → removed, then promotion runs → `DROPPED` (include promoted learner, if any, and any learners removed as ineligible)
   - Waitlisted learner → removed from waitlist, NO promotion → `REMOVED_FROM_WAITLIST`
   - Neither / repeated drop / unknown → `NOT_ENROLLED`, no state change, no promotion
5. **Promotion (FIFO, skip-and-remove policy):** while a seat is free and the waitlist is non-empty,
   take the head of the waitlist. If eligible → enroll them. If NOT eligible → remove them from the
   waitlist, record them as `REMOVED_INELIGIBLE`, and continue with the next learner.
   The loop must handle multiple ineligible learners in a row. If no eligible learner remains, the seat stays open.
6. **Capacity is derived** from the size of the enrolled set. Never keep a separate counter.

## Invariants (assert these in tests)
- enrolled count ≤ capacity
- a learner is never in both enrolled and waitlist
- no duplicates in enrolled or waitlist
- waitlist preserves join order
- after any drop, if an eligible learner is waiting and a seat is free, the seat is filled
- a failed/rejected operation leaves state exactly as it was

## Concurrency
- One `ReentrantLock` (or `synchronized`) per offering guarding the whole of `enroll` and `drop`,
  so check-then-act is atomic. Keep it simple; explain the choice in DESIGN.md.
- `snapshot()` returns an immutable copy taken under the lock.

## HTTP mapping
- `POST /offering/enrollments` body `{ "learnerId": "..." }`
  - `ENROLLED` → 201, `WAITLISTED` → 202, `ALREADY_ENROLLED` / `ALREADY_WAITLISTED` → 200
  - `PREREQUISITE_NOT_MET` → 422, `UNKNOWN_LEARNER` → 404, malformed/blank body → 400
- `DELETE /offering/enrollments/{learnerId}`
  - `DROPPED` / `REMOVED_FROM_WAITLIST` → 200, `NOT_ENROLLED` → 404
- `GET /offering` → capacity, enrolled, waitlist
- Response body always includes `{ "result": "<RESULT_CODE>", ... }`.

## Testing conventions
- JUnit 5 + AssertJ. Domain tests are plain unit tests (no Spring context).
- A few `@WebMvcTest` tests only to verify HTTP status mapping.
- Test names describe behavior, e.g. `dropPromotesEarliestEligibleLearner`.
- Write tests FIRST when asked; do not implement logic in the same step unless I ask.
- Required coverage: capacity available, full capacity, duplicate enroll, duplicate waitlist,
  FIFO promotion (3+ waitlisted), ineligible head skipped, multiple ineligible in a row,
  all waitlisted ineligible, prerequisite failure, drop of waitlisted learner, invalid/unknown drop,
  repeated drop, capacity 0, concurrency (~50 threads into capacity 10).
- Run tests with: `./gradlew test` (report: `build/reports/tests/test/index.html`)

## Git workflow (cloud session)
- Commit after each completed task with a clear message (e.g. `test: add FIFO promotion tests`) and push.
- Before starting each new task, run `git pull` — I may have pushed edits (especially to AI_LOG.md).

## Working rules
- Make small, focused changes. Show me a plan before large edits.
- Do not modify tests to make them pass unless I explicitly agree the test is wrong.
- Do not add files, dependencies, or endpoints not described here without asking.
- No secrets, credentials, or real personal data anywhere.

## AI_LOG.md
After completing each task I give you, append an entry to `AI_LOG.md` in this exact format:

```
### Entry N — <short title>
- **Prompt (verbatim):** <my prompt>
- **AI response summary:** <2–3 lines, factual>
- **Files changed:** <list>
- **Decision:** TODO (human)
- **Verification:** TODO (human)
```

Never fill in Decision or Verification yourself. I write those.
