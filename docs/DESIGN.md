# Design Specification: Course Waitlist

## 1. Scope

One course offering with three behaviours: enroll, drop, and FIFO waitlist promotion.

Out of scope, as the brief requires: frontend, course catalog, payments, identity, multi-term
registration, deployment, a database, and a configurable policy engine.

No starter project was supplied, so the implementation is a plain Java 21 service with an
in-memory store and a thin command-line front end.

## 2. Assumptions

| # | Assumption |
|---|---|
| A1 | **Prerequisite rule.** The offering lists required course ids. A learner is eligible when their completed courses include every one of them. An offering with no required courses accepts every known learner. |
| A2 | **Eligibility is checked twice:** on the enroll request and again at promotion time, because a learner's record can change while they wait. |
| A3 | **Ineligible on enroll:** the request is rejected. The learner is neither enrolled nor waitlisted. |
| A4 | **Ineligible at promotion (the policy the brief asks for): skip and retain.** The learner is passed over and keeps their position. The seat goes to the next eligible learner. |
| A5 | **The waitlist has priority over new requests.** Open seats are offered to the waitlist before a new request is considered, so a retained learner who regains eligibility is not overtaken by a newcomer. |
| A6 | **A new eligible learner may take an open seat past retained ineligible learners.** This follows from A4: a seat is not held for someone who cannot use it. |
| A7 | **Dropping while waitlisted** removes the learner from the queue and promotes nobody. |
| A8 | **A learner who drops and enrolls again** is a new request and joins the end of the waitlist. |
| A9 | **An enrolled learner who later loses the prerequisite keeps their seat.** Removing enrolled learners is a registrar decision and is outside this slice. |
| A10 | **Capacity is fixed** when the offering is created and is at least 1. |
| A11 | **Learners must exist** in the learner directory. Ids are trimmed of surrounding whitespace and are case-sensitive. |

Why skip and retain rather than remove (A4): removal is irreversible and would punish a learner
for what may be a temporary record problem, while blocking the queue behind them would leave a
seat empty with eligible learners waiting. Skipping keeps the seat in use and the queue fair.
The cost is that permanently ineligible learners stay in the queue until they drop.

## 3. Service boundary

```
WaitlistCli  ->  CourseOfferingService  ->  CourseOffering      (state)
                                        ->  LearnerDirectory    (learner records)
```

- `CourseOfferingService` is the boundary. Every rule lives there. Callers never touch
  `CourseOffering` directly.
- `CourseOffering` holds state and guards only its own bounds (it refuses to exceed capacity).
- `LearnerDirectory` is an interface with one in-memory implementation. It is the single seam:
  tests use it to change a learner's record mid-test, and a real records system would plug in here.
- `WaitlistCli` parses a line, calls the service and prints the result. It holds no rules.

## 4. API

```java
EnrollResult enroll(String learnerId)
DropResult   drop(String learnerId)
List<String> roster()          // copy, enrollment order
List<String> waitlist()        // copy, earliest first
int          capacity()
int          seatsAvailable()
```

Business outcomes are returned as statuses, never thrown. Exceptions are reserved for programmer
errors, such as constructing an offering with capacity 0.

| `EnrollStatus` | Meaning | State change |
|---|---|---|
| `ENROLLED` | Learner holds a seat | Added to roster |
| `WAITLISTED` | Course full | Added to end of waitlist |
| `ALREADY_ENROLLED` | Duplicate request | None |
| `ALREADY_WAITLISTED` | Duplicate request; position kept | None |
| `PREREQUISITE_NOT_MET` | Not eligible | None |
| `UNKNOWN_LEARNER` | Id not in directory | None |
| `INVALID_REQUEST` | Null or blank id | None |

| `DropStatus` | Meaning | State change |
|---|---|---|
| `DROPPED` | Seat given up; `promotedLearners` lists who was promoted | Removed from roster, promotion runs |
| `REMOVED_FROM_WAITLIST` | Learner left the queue | Removed from waitlist |
| `NOT_ENROLLED` | Not on roster or waitlist, including a repeated drop | None |
| `UNKNOWN_LEARNER` | Id not in directory | None |
| `INVALID_REQUEST` | Null or blank id | None |

`DropResult.promotedLearners` is a list because one drop can fill more than one seat: if seats
were already open with retained learners who have since regained eligibility, they are all
promoted together (covered by a test).

## 5. Data model

| Field | Type | Notes |
|---|---|---|
| `offeringId` | `String` | Not blank |
| `capacity` | `int` | At least 1, immutable |
| `requiredCourses` | `Set<String>` | Immutable copy |
| `roster` | `LinkedHashSet<String>` | Learner ids, enrollment order |
| `waitlist` | `LinkedHashSet<String>` | Learner ids, arrival order |

An insertion-ordered set gives FIFO order and duplicate rejection from one structure, and removal
from the middle of the queue is direct. The sets hold ids, not learner objects, so eligibility is
always read fresh from the directory.

## 6. Invariants

These hold whenever the service lock is released:

1. `roster.size() <= capacity`.
2. No learner is in both the roster and the waitlist.
3. No learner appears twice in either (guaranteed by the set).
4. If a seat is free, no waitlisted learner was eligible when the last operation completed.
5. A rejected request (`INVALID_REQUEST`, `UNKNOWN_LEARNER`, `PREREQUISITE_NOT_MET`,
   `NOT_ENROLLED`, and both `ALREADY_*`) does not add, remove or reorder the requesting learner.

## 7. Promotion rule

Promotion lives in one private method, `fillOpenSeats()`, called after a seat is dropped and at
the start of every enroll:

```
for each waitlisted learner, earliest first:
    stop if no seat is free
    if the learner is eligible: move them to the roster
    otherwise: leave them where they are
```

Keeping it in one method is what makes the policy consistent: there is only one place where
skip-and-retain can be applied.

Enroll flow: validate id -> lock -> `fillOpenSeats()` -> already enrolled? -> already waitlisted?
-> eligible? -> seat free ? roster : waitlist.

Drop flow: validate id -> lock -> on roster ? remove and `fillOpenSeats()` : on waitlist ? remove
: `NOT_ENROLLED`.

## 8. Concurrency and persistence

- **Concurrency.** One `ReentrantLock` in the service wraps the whole of every enroll and drop,
  including the eligibility check and promotion. Read views take the same lock and return copies.
  Each operation is therefore atomic. The lock is created as fair (`new ReentrantLock(true)`), so
  requests that are waiting for it are served in the order they arrived at it; a later request
  cannot jump ahead of an earlier one that is already waiting. This keeps first-come, first-served
  true under contention, at a small throughput cost that does not matter for one offering.
- **Persistence.** None. State is in memory and is lost when the process exits. The brief rules
  out adding a database when no starter requires one.

## 9. Tradeoffs

| Decision | Reason | Cost |
|---|---|---|
| One coarse lock | Simple to reason about and test; one offering has nothing else to contend with | Would need a lock per offering if more were added |
| Ids in the sets, eligibility read on each check | Always current; no stale copies | A directory lookup per check; promotion is O(waitlist length) |
| Directory read while holding the lock | Check and state change are atomic | A slow remote directory would hold the lock; fine in memory |
| Result statuses instead of exceptions | Duplicates and repeated drops are normal outcomes, and each is testable by status | Callers must check the status |
| Policy fixed in code | The brief forbids a policy engine | Changing the policy means changing `fillOpenSeats()` |
| No repository interface | Nothing to swap; an unused abstraction would be scope creep | Adding persistence later means introducing one |

## 10. Test coverage against the acceptance criteria

| Criterion | Tests in `CourseOfferingServiceTest` |
|---|---|
| 1. Enroll with capacity and prerequisite | `enroll_withFreeSeatAndPrerequisiteMet_enrollsLearner`, `enroll_whenOfferingHasNoPrerequisites_...` |
| 2. Full course waitlists once, no duplicates | `enroll_whenFull_putsEligibleLearnerOnWaitlist`, `enroll_whenAlreadyEnrolled_...`, `enroll_whenAlreadyWaitlisted_...` |
| 3. Drop promotes earliest eligible | `drop_promotesEarliestWaitlistedLearner`, `drop_repeatedDropsPromoteInFifoOrder` |
| 4. Ineligible never enrolled or promoted; policy consistent | `enroll_whenPrerequisiteNotMet...` (3), `drop_skipsIneligibleLearnerAtFront_...`, `drop_whenEveryWaitlistedLearnerIsIneligible_...`, and the four retained-learner tests |
| 5. Invalid requests and duplicate drops | `enroll_with{Null,Blank,Unknown}...`, `drop_with{Null,Blank,Unknown}...`, `drop_repeatedForSameLearner_...`, `drop_learnerWhoNeverEnrolled_...` |
| 6. Concurrency | `enroll_concurrentRequestsFromDistinctLearners_neverExceedCapacity`, `enroll_concurrentDuplicateRequestsForOneLearner_createOneRecord`, `drop_concurrentDropsOfAFullRoster_promoteEachWaitlistedLearnerOnce` |
