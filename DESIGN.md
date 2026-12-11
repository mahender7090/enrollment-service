# Enrollment Service — Minimum Design

## 1. Scope
Enroll, drop, and FIFO waitlist promotion for **one** course offering. A learner may hold at most one place
(enrolled or waitlisted). Eligibility is prerequisite-based and is checked at enroll time **and** again at promotion.

Out of scope: UI, catalog/learner CRUD, auth, payments, multi-offering, notifications, persistence, Docker/CI,
policy engines. (See `CLAUDE.md`.)

## 2. Domain Model (plain Java, no Spring)
| Type | State | Notes |
|---|---|---|
| `Learner` | `id`, `completedCourseIds` | Fixture data loaded at startup. |
| `CourseOffering` | `id`, `capacity`, `prerequisiteCourseIds`, `enrolled` (set), `waitlist` (FIFO list of learner **ids**) | `capacity >= 0` (see P0). Seats in use are **derived** from `enrolled.size()`; no separate counter. The waitlist holds ids only, never a copy of the learner's record. |
| `EnrollmentService` | — | `enroll(learnerId)`, `drop(learnerId)`, `snapshot()`. Returns result types; never throws for business outcomes. |

## 3. Policy Table
| # | Policy | Rule | Result |
|---|---|---|---|
| P0 | Capacity bounds | `capacity >= 0`, validated when the offering is created (fixtures); negative is rejected at startup. With `capacity = 0` there is never a free seat (`0 < 0` is false), so **every** eligible enroll request goes to the waitlist (`WAITLISTED`), and promotion never fills a seat. | — |
| P1 | Eligibility | Eligible iff learner has completed **all** prerequisite course IDs. | — |
| P2 | Unknown learner | Learner id not in fixtures. No state change. | `UNKNOWN_LEARNER` |
| P3 | Prerequisite gate (enroll/join) | Not eligible **at request time**: not enrolled, not waitlisted. This is an entry check only; it does **not** guarantee a waitlisted learner stays eligible (see P10). | `PREREQUISITE_NOT_MET` |
| P4 | Duplicate enrolled | Already enrolled. No state change. | `ALREADY_ENROLLED` |
| P5 | Duplicate waitlisted | Already waitlisted. No state change. | `ALREADY_WAITLISTED` |
| P6 | Seat available | `enrolled.size() < capacity` → add to enrolled. | `ENROLLED` |
| P7 | Course full | Otherwise (including `capacity = 0`) append to end of waitlist. No maximum waitlist size. | `WAITLISTED` |
| P8 | Drop enrolled | Remove from enrolled, then run promotion (P10). Report promoted learner (if any) and any removed-as-ineligible. | `DROPPED` |
| P9 | Drop waitlisted | Remove from waitlist; **no** promotion. | `REMOVED_FROM_WAITLIST` |
| P9a | Drop none/repeat/unknown | No state change, no promotion. | `NOT_ENROLLED` |
| P10 | FIFO promotion, skip-and-remove | While a seat is free and waitlist non-empty: take head. Eligibility is **re-evaluated from the learner's current record, read fresh at promotion time**, not from the result of the join-time check or any cached/copied learner data (completed courses may change while waiting, e.g. a completion revoked by a record correction). Eligible → enroll. Not eligible → remove, record `REMOVED_INELIGIBLE`, continue. Handles many ineligible in a row; if none eligible, seat stays open. | (part of `DROPPED`) |
| P11 | Capacity derived | Never keep a separate counter. | — |
| P12 | Atomic operations | One lock per offering around all of `enroll` and `drop`. | — |
| P12a | Re-enroll after drop | A dropped learner holds no place and may enroll again; they get a new, last position if waitlisted. | per P3–P7 |
| P13 | Rejected = no change | Any rejected operation leaves state exactly as before. | — |

## 4. Invariants (to be asserted in tests)
- `capacity >= 0` and `enrolled.size() <= capacity` (with capacity 0, `enrolled` is always empty)
- Promotion decisions use the learner's current record, not join-time eligibility
- A learner is never in both `enrolled` and `waitlist`
- No duplicates in either collection
- Waitlist preserves join order
- After any drop, if an eligible learner waits and a seat is free, the seat is filled
- Rejected operations leave state unchanged

## 5. HTTP Mapping
| Method & path | Result → status |
|---|---|
| `POST /offering/enrollments` `{ "learnerId": "..." }` | `ENROLLED` 201 · `WAITLISTED` 202 · `ALREADY_ENROLLED`/`ALREADY_WAITLISTED` 200 · `PREREQUISITE_NOT_MET` 422 · `UNKNOWN_LEARNER` 404 · malformed/blank body 400 |
| `DELETE /offering/enrollments/{learnerId}` | `DROPPED`/`REMOVED_FROM_WAITLIST` 200 · `NOT_ENROLLED` 404 |
| `GET /offering` | capacity, enrolled, waitlist |

Body always includes `{ "result": "<RESULT_CODE>", ... }`. The controller only maps request → service → result → status.

## 6. Concurrency
A single `ReentrantLock` per offering guards all of `enroll` and `drop`, making check-then-act atomic. Chosen
over finer-grained schemes because there is one offering and the critical sections are tiny; simplicity wins.
`snapshot()` returns an immutable copy taken under the same lock.

## 7. Stack
Java 21, Spring Boot 3.x, Gradle (Kotlin DSL). Only `starter-web`, `starter-validation`, `starter-test`.
In-memory storage; fixture data (one offering, a few learners) loaded by `config/`.

## 8. Layout
`domain/` (all rules) · `web/` (thin controller) · `config/` (fixtures).

## 9. Assumptions and Tradeoffs
| # | Assumption | Tradeoff / consequence |
|---|---|---|
| A1 | Exactly one offering; learners and the offering come from fixtures loaded at startup. | Simple, no CRUD or multi-offering logic. Cannot add learners or courses at runtime. |
| A2 | Learner identity is just an id supplied by the caller; no authentication. | Any caller can act for any learner. Acceptable for this exercise only. |
| A3 | State is in memory only. | No database, easy to test. All state is lost on restart and the service cannot scale beyond one instance. |
| A4 | One lock per offering covers all of `enroll` and `drop`. | Correct and easy to reason about. Operations serialize, so throughput is limited. Fine for one offering with tiny critical sections. |
| A5 | Eligibility is checked at join (fast feedback, keeps clearly ineligible learners out) and again at promotion from the learner's **current** record. | Two checks and a fresh read per promotion candidate. Needed because completions can be revoked while waiting. The join check is only an entry filter. |
| A6 | Promotion is skip-and-remove: an ineligible waitlisted learner is dropped from the queue and reported as `REMOVED_INELIGIBLE`. | Keeps the queue moving and honors FIFO among eligible learners. The learner loses their place if they later become eligible again and must re-join at the back. |
| A7 | Business outcomes are returned as result values, not thrown as exceptions. | Explicit, testable, maps cleanly to HTTP. Callers must handle every result type. |
| A8 | Re-enrolling after a drop is allowed and goes to the back of the line if full. | No special "dropped" state to track. A learner cannot keep their old position by dropping and rejoining. |
| A9 | No maximum waitlist size. | Simple and fair. Memory use is unbounded in theory. |
| A10 | `capacity >= 0`; `0` sends every eligible request to the waitlist. | Allows a "closed but accepting interest" offering. Learners may queue indefinitely with no seat ever opening. |
| A11 | No notification when a learner is promoted or removed. The drop response reports who was promoted or removed. | Less infrastructure. The promoted learner is not told unless they poll `GET /offering`. |
| A12 | Seat count is derived from `enrolled.size()` with no separate counter. | Cannot drift out of sync. Costs a size lookup (trivial for a set). |

## 10. Decisions on earlier open questions
1. Re-enrolling after a drop is **allowed** (P12a).
2. **No maximum** waitlist size for now (P7).
