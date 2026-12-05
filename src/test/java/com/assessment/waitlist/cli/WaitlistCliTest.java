package com.assessment.waitlist.cli;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaitlistCliTest {

    @Test
    void run_enrollDropAndStatusCommands_printServiceResults() throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of("MATH101"),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));
        String script = String.join("\n",
                "learner alice MATH101",
                "learner bob MATH101",
                "enroll alice",
                "enroll bob",
                "drop alice",
                "status",
                "quit",
                "enroll ignored-after-quit");

        cli.run(new BufferedReader(new StringReader(script)));

        String output = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("ENROLLED: alice is enrolled."), output);
        assertTrue(output.contains("WAITLISTED:"), output);
        assertTrue(output.contains("DROPPED:"), output);
        assertTrue(output.contains("Enrolled (1/1): [bob]"), output);
        assertTrue(output.contains("Waitlist: []"), output);
        assertFalse(output.contains("ignored-after-quit"), output);
    }

    @Test
    void handle_enrollWithoutLearnerId_printsInvalidRequest() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.handle("enroll");

        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("INVALID_REQUEST"));
    }

    @Test
    void handle_lineStartingWithByteOrderMark_isParsedAsTheCommand() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.handle("\uFEFFlearner alice");

        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("Learner alice saved"));
    }

    @Test
    void addSampleLearners_addsEligibleLearnersAndOneIneligibleLearner() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of("MATH101"),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.addSampleLearners(Set.of("MATH101"));
        cli.handle("enroll alice");
        cli.handle("enroll bob");
        cli.handle("enroll ivan");

        String output = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("ENROLLED: alice is enrolled."), output);
        assertTrue(output.contains("WAITLISTED:"), output);
        assertTrue(output.contains("PREREQUISITE_NOT_MET: ivan"), output);
    }

    @Test
    void handle_together_enrollsOnlyUpToCapacityAndWaitlistsTheRest() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        cli.addSampleLearners(Set.of());

        cli.handle("together alice bob carol dave");

        String output = buffer.toString(StandardCharsets.UTF_8);
        assertEquals(1, occurrences(output, "  ENROLLED: "), output);
        assertEquals(3, occurrences(output, "  WAITLISTED: "), output);
        assertTrue(output.contains("Enrolled (1/1): ["), output);
    }

    @Test
    void handle_togetherWithSameLearnerTwice_createsOneRecord() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(2, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        cli.addSampleLearners(Set.of());

        cli.handle("together alice alice alice");

        String output = buffer.toString(StandardCharsets.UTF_8);
        assertEquals(1, occurrences(output, "  ENROLLED: "), output);
        assertEquals(2, occurrences(output, "  ALREADY_ENROLLED: "), output);
        assertTrue(output.contains("Enrolled (1/2): [alice]"), output);
    }

    @Test
    void handle_togetherWithFewerThanTwoLearners_printsUsage() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(2, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.handle("together alice");

        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("Usage: together"));
    }

    @Test
    void handle_unknownCommand_printsHintAndKeepsSessionOpen() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        WaitlistCli cli = new WaitlistCli(1, Set.of(), new PrintStream(buffer, true, StandardCharsets.UTF_8));

        boolean keepGoing = cli.handle("dance");

        assertTrue(keepGoing);
        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("Unknown command"));
    }

    private static int occurrences(String text, String wanted) {
        int count = 0;
        for (int at = text.indexOf(wanted); at >= 0; at = text.indexOf(wanted, at + wanted.length())) {
            count++;
        }
        return count;
    }
}
