package com.assessment.waitlist.model;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * State of one course offering: capacity, required prerequisites, the roster and the waitlist.
 *
 * <p>Both collections are insertion-ordered sets, which gives FIFO order and rejects duplicates.
 * This class is not thread-safe and holds no rules beyond its own bounds; the service guards it
 * with a lock and decides who may enter.
 */
public final class CourseOffering {

    private final String offeringId;
    private final int capacity;
    private final Set<String> requiredCourses;
    private final LinkedHashSet<String> roster = new LinkedHashSet<>();
    private final LinkedHashSet<String> waitlist = new LinkedHashSet<>();

    public CourseOffering(String offeringId, int capacity, Set<String> requiredCourses) {
        if (offeringId == null || offeringId.isBlank()) {
            throw new IllegalArgumentException("offeringId must not be blank");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (requiredCourses == null) {
            throw new IllegalArgumentException("requiredCourses must not be null");
        }
        this.offeringId = offeringId;
        this.capacity = capacity;
        this.requiredCourses = Set.copyOf(requiredCourses);
    }

    public String offeringId() {
        return offeringId;
    }

    public int capacity() {
        return capacity;
    }

    public Set<String> requiredCourses() {
        return requiredCourses;
    }

    public boolean hasFreeSeat() {
        return roster.size() < capacity;
    }

    public int seatsAvailable() {
        return capacity - roster.size();
    }

    public boolean isEnrolled(String learnerId) {
        return roster.contains(learnerId);
    }

    public boolean isWaitlisted(String learnerId) {
        return waitlist.contains(learnerId);
    }

    /** Seats the learner. Fails rather than exceed capacity or seat someone twice. */
    public void addToRoster(String learnerId) {
        if (!hasFreeSeat()) {
            throw new IllegalStateException("no free seat in offering " + offeringId);
        }
        if (waitlist.contains(learnerId)) {
            throw new IllegalStateException(learnerId + " is on the waitlist; promote instead");
        }
        roster.add(learnerId);
    }

    /** Appends the learner to the end of the waitlist. */
    public void addToWaitlist(String learnerId) {
        if (roster.contains(learnerId)) {
            throw new IllegalStateException(learnerId + " is already enrolled");
        }
        waitlist.add(learnerId);
    }

    /** Moves a waitlisted learner onto the roster. */
    public void promote(String learnerId) {
        if (!hasFreeSeat()) {
            throw new IllegalStateException("no free seat in offering " + offeringId);
        }
        if (!waitlist.remove(learnerId)) {
            throw new IllegalStateException(learnerId + " is not on the waitlist");
        }
        roster.add(learnerId);
    }

    public boolean removeFromRoster(String learnerId) {
        return roster.remove(learnerId);
    }

    public boolean removeFromWaitlist(String learnerId) {
        return waitlist.remove(learnerId);
    }

    /** Copy of the roster in enrollment order. */
    public List<String> roster() {
        return List.copyOf(roster);
    }

    /** Copy of the waitlist, earliest first. */
    public List<String> waitlist() {
        return List.copyOf(waitlist);
    }
}
