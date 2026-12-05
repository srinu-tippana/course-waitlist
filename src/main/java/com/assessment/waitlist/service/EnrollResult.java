package com.assessment.waitlist.service;

/**
 * Result of an enroll request.
 *
 * @param status  what happened
 * @param message a sentence a caller can show to a person
 */
public record EnrollResult(EnrollStatus status, String message) {
}
