package com.assessment.waitlist.directory;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Learner records held in memory. Safe to read and update from several threads. */
public final class InMemoryLearnerDirectory implements LearnerDirectory {

    private final Map<String, Set<String>> completedByLearner = new ConcurrentHashMap<>();

    /** Adds the learner, or replaces their completed courses when they already exist. */
    public void putLearner(String learnerId, String... completedCourses) {
        Objects.requireNonNull(learnerId, "learnerId");
        completedByLearner.put(learnerId, Set.of(completedCourses));
    }

    @Override
    public boolean exists(String learnerId) {
        return learnerId != null && completedByLearner.containsKey(learnerId);
    }

    @Override
    public Set<String> completedCourses(String learnerId) {
        if (learnerId == null) {
            return Set.of();
        }
        return completedByLearner.getOrDefault(learnerId, Set.of());
    }
}
