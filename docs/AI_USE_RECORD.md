# AI Prompt and Use Record

## Prompts Used During Development

### Prompt 1 — Base Architecture

Design a Course Waitlist service using Java 21. The service should support enrollment, dropping, fixed course capacity, prerequisites, and FIFO waitlist promotion.

Propose a layered architecture with clear separation between domain state, business logic, learner records, and CLI interaction. Keep the implementation in-memory and avoid introducing Spring Boot, databases, frontend, or unnecessary abstractions.

### Prompt 2 — Domain Model

Design the `CourseOffering` domain class with offering ID, immutable capacity, required course IDs, enrolled learner IDs, and waitlisted learner IDs.

Use `LinkedHashSet<String>` to preserve insertion order and prevent duplicate learner IDs. Ensure the domain class enforces capacity bounds and does not contain prerequisite validation or promotion logic.

### Prompt 3 — Learner Directory

Create a `LearnerDirectory` interface and an `InMemoryLearnerDirectory` implementation.

The directory should provide learner records and completed course IDs. Keep learner information separate from course offering state so eligibility can be evaluated using the latest learner records.

Make the directory replaceable in tests so learner prerequisites can change while they are waitlisted.

### Prompt 4 — Service API and Result Types

Define the public API for `CourseOfferingService`, including enroll, drop, roster, waitlist, capacity, and available seats.

Create immutable `EnrollResult` and `DropResult` classes with status enums representing successful operations, duplicate requests, invalid IDs, unknown learners, prerequisite failures, and unsuccessful drops.

Use status-based results for normal business outcomes instead of exceptions.

### Prompt 5 — Enrollment Implementation

Implement `CourseOfferingService.enroll(String learnerId)`.

Validate and normalize learner IDs, check learner existence, reject duplicate enrollment and waitlist requests, validate prerequisites, and enroll the learner if capacity is available.

If the course is full, add the eligible learner to the end of the waitlist. Ensure rejected requests do not modify roster or waitlist state.

### Prompt 6 — Drop and FIFO Promotion

Implement `CourseOfferingService.drop(String learnerId)`.

When an enrolled learner drops, remove them from the roster and promote the earliest eligible waitlisted learner.

Create a private `fillOpenSeats()` method that centralizes promotion logic and returns the list of promoted learner IDs.

Dropping a waitlisted learner should remove them from the queue without triggering promotion.

### Prompt 7 — Dynamic Prerequisite Validation

Refine the promotion logic to recheck prerequisites using the latest learner records.

If a waitlisted learner is ineligible at promotion time, skip them and retain their original position in the queue.

Continue scanning for the next eligible learner. Ensure the implementation safely modifies the waitlist during iteration without causing `ConcurrentModificationException`.

### Prompt 8 — Waitlist Priority and Open Seats

Update the enrollment flow so `fillOpenSeats()` executes before processing a new enrollment request.

This ensures eligible waitlisted learners receive priority over newcomers whenever seats are available.

Allow new eligible learners to take open seats if retained waitlisted learners are currently ineligible. Ensure the same promotion method is used after drops and before enrollment.

### Prompt 9 — Input Validation and State Invariants

Review the service for input validation and state consistency.

Normalize learner IDs by trimming surrounding whitespace while preserving case sensitivity.

Enforce the following invariants:
- Roster size never exceeds capacity.
- A learner cannot appear in both roster and waitlist.
- Duplicate learner IDs are not permitted.
- Rejected requests do not modify the requesting learner's state.
- No eligible waitlisted learner is left behind when a seat is available after an operation.

### Prompt 10 — Thread Safety

Make `CourseOfferingService` thread-safe using a single fair `ReentrantLock`.

Protect the complete enroll and drop operations, including validation, prerequisite checking, state changes, and promotion.

Use try-finally to release the lock. Ensure roster and waitlist read operations acquire the same lock and return defensive copies.

Avoid introducing additional synchronization mechanisms.

### Prompt 11 — Unit and Concurrency Testing

Create `CourseOfferingServiceTest` using JUnit 5.

Cover enrollment, prerequisites, duplicate requests, waitlist ordering, FIFO promotion, skip-and-retain behavior, learner eligibility changes, repeated drops, and invalid requests.

Add concurrency tests using `ExecutorService`, `CountDownLatch`, and `Future` to verify capacity enforcement, duplicate enrollment protection, and promotion correctness under concurrent operations.

### Prompt 12 — Final Code Review and Verification

Perform a final technical review of the Course Waitlist implementation against the original requirements.

Verify Java 21 compatibility, separation of responsibilities, collection ordering, promotion correctness, prerequisite revalidation, lock boundaries, defensive read views, and state invariants.

Run the project tests and build. Identify any missing acceptance criteria, unnecessary abstractions, concurrency issues, or deviations from the design specification.

Do not add persistence, a database, frontend, or a configurable policy engine.