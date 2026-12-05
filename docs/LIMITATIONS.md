# Limitations and Follow-up Risks

## Limitations

1. **No persistence.** State is in memory and is lost when the process exits.
2. **One offering, one process.** The lock protects a single JVM. Several instances sharing a
   store would need a database transaction or a distributed lock instead.
3. **Promotion is triggered only by enroll and drop.** A retained learner who regains eligibility
   is not promoted at that moment; they are promoted on the next enroll or drop by anyone. Until
   then a seat can sit open with an eligible learner waiting.
4. **Ineligible learners are never removed from the waitlist automatically.** A permanently
   ineligible learner stays in the queue until they drop, and each promotion pass re-checks them.
5. **Enrolled learners who lose the prerequisite keep their seat.** Nothing re-validates the roster.
6. **Capacity cannot change** after the offering is created.
7. **No notifications.** A promoted learner is reported only in the result of the drop (or enroll)
   that triggered the promotion.
8. **No authorization.** Any caller can enroll or drop any learner id.
9. **The command-line front end is a demonstration aid.** It splits on whitespace, so ids and
   course names cannot contain spaces.

## Follow-up risks

| Risk | Why it matters | Suggested follow-up |
|---|---|---|
| The directory is read while the lock is held | With a slow or remote records system, every request would queue behind one lookup | Fetch eligibility before taking the lock and re-verify inside it, or cache with invalidation |
| Promotion scans the whole waitlist | Cost grows with the number of retained ineligible learners | Expire or flag stale entries; trigger promotion from an eligibility-change event |
| Arrival order is measured at the lock | The lock is fair, so requests are served in the order they reach it. Two requests that reach it at effectively the same instant are ordered by the thread scheduler, and order before the service (network, request queue) is not tracked | Timestamp requests at the system boundary if strict arrival order across the whole path is required |
| The concurrency tests are probabilistic | With the lock removed, the two many-thread tests failed on 3 runs of 3, but the duplicate-request test failed on only 1 of 3 | Repeat them in CI, or add a deterministic interleaving test |
| No audit trail | A learner cannot be shown why they were skipped | Record promotion decisions with the reason |

## Not verified

- Behaviour on JDK versions other than 21.
- Behaviour under sustained load; the concurrency tests use at most 40 threads.
