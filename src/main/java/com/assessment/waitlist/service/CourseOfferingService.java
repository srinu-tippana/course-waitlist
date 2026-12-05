package com.assessment.waitlist.service;

import com.assessment.waitlist.directory.LearnerDirectory;
import com.assessment.waitlist.model.CourseOffering;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Enrollment, drop and waitlist promotion for one course offering.
 *
 * <p>Policy, applied in one place ({@link #fillOpenSeats()}):
 * <ul>
 *   <li>A learner is eligible when they have completed every required course.</li>
 *   <li>Eligibility is checked on the enroll request and again at promotion time.</li>
 *   <li>An ineligible learner who asks to enroll is rejected and is not waitlisted.</li>
 *   <li>Waitlisted learners have priority over new requests: open seats are offered to the
 *       waitlist before a new request is considered.</li>
 * </ul>
 *
 * <p>Every operation runs under one lock, so each is atomic and the invariants hold whenever the
 * lock is released: the roster never exceeds capacity, no learner is in both the roster and the
 * waitlist, and a free seat means no eligible learner is waiting.
 */
public final class CourseOfferingService {

    private final CourseOffering offering;
    private final LearnerDirectory directory;
    /** Fair: requests waiting for the lock are served in the order they arrived at it. */
    private final ReentrantLock lock = new ReentrantLock(true);

    public CourseOfferingService(CourseOffering offering, LearnerDirectory directory) {
        this.offering = Objects.requireNonNull(offering, "offering");
        this.directory = Objects.requireNonNull(directory, "directory");
    }

    /**
     * Enrolls the learner, or waitlists them when the course is full.
     * Repeating the request never creates a second record.
     */
    public EnrollResult enroll(String learnerId) {
        if (learnerId == null || learnerId.isBlank()) {
            return new EnrollResult(EnrollStatus.INVALID_REQUEST, "Learner id must not be blank.");
        }
        String id = learnerId.trim();
        if (!directory.exists(id)) {
            return new EnrollResult(EnrollStatus.UNKNOWN_LEARNER, "Unknown learner: " + id + ".");
        }

        lock.lock();
        try {
            boolean wasWaitlisted = offering.isWaitlisted(id);
            fillOpenSeats();

            if (offering.isEnrolled(id)) {
                if (wasWaitlisted) {
                    return new EnrollResult(EnrollStatus.ENROLLED,
                            id + " was promoted from the waitlist and is now enrolled.");
                }
                return new EnrollResult(EnrollStatus.ALREADY_ENROLLED, id + " is already enrolled.");
            }
            if (offering.isWaitlisted(id)) {
                return new EnrollResult(EnrollStatus.ALREADY_WAITLISTED,
                        id + " is already on the waitlist at position " + waitlistPosition(id) + ".");
            }
            if (!isEligible(id)) {
                return new EnrollResult(EnrollStatus.PREREQUISITE_NOT_MET,
                        id + " has not completed the required courses " + offering.requiredCourses() + ".");
            }
            if (offering.hasFreeSeat()) {
                offering.addToRoster(id);
                return new EnrollResult(EnrollStatus.ENROLLED, id + " is enrolled.");
            }
            offering.addToWaitlist(id);
            return new EnrollResult(EnrollStatus.WAITLISTED,
                    "The course is full; " + id + " joined the waitlist at position " + waitlistPosition(id) + ".");
        } finally {
            lock.unlock();
        }
    }

    /**
     * Drops the learner. Dropping a seat promotes the earliest eligible waitlisted learner;
     * leaving the waitlist promotes nobody. Repeating the request changes nothing.
     */
    public DropResult drop(String learnerId) {
        if (learnerId == null || learnerId.isBlank()) {
            return new DropResult(DropStatus.INVALID_REQUEST, "Learner id must not be blank.", List.of());
        }
        String id = learnerId.trim();
        if (!directory.exists(id)) {
            return new DropResult(DropStatus.UNKNOWN_LEARNER, "Unknown learner: " + id + ".", List.of());
        }

        lock.lock();
        try {
            if (offering.removeFromRoster(id)) {
                List<String> promoted = fillOpenSeats();
                String message = promoted.isEmpty()
                        ? id + " dropped; no eligible learner was waiting."
                        : id + " dropped; promoted from the waitlist: " + promoted + ".";
                return new DropResult(DropStatus.DROPPED, message, promoted);
            }
            if (offering.removeFromWaitlist(id)) {
                return new DropResult(DropStatus.REMOVED_FROM_WAITLIST,
                        id + " was removed from the waitlist.", List.of());
            }
            return new DropResult(DropStatus.NOT_ENROLLED,
                    id + " is neither enrolled nor waitlisted.", List.of());
        } finally {
            lock.unlock();
        }
    }

    /** Enrolled learners in enrollment order. */
    public List<String> roster() {
        lock.lock();
        try {
            return offering.roster();
        } finally {
            lock.unlock();
        }
    }

    /** Waitlisted learners, earliest first. */
    public List<String> waitlist() {
        lock.lock();
        try {
            return offering.waitlist();
        } finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return offering.capacity();
    }

    public int seatsAvailable() {
        lock.lock();
        try {
            return offering.seatsAvailable();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Offers each open seat to the waitlist, earliest first. Ineligible learners are passed over
     * and stay where they are. Must be called with the lock held.
     *
     * @return the learners promoted, in promotion order
     */
    private List<String> fillOpenSeats() {
        List<String> promoted = new ArrayList<>();
        for (String waiting : offering.waitlist()) {
            if (!offering.hasFreeSeat()) {
                break;
            }
            if (isEligible(waiting)) {
                offering.promote(waiting);
                promoted.add(waiting);
            }
        }
        return promoted;
    }

    private boolean isEligible(String learnerId) {
        return directory.exists(learnerId)
                && directory.completedCourses(learnerId).containsAll(offering.requiredCourses());
    }

    private int waitlistPosition(String learnerId) {
        return offering.waitlist().indexOf(learnerId) + 1;
    }
}
