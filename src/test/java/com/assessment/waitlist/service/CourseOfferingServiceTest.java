package com.assessment.waitlist.service;

import com.assessment.waitlist.directory.InMemoryLearnerDirectory;
import com.assessment.waitlist.model.CourseOffering;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourseOfferingServiceTest {

    private static final String PREREQ = "MATH101";

    private InMemoryLearnerDirectory directory;

    @BeforeEach
    void setUp() {
        directory = new InMemoryLearnerDirectory();
    }

    // ---------- available capacity ----------

    @Test
    void enroll_withFreeSeatAndPrerequisiteMet_enrollsLearner() {
        CourseOfferingService service = serviceWithPrerequisite(2);
        eligible("alice");

        EnrollResult result = service.enroll("alice");

        assertEquals(EnrollStatus.ENROLLED, result.status());
        assertEquals(List.of("alice"), service.roster());
        assertEquals(List.of(), service.waitlist());
        assertEquals(1, service.seatsAvailable());
    }

    @Test
    void enroll_whenOfferingHasNoPrerequisites_enrollsAnyKnownLearner() {
        CourseOfferingService service = serviceWithoutPrerequisite(1);
        directory.putLearner("alice");

        assertEquals(EnrollStatus.ENROLLED, service.enroll("alice").status());
        assertEquals(List.of("alice"), service.roster());
    }

    @Test
    void enroll_trimsSurroundingWhitespaceFromLearnerId() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");

        assertEquals(EnrollStatus.ENROLLED, service.enroll("  alice  ").status());
        assertEquals(List.of("alice"), service.roster());
    }

    // ---------- full capacity ----------

    @Test
    void enroll_whenFull_putsEligibleLearnerOnWaitlist() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob");
        service.enroll("alice");

        EnrollResult result = service.enroll("bob");

        assertEquals(EnrollStatus.WAITLISTED, result.status());
        assertEquals(List.of("alice"), service.roster());
        assertEquals(List.of("bob"), service.waitlist());
        assertEquals(0, service.seatsAvailable());
    }

    @Test
    void enroll_whenFull_keepsWaitlistInArrivalOrder() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol", "dave");
        service.enroll("alice");

        service.enroll("bob");
        service.enroll("carol");
        service.enroll("dave");

        assertEquals(List.of("bob", "carol", "dave"), service.waitlist());
    }

    // ---------- duplicate requests ----------

    @Test
    void enroll_whenAlreadyEnrolled_returnsAlreadyEnrolledAndAddsNothing() {
        CourseOfferingService service = serviceWithPrerequisite(2);
        eligible("alice");
        service.enroll("alice");

        EnrollResult result = service.enroll("alice");

        assertEquals(EnrollStatus.ALREADY_ENROLLED, result.status());
        assertEquals(List.of("alice"), service.roster());
        assertEquals(List.of(), service.waitlist());
        assertEquals(1, service.seatsAvailable());
    }

    @Test
    void enroll_whenAlreadyWaitlisted_returnsAlreadyWaitlistedAndKeepsPosition() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");

        EnrollResult result = service.enroll("bob");

        assertEquals(EnrollStatus.ALREADY_WAITLISTED, result.status());
        assertEquals(List.of("bob", "carol"), service.waitlist());
        assertEquals(List.of("alice"), service.roster());
    }

    // ---------- prerequisite failure ----------

    @Test
    void enroll_whenPrerequisiteNotMetAndSeatFree_rejectsLearner() {
        CourseOfferingService service = serviceWithPrerequisite(2);
        ineligible("ivan");

        EnrollResult result = service.enroll("ivan");

        assertEquals(EnrollStatus.PREREQUISITE_NOT_MET, result.status());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of(), service.waitlist());
        assertEquals(2, service.seatsAvailable());
    }

    @Test
    void enroll_whenPrerequisiteNotMetAndFull_doesNotWaitlistLearner() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");
        ineligible("ivan");
        service.enroll("alice");

        EnrollResult result = service.enroll("ivan");

        assertEquals(EnrollStatus.PREREQUISITE_NOT_MET, result.status());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void enroll_whenOnlySomeRequiredCoursesCompleted_rejectsLearner() {
        CourseOfferingService service = new CourseOfferingService(
                new CourseOffering("CS201", 1, Set.of("MATH101", "CS101")), directory);
        directory.putLearner("ivan", "MATH101");

        assertEquals(EnrollStatus.PREREQUISITE_NOT_MET, service.enroll("ivan").status());
        assertEquals(List.of(), service.roster());
    }

    // ---------- invalid enroll requests ----------

    @Test
    void enroll_withNullLearnerId_returnsInvalidRequest() {
        CourseOfferingService service = serviceWithPrerequisite(1);

        assertEquals(EnrollStatus.INVALID_REQUEST, service.enroll(null).status());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void enroll_withBlankLearnerId_returnsInvalidRequest() {
        CourseOfferingService service = serviceWithPrerequisite(1);

        assertEquals(EnrollStatus.INVALID_REQUEST, service.enroll("   ").status());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void enroll_withUnknownLearner_returnsUnknownLearner() {
        CourseOfferingService service = serviceWithPrerequisite(1);

        assertEquals(EnrollStatus.UNKNOWN_LEARNER, service.enroll("ghost").status());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    // ---------- drop and FIFO promotion ----------

    @Test
    void drop_whenNobodyIsWaiting_opensSeat() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");
        service.enroll("alice");

        DropResult result = service.drop("alice");

        assertEquals(DropStatus.DROPPED, result.status());
        assertEquals(List.of(), result.promotedLearners());
        assertEquals(List.of(), service.roster());
        assertEquals(1, service.seatsAvailable());
    }

    @Test
    void drop_promotesEarliestWaitlistedLearner() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");

        DropResult result = service.drop("alice");

        assertEquals(DropStatus.DROPPED, result.status());
        assertEquals(List.of("bob"), result.promotedLearners());
        assertEquals(List.of("bob"), service.roster());
        assertEquals(List.of("carol"), service.waitlist());
    }

    @Test
    void drop_repeatedDropsPromoteInFifoOrder() {
        CourseOfferingService service = serviceWithPrerequisite(2);
        eligible("alice", "bob", "carol", "dave", "erin");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        service.enroll("dave");
        service.enroll("erin");

        assertEquals(List.of("carol"), service.drop("alice").promotedLearners());
        assertEquals(List.of("dave"), service.drop("bob").promotedLearners());
        assertEquals(List.of("erin"), service.drop("carol").promotedLearners());

        assertEquals(List.of("dave", "erin"), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void drop_thenEnrollAgain_joinsEndOfWaitlist() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        service.drop("alice");

        EnrollResult result = service.enroll("alice");

        assertEquals(EnrollStatus.WAITLISTED, result.status());
        assertEquals(List.of("bob"), service.roster());
        assertEquals(List.of("carol", "alice"), service.waitlist());
    }

    // ---------- skip-and-retain policy ----------

    @Test
    void drop_skipsIneligibleLearnerAtFront_andKeepsTheirPosition() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol", "dave");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        service.enroll("dave");
        ineligible("bob"); // bob loses the prerequisite while waiting

        DropResult result = service.drop("alice");

        assertEquals(List.of("carol"), result.promotedLearners());
        assertEquals(List.of("carol"), service.roster());
        assertEquals(List.of("bob", "dave"), service.waitlist());
    }

    @Test
    void drop_whenEveryWaitlistedLearnerIsIneligible_leavesSeatOpenAndWaitlistUntouched() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        ineligible("bob");
        ineligible("carol");

        DropResult result = service.drop("alice");

        assertEquals(DropStatus.DROPPED, result.status());
        assertEquals(List.of(), result.promotedLearners());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of("bob", "carol"), service.waitlist());
        assertEquals(1, service.seatsAvailable());
    }

    @Test
    void enroll_newEligibleLearnerTakesOpenSeatPastRetainedIneligibleLearner() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        ineligible("bob");
        service.drop("alice"); // seat stays open, bob is retained

        EnrollResult result = service.enroll("carol");

        assertEquals(EnrollStatus.ENROLLED, result.status());
        assertEquals(List.of("carol"), service.roster());
        assertEquals(List.of("bob"), service.waitlist());
    }

    @Test
    void enroll_retainedLearnerWhoRegainsEligibilityIsSeatedBeforeNewcomer() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        ineligible("bob");
        service.drop("alice"); // seat stays open, bob is retained
        eligible("bob");       // bob regains the prerequisite

        EnrollResult result = service.enroll("carol");

        assertEquals(EnrollStatus.WAITLISTED, result.status());
        assertEquals(List.of("bob"), service.roster());
        assertEquals(List.of("carol"), service.waitlist());
    }

    @Test
    void enroll_retainedLearnerWhoRegainsEligibilityAndAsksAgain_isEnrolled() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob");
        service.enroll("alice");
        service.enroll("bob");
        ineligible("bob");
        service.drop("alice");
        eligible("bob");

        EnrollResult result = service.enroll("bob");

        assertEquals(EnrollStatus.ENROLLED, result.status());
        assertEquals(List.of("bob"), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void enroll_retainedIneligibleLearnerAsksAgain_staysOnWaitlist() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob");
        service.enroll("alice");
        service.enroll("bob");
        ineligible("bob");
        service.drop("alice");

        EnrollResult result = service.enroll("bob");

        assertEquals(EnrollStatus.ALREADY_WAITLISTED, result.status());
        assertEquals(List.of(), service.roster());
        assertEquals(List.of("bob"), service.waitlist());
    }

    @Test
    void drop_whenTwoSeatsOpenAndTwoRetainedLearnersRegainEligibility_promotesBothInOrder() {
        CourseOfferingService service = serviceWithPrerequisite(2);
        eligible("alice", "bob", "carol", "dave");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        service.enroll("dave");
        ineligible("carol");
        ineligible("dave");
        service.drop("alice"); // one seat open, carol and dave retained
        eligible("carol");
        eligible("dave");

        DropResult result = service.drop("bob");

        assertEquals(List.of("carol", "dave"), result.promotedLearners());
        assertEquals(List.of("carol", "dave"), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    // ---------- invalid and repeated drops ----------

    @Test
    void drop_waitlistedLearner_removesThemWithoutPromotingAnyone() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");

        DropResult result = service.drop("bob");

        assertEquals(DropStatus.REMOVED_FROM_WAITLIST, result.status());
        assertEquals(List.of(), result.promotedLearners());
        assertEquals(List.of("alice"), service.roster());
        assertEquals(List.of("carol"), service.waitlist());
    }

    @Test
    void drop_repeatedForSameLearner_returnsNotEnrolledAndPromotesOnlyOnce() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob", "carol");
        service.enroll("alice");
        service.enroll("bob");
        service.enroll("carol");
        service.drop("alice");

        DropResult second = service.drop("alice");

        assertEquals(DropStatus.NOT_ENROLLED, second.status());
        assertEquals(List.of(), second.promotedLearners());
        assertEquals(List.of("bob"), service.roster());
        assertEquals(List.of("carol"), service.waitlist());
        assertEquals(0, service.seatsAvailable());
    }

    @Test
    void drop_learnerWhoNeverEnrolled_returnsNotEnrolled() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice", "bob");
        service.enroll("alice");

        DropResult result = service.drop("bob");

        assertEquals(DropStatus.NOT_ENROLLED, result.status());
        assertEquals(List.of("alice"), service.roster());
    }

    @Test
    void drop_withNullLearnerId_returnsInvalidRequest() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");
        service.enroll("alice");

        assertEquals(DropStatus.INVALID_REQUEST, service.drop(null).status());
        assertEquals(List.of("alice"), service.roster());
    }

    @Test
    void drop_withBlankLearnerId_returnsInvalidRequest() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");
        service.enroll("alice");

        assertEquals(DropStatus.INVALID_REQUEST, service.drop("  ").status());
        assertEquals(List.of("alice"), service.roster());
    }

    @Test
    void drop_withUnknownLearner_returnsUnknownLearner() {
        CourseOfferingService service = serviceWithPrerequisite(1);
        eligible("alice");
        service.enroll("alice");

        assertEquals(DropStatus.UNKNOWN_LEARNER, service.drop("ghost").status());
        assertEquals(List.of("alice"), service.roster());
    }

    // ---------- concurrency ----------

    @Test
    void enroll_concurrentRequestsFromDistinctLearners_neverExceedCapacity() throws Exception {
        int capacity = 5;
        int learners = 40;
        CourseOfferingService service = serviceWithPrerequisite(capacity);
        List<Callable<EnrollStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < learners; i++) {
            String id = "learner-" + i;
            eligible(id);
            tasks.add(() -> service.enroll(id).status());
        }

        List<EnrollStatus> statuses = runAtOnce(tasks);

        assertEquals(capacity, count(statuses, EnrollStatus.ENROLLED));
        assertEquals(learners - capacity, count(statuses, EnrollStatus.WAITLISTED));
        assertEquals(capacity, service.roster().size());
        assertEquals(learners - capacity, service.waitlist().size());
        assertRosterAndWaitlistAreDisjointAndUnique(service, learners);
    }

    @Test
    void enroll_concurrentDuplicateRequestsForOneLearner_createOneRecord() throws Exception {
        CourseOfferingService service = serviceWithPrerequisite(3);
        eligible("alice");
        List<Callable<EnrollStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> service.enroll("alice").status());
        }

        List<EnrollStatus> statuses = runAtOnce(tasks);

        assertEquals(1, count(statuses, EnrollStatus.ENROLLED));
        assertEquals(19, count(statuses, EnrollStatus.ALREADY_ENROLLED));
        assertEquals(List.of("alice"), service.roster());
        assertEquals(List.of(), service.waitlist());
    }

    @Test
    void drop_concurrentDropsOfAFullRoster_promoteEachWaitlistedLearnerOnce() throws Exception {
        int capacity = 10;
        CourseOfferingService service = serviceWithPrerequisite(capacity);
        List<Callable<DropStatus>> drops = new ArrayList<>();
        for (int i = 0; i < capacity; i++) {
            String id = "seated-" + i;
            eligible(id);
            service.enroll(id);
            drops.add(() -> service.drop(id).status());
        }
        for (int i = 0; i < capacity; i++) {
            String id = "waiting-" + i;
            eligible(id);
            service.enroll(id);
        }

        List<DropStatus> statuses = runAtOnce(drops);

        assertEquals(capacity, statuses.stream().filter(s -> s == DropStatus.DROPPED).count());
        assertEquals(capacity, service.roster().size());
        assertEquals(List.of(), service.waitlist());
        assertTrue(service.roster().stream().allMatch(id -> id.startsWith("waiting-")));
        assertEquals(capacity, new HashSet<>(service.roster()).size());
    }

    // ---------- helpers ----------

    private CourseOfferingService serviceWithPrerequisite(int capacity) {
        return new CourseOfferingService(new CourseOffering("CS201", capacity, Set.of(PREREQ)), directory);
    }

    private CourseOfferingService serviceWithoutPrerequisite(int capacity) {
        return new CourseOfferingService(new CourseOffering("CS201", capacity, Set.of()), directory);
    }

    /** Adds the learners, or updates them, so that they hold the prerequisite. */
    private void eligible(String... learnerIds) {
        for (String id : learnerIds) {
            directory.putLearner(id, PREREQ);
        }
    }

    /** Adds the learner, or updates them, so that they do not hold the prerequisite. */
    private void ineligible(String learnerId) {
        directory.putLearner(learnerId);
    }

    /** Runs every task on its own thread, released together, and returns their results. */
    private static <T> List<T> runAtOnce(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static long count(List<EnrollStatus> statuses, EnrollStatus wanted) {
        return statuses.stream().filter(s -> s == wanted).count();
    }

    private static void assertRosterAndWaitlistAreDisjointAndUnique(CourseOfferingService service, int expectedTotal) {
        Set<String> everyone = new HashSet<>(service.roster());
        everyone.addAll(service.waitlist());
        assertEquals(expectedTotal, everyone.size());
        assertEquals(expectedTotal, service.roster().size() + service.waitlist().size());
    }
}
