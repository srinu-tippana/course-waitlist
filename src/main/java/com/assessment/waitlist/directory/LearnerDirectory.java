package com.assessment.waitlist.directory;

import java.util.Set;

/**
 * Source of learner records. The service reads eligibility from here on every check,
 * so a change to a learner's completed courses is seen at the next enroll or promotion.
 */
public interface LearnerDirectory {

    /** Returns true when the learner is known. */
    boolean exists(String learnerId);

    /** Returns the courses the learner has completed; empty when the learner is unknown. */
    Set<String> completedCourses(String learnerId);
}
