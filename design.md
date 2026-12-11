# Enrollment Service — Minimum Design

## 1. Scope

A Spring Boot service that lets a learner **enroll** in, **drop** from, and be **waitlisted** for a single course offering. When a seat opens, the earliest waitlisted learner is promoted (FIFO).

Out of scope for v1: multiple offerings, payments, prerequisites, notifications, authentication (learner id is passed in), admin tooling.

## 2. Domain Model

| Entity | Fields | Notes |
|---|---|---|
| `CourseOffering` | `id`, `capacity` | One offering in v1; `capacity >= 1`. |
| `Enrollment` | `id`, `offeringId`, `learnerId`, `status`, `createdAt`, `updatedAt` | `status` ∈ `ENROLLED`, `WAITLISTED`, `DROPPED`. |

Waitlist order is determined by `createdAt` (ties broken by `id`) among `WAITLISTED` rows.

## 3. Status Lifecycle

```
            seat free                       drop
 (none) ───────────────► ENROLLED ───────────────────► DROPPED
    │                       ▲
    │ full                  │ promotion (seat opened, FIFO)
    ▼                       │
 WAITLISTED ────────────────┘
    │
    └── drop ──► DROPPED
```

`DROPPED` is terminal: a learner may enroll **only once**, so they cannot re-enter after dropping.

## 4. Policy Table

| # | Policy | Rule | Violation outcome |
|---|---|---|---|
| P1 | Single enrollment per learner | A learner may have at most one `Enrollment` record per offering, in any status (including `DROPPED`). | `409 Conflict` — `ALREADY_ENROLLED` |
| P2 | Capacity | Count of `ENROLLED` must never exceed `capacity`. | Not an error — falls to P3 |
| P3 | Waitlist when full | If `ENROLLED == capacity`, a new request is saved as `WAITLISTED` instead of rejected. | `201 Created` with status `WAITLISTED` |
| P4 | Seat available | If `ENROLLED < capacity` **and** the waitlist is empty, a new request is saved as `ENROLLED`. | `201 Created` with status `ENROLLED` |
| P5 | No queue jumping | If the waitlist is non-empty, new requests always join the waitlist, even if a seat is momentarily free. | `201 Created` with status `WAITLISTED` |
| P6 | Drop (enrolled) | An `ENROLLED` learner may drop; status becomes `DROPPED`, freeing one seat. | `200 OK` |
| P7 | Drop (waitlisted) | A `WAITLISTED` learner may drop; status becomes `DROPPED`; no seat change. | `200 OK` |
| P8 | Drop is idempotent-safe | Dropping an already `DROPPED` or non-existent enrollment makes no change. | `404 Not Found` (none) / `409 Conflict` (already dropped) |
| P9 | FIFO promotion | When a seat opens (P6), promote the `WAITLISTED` learner with the earliest `createdAt` to `ENROLLED`, in the same transaction as the drop. | Automatic |
| P10 | Eligibility on promotion | Promotion considers only `WAITLISTED` learners; `DROPPED` learners are skipped/never in the queue. | Automatic |
| P11 | No re-enroll after drop | A `DROPPED` learner cannot enroll again (follows from P1). | `409 Conflict` — `ALREADY_ENROLLED` |
| P12 | Atomicity / concurrency | Enroll, drop and promotion run in a transaction with a lock on the offering row (pessimistic write lock) so capacity is never oversold and FIFO order holds. | Concurrent requests serialize |
| P13 | Input validation | `learnerId` is required and non-blank; offering must exist. | `400 Bad Request` / `404 Not Found` |

## 5. API (minimum)

| Method | Path | Purpose | Success |
|---|---|---|---|
| `POST` | `/offerings/{offeringId}/enrollments` | Enroll (or waitlist) — body `{ "learnerId": "..." }` | `201` + enrollment |
| `DELETE` | `/offerings/{offeringId}/enrollments/{learnerId}` | Drop; triggers promotion if a seat opened | `200` + enrollment |
| `GET` | `/offerings/{offeringId}/enrollments/{learnerId}` | Get a learner's status | `200` + enrollment |
| `GET` | `/offerings/{offeringId}/waitlist` | List waitlist in FIFO order | `200` + list |

## 6. Decision Flow

**Enroll**
1. Lock offering. Validate (P13).
2. If learner has any enrollment → `409` (P1/P11).
3. If `ENROLLED < capacity` and waitlist empty → save `ENROLLED` (P4); else save `WAITLISTED` (P3/P5).

**Drop**
1. Lock offering. Find enrollment (P8).
2. Set `DROPPED`.
3. If it was `ENROLLED`, promote earliest `WAITLISTED` (P9).

## 7. Technical Choices

- Java 17+, Spring Boot, Spring Web, Spring Data JPA.
- H2 in-memory for v1 (swap for Postgres later); unique constraint on `(offering_id, learner_id)` enforces P1 at the DB level.
- `@Transactional` service layer with `PESSIMISTIC_WRITE` lock on `CourseOffering`.
- Layers: `controller` → `service` (policies live here) → `repository`.

## 8. Open Questions

1. Should a learner be allowed to re-enroll after dropping? (v1 says **no**, per README.)
2. Should the waitlist have a maximum size?
3. Should promoted learners be notified (event/email)?
4. Is "eligible" only about status, or will it later include prerequisites/holds?
