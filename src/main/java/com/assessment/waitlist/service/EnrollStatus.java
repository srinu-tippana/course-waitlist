package com.assessment.waitlist.service;

/** Outcome of an enroll request. */
public enum EnrollStatus {
    /** The learner now holds a seat. */
    ENROLLED,
    /** The course is full; the learner joined the end of the waitlist. */
    WAITLISTED,
    /** The learner already held a seat; nothing changed. */
    ALREADY_ENROLLED,
    /** The learner was already waiting and keeps their position; nothing changed. */
    ALREADY_WAITLISTED,
    /** The learner has not completed the required courses; not enrolled, not waitlisted. */
    PREREQUISITE_NOT_MET,
    /** No learner with this id exists. */
    UNKNOWN_LEARNER,
    /** The learner id was null or blank. */
    INVALID_REQUEST
}
