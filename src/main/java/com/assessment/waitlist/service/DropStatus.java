package com.assessment.waitlist.service;

/** Outcome of a drop request. */
public enum DropStatus {
    /** The learner gave up their seat. */
    DROPPED,
    /** The learner left the waitlist; no seat was opened. */
    REMOVED_FROM_WAITLIST,
    /** The learner was neither enrolled nor waitlisted; nothing changed. */
    NOT_ENROLLED,
    /** No learner with this id exists. */
    UNKNOWN_LEARNER,
    /** The learner id was null or blank. */
    INVALID_REQUEST
}
