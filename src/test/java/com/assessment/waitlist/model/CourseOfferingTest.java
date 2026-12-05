package com.assessment.waitlist.model;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CourseOfferingTest {

    @Test
    void constructor_withCapacityBelowOne_throws() {
        assertThrows(IllegalArgumentException.class, () -> new CourseOffering("CS201", 0, Set.of()));
    }

    @Test
    void constructor_withBlankOfferingId_throws() {
        assertThrows(IllegalArgumentException.class, () -> new CourseOffering(" ", 1, Set.of()));
    }

    @Test
    void constructor_withNullRequiredCourses_throws() {
        assertThrows(IllegalArgumentException.class, () -> new CourseOffering("CS201", 1, null));
    }

    @Test
    void addToRoster_whenFull_throwsAndLeavesRosterUnchanged() {
        CourseOffering offering = new CourseOffering("CS201", 1, Set.of());
        offering.addToRoster("alice");

        assertThrows(IllegalStateException.class, () -> offering.addToRoster("bob"));
        assertEquals(1, offering.roster().size());
    }

    @Test
    void promote_learnerWhoIsNotWaitlisted_throws() {
        CourseOffering offering = new CourseOffering("CS201", 1, Set.of());

        assertThrows(IllegalStateException.class, () -> offering.promote("alice"));
        assertEquals(0, offering.roster().size());
    }
}
