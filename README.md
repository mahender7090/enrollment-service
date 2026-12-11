# enrollment-service

A Spring Boot app that supports enrollment, dropping, and FIFO waitlist promotion for one course offering.
A learner holds at most one place (enrolled or waitlisted) at a time. When the course is full, eligible
learners join the waitlist. When a seat opens, the earliest eligible learner is promoted. Eligibility is
re-checked from the learner's current record at promotion, and learners who no longer qualify are removed
from the waitlist.

## Requirements
- Java 21
- Nothing else: the Gradle wrapper is included. State is in memory (no database).

## Build, test, run
```bash
./gradlew test      # 52 tests; report: build/reports/tests/test/index.html
./gradlew bootRun   # starts on http://localhost:8080
```

## Fixture data
Loaded at startup (`config/FixtureConfig`); there are no endpoints to create it.
- Offering `CS-201`: capacity 2, prerequisite `CS-101`.
- Learners `l-1` to `l-4` have completed `CS-101` (eligible). `l-5` has not (ineligible).

## API
Full contract: [`docs/openapi.yaml`](docs/openapi.yaml). Every response body includes a `result` code.

| Request | Outcome |
|---|---|
| `POST /offering/enrollments` `{"learnerId":"l-1"}` | `ENROLLED` 201 · `WAITLISTED` 202 (with `waitlistPosition`) · `ALREADY_ENROLLED` / `ALREADY_WAITLISTED` 200 · `PREREQUISITE_NOT_MET` 422 · `UNKNOWN_LEARNER` 404 · bad body 400 |
| `DELETE /offering/enrollments/{learnerId}` | `DROPPED` 200 (with `promoted` and `removedIneligible`) · `REMOVED_FROM_WAITLIST` 200 · `NOT_ENROLLED` 404 |
| `GET /offering` | `capacity`, `enrolled`, `waitlist` (FIFO order) |

Try it:
```bash
curl -X POST localhost:8080/offering/enrollments -H 'Content-Type: application/json' -d '{"learnerId":"l-1"}'
curl localhost:8080/offering
curl -X DELETE localhost:8080/offering/enrollments/l-1
```

## Project layout
| Path | Purpose |
|---|---|
| `src/main/java/.../domain` | All business rules, plain Java (`EnrollmentService`, `CourseOffering`, result types) |
| `src/main/java/.../web` | Thin controller: request, service call, result, HTTP status |
| `src/main/java/.../config` | Fixture data and Jackson settings |
| `DESIGN.md` | Policy table, assumptions and tradeoffs, concurrency choice |
| `docs/openapi.yaml` | Hand-written API specification |
| `REVIEW.md` | Code review findings and fixes |
| `CLAUDE.md` | Project rules for the AI assistant |
| `AI_LOG.md` | Log of each AI-assisted task: prompt, summary, files changed |

## Concurrency in one line
One lock per offering guards every enroll, drop (including promotion) and snapshot, so a newcomer can never
take a seat ahead of the waitlist head. See `DESIGN.md`.
