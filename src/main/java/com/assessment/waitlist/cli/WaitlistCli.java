package com.assessment.waitlist.cli;

import com.assessment.waitlist.directory.InMemoryLearnerDirectory;
import com.assessment.waitlist.model.CourseOffering;
import com.assessment.waitlist.service.CourseOfferingService;
import com.assessment.waitlist.service.DropResult;
import com.assessment.waitlist.service.EnrollResult;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Command-line front end for one course offering. Holds no rules: it parses a line, calls the
 * service and prints the result.
 *
 * <p>Usage: {@code java -jar course-waitlist.jar [capacity] [requiredCourse ...]}
 */
public final class WaitlistCli {

    private static final int DEFAULT_CAPACITY = 2;

    private final InMemoryLearnerDirectory directory;
    private final CourseOfferingService service;
    private final PrintStream out;

    WaitlistCli(int capacity, Set<String> requiredCourses, PrintStream out) {
        this.directory = new InMemoryLearnerDirectory();
        this.service = new CourseOfferingService(
                new CourseOffering("OFFERING-1", capacity, requiredCourses), directory);
        this.out = out;
    }

    public static void main(String[] args) throws IOException {
        int capacity = DEFAULT_CAPACITY;
        if (args.length > 0) {
            try {
                capacity = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Capacity must be a whole number, got: " + args[0]);
                System.exit(2);
            }
            if (capacity < 1) {
                System.err.println("Capacity must be at least 1.");
                System.exit(2);
            }
        }
        Set<String> required = new LinkedHashSet<>(Arrays.asList(args).subList(Math.min(1, args.length), args.length));

        WaitlistCli cli = new WaitlistCli(capacity, required, System.out);
        System.out.println("Course offering with capacity " + capacity + ", required courses " + required + ".");
        cli.addSampleLearners(required);
        System.out.println("Type 'help' for commands.");
        cli.run(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)));
    }

    void run(BufferedReader in) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (!handle(line)) {
                return;
            }
        }
    }

    /** Handles one command line. Returns false when the session should end. */
    boolean handle(String line) {
        // Windows PowerShell puts a byte-order mark in front of piped input; drop it.
        String[] parts = line.replace("\uFEFF", "").trim().split("\\s+");
        String command = parts[0].toLowerCase();
        switch (command) {
            case "" -> {
                // blank line: nothing to do
            }
            case "learner" -> {
                if (parts.length < 2) {
                    out.println("Usage: learner <id> [completedCourse ...]");
                } else {
                    directory.putLearner(parts[1], Arrays.copyOfRange(parts, 2, parts.length));
                    out.println("Learner " + parts[1] + " saved with completed courses "
                            + directory.completedCourses(parts[1]) + ".");
                }
            }
            case "enroll" -> {
                EnrollResult result = service.enroll(parts.length > 1 ? parts[1] : null);
                out.println(result.status() + ": " + result.message());
            }
            case "drop" -> {
                DropResult result = service.drop(parts.length > 1 ? parts[1] : null);
                out.println(result.status() + ": " + result.message());
            }
            case "status" -> {
                out.println("Enrolled (" + service.roster().size() + "/" + service.capacity() + "): "
                        + service.roster());
                out.println("Waitlist: " + service.waitlist());
            }
            case "together" -> {
                if (parts.length < 3) {
                    out.println("Usage: together <id> <id> [id ...]");
                } else {
                    enrollTogether(Arrays.copyOfRange(parts, 1, parts.length));
                }
            }
            case "help" -> {
                out.println("learner <id> [completedCourse ...]  add a learner or replace their completed courses");
                out.println("enroll <id>                         enroll, or join the waitlist when full");
                out.println("drop <id>                           give up a seat or leave the waitlist");
                out.println("status                              show the roster and the waitlist");
                out.println("together <id> <id> [id ...]         enroll several learners at the same moment");
                out.println("quit                                exit");
            }
            case "quit", "exit" -> {
                return false;
            }
            default -> out.println("Unknown command '" + parts[0] + "'. Type 'help' for commands.");
        }
        return true;
    }

    /**
     * Adds a few learners so the prototype can be tried without typing them in: four who have
     * completed every required course and one who has completed none. Demonstration data only;
     * the service and its tests do not depend on it.
     */
    void addSampleLearners(Set<String> requiredCourses) {
        String[] completed = requiredCourses.toArray(new String[0]);
        for (String id : new String[] {"alice", "bob", "carol", "dave"}) {
            directory.putLearner(id, completed);
        }
        directory.putLearner("ivan");
        if (requiredCourses.isEmpty()) {
            out.println("Sample learners: alice, bob, carol, dave, ivan. "
                    + "No courses are required, so all of them are eligible.");
        } else {
            out.println("Sample learners: alice, bob, carol, dave (completed " + requiredCourses
                    + ", eligible) and ivan (completed nothing, not eligible).");
        }
    }

    /**
     * Sends one enroll request per learner to the service at the same moment, each on its own
     * thread, and prints every result. The requests act on this session's real offering, so the
     * service lock decides who gets the remaining seats; which learner wins can differ from run
     * to run, but the roster never exceeds capacity.
     */
    private void enrollTogether(String[] learnerIds) {
        ExecutorService pool = Executors.newFixedThreadPool(learnerIds.length);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<EnrollResult>> pending = new ArrayList<>();
            for (String id : learnerIds) {
                pending.add(pool.submit(() -> {
                    start.await();
                    return service.enroll(id);
                }));
            }
            start.countDown();
            out.println(learnerIds.length + " enroll requests sent at the same moment:");
            for (int i = 0; i < learnerIds.length; i++) {
                EnrollResult result = pending.get(i).get(10, TimeUnit.SECONDS);
                out.println("  " + result.status() + ": " + result.message());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            out.println("Interrupted before every request finished.");
        } catch (ExecutionException | TimeoutException e) {
            out.println("A request did not finish: " + e);
        } finally {
            pool.shutdownNow();
        }
        out.println("Enrolled (" + service.roster().size() + "/" + service.capacity() + "): " + service.roster());
        out.println("Waitlist: " + service.waitlist());
    }
}
