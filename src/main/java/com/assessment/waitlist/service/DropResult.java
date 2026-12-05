package com.assessment.waitlist.service;

import java.util.List;

/**
 * Result of a drop request.
 *
 * @param status           what happened
 * @param message          a sentence a caller can show to a person
 * @param promotedLearners learners moved from the waitlist into the seats this drop left open,
 *                         in promotion order; empty when nobody was promoted
 */
public record DropResult(DropStatus status, String message, List<String> promotedLearners) {

    public DropResult {
        promotedLearners = List.copyOf(promotedLearners);
    }
}
