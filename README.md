# Course Waitlist

Enrollment, drop and FIFO waitlist promotion for one course offering. No starter project was
supplied, so this is the fallback the brief allows: a small Java service with an in-memory store
and a thin command-line front end.

| Document | Contents |
|---|---|
| [docs/DESIGN.md](docs/DESIGN.md) | Service boundary, API, invariants, promotion rule, concurrency, assumptions and tradeoffs |
| [docs/AI_USE_RECORD.md](docs/AI_USE_RECORD.md) | Prompts, AI responses, accept/edit/reject decisions, verification evidence |
| [docs/LIMITATIONS.md](docs/LIMITATIONS.md) | Limitations and follow-up risks |

## Requirements

- JDK 21 or later
- Maven 3.9 or later

There are no runtime dependencies. JUnit 5 is the only test dependency.

## Run the tests

```
mvn clean test
```

Expected: `Tests run: 46, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

To run one test class or one test:

```
mvn test -Dtest=CourseOfferingServiceTest
mvn test -Dtest=CourseOfferingServiceTest#drop_skipsIneligibleLearnerAtFront_andKeepsTheirPosition
```

## Run the command-line prototype

```
mvn clean package
java -jar target/course-waitlist.jar 1 MATH101
```

The arguments are the capacity (default 2) followed by any required courses (default none).

Five sample learners are added at startup so the prototype can be tried straight away: `alice`,
`bob`, `carol` and `dave` have completed every required course, and `ivan` has completed none.
This is demonstration data in the command-line front end only; the service and its tests do not
depend on it.

| Command | Effect |
|---|---|
| `learner <id> [completedCourse ...]` | Add a learner, or replace their completed courses |
| `enroll <id>` | Enroll, or join the waitlist when the course is full |
| `drop <id>` | Give up a seat, or leave the waitlist |
| `status` | Show the roster and the waitlist |
| `together <id> <id> [id ...]` | Enroll several learners at the same moment, each on its own thread |
| `quit` | Exit |

Example session with capacity 1 and prerequisite `MATH101`:

```
enroll alice        -> ENROLLED
enroll bob          -> WAITLISTED at position 1
enroll carol        -> WAITLISTED at position 2
learner bob         -> bob loses the prerequisite while waiting
drop alice          -> DROPPED; promoted from the waitlist: [carol]
status              -> Enrolled (1/1): [carol]   Waitlist: [bob]
```

Bob was skipped because he was ineligible when the seat opened, and he kept his place in the
queue. That is the documented policy; see the design document.

### Seeing concurrent requests

Typed commands arrive one at a time, so `together` is the way to send simultaneous requests to
the running offering. With capacity 2 and prerequisite `MATH101`:

```
together alice bob carol dave ivan
5 enroll requests sent at the same moment:
  ENROLLED: alice is enrolled.
  WAITLISTED: The course is full; bob joined the waitlist at position 1.
  ENROLLED: carol is enrolled.
  WAITLISTED: The course is full; dave joined the waitlist at position 2.
  PREREQUISITE_NOT_MET: ivan has not completed the required courses [MATH101].
Enrolled (2/2): [alice, carol]
Waitlist: [bob, dave]
```

Which learners win the seats differs from run to run, because the threads race for the service
lock. What never changes is that exactly two are enrolled, the rest are waitlisted once each, and
ivan is rejected.

## Project layout

```
src/main/java/com/assessment/waitlist/
  cli/        WaitlistCli                      parses commands, prints results
  service/    CourseOfferingService            all rules, the lock, promotion
              EnrollResult, DropResult, EnrollStatus, DropStatus
  model/      CourseOffering                   capacity, prerequisites, roster, waitlist
  directory/  LearnerDirectory                 learner records (interface + in-memory)
src/test/java/com/assessment/waitlist/
  service/    CourseOfferingServiceTest        33 tests, including 3 concurrency tests
  model/      CourseOfferingTest               5 tests
  cli/        WaitlistCliTest                  8 tests
```
