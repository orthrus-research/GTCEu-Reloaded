package gregtech.kernel.law;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;

/** Runs the data of a law against copies of its target with one fault each. A fault is found when a row differs. */
final class SeededFaults {
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final Duration LEAST_TIME = Duration.ofSeconds(1);
    private static final int TIMES_UNCHANGED = 20;
    private static final Duration LONGEST_WAIT = Duration.ofMinutes(1);

    record Result(int faults, int killed) {}

    private SeededFaults() {}

    static Result check(VecFile data, Class<? extends LawBinding> binding) throws InterruptedException {
        Law law = binding.getAnnotation(Law.class);
        return check(data, binding, Mutations.of(law.target(), law.methods()));
    }

    static Result check(VecFile data, Class<? extends LawBinding> binding, List<Mutant> mutants)
            throws InterruptedException {
        Law law = binding.getAnnotation(Law.class);
        Duration limit = timeLimit(law, data, binding);

        List<Mutant> survivors = new ArrayList<>();
        for (Mutant mutant : mutants) {
            if (!isFound(law, data, binding, mutant, limit)) survivors.add(mutant);
        }

        List<String> problems = new ArrayList<>();
        if (law.methods().length == 0) problems.add("The binding names no method of its target");
        for (String method : law.methods()) {
            List<Mutant> inMethod = mutants.stream()
                    .filter(mutant -> mutant.method().equals(method))
                    .toList();
            if (inMethod.isEmpty()) {
                problems.add("Method " + method + " has no place for a fault");
            } else if (survivors.containsAll(inMethod)) {
                problems.add("No fault in method " + method + " is found");
            }
        }
        if (survivors.size() != law.survivors()) {
            problems.add(survivors.size() + " of " + mutants.size() + " faults survive, the binding declares "
                    + law.survivors());
        }
        if (!problems.isEmpty()) {
            problems.add("Survivors:");
            survivors.forEach(survivor -> problems.add("  " + survivor.name()));
            throw new AssertionError(
                    "Law " + law.value() + ", " + binding.getName() + ":\n" + String.join("\n", problems));
        }
        return new Result(mutants.size(), mutants.size() - survivors.size());
    }

    /**
     * Runs a task on a thread of its own and tells whether it ended. The limit is time of the processor, which a busy
     * computer does not use up. A thread that only waits uses none, so it has {@link #LONGEST_WAIT}, or the limit if
     * that is longer. A thread beyond the limit cannot be stopped; it ends with the process at the latest.
     */
    static boolean ends(Runnable task, Duration limit) throws InterruptedException {
        long start = System.nanoTime();
        Thread thread = Thread.ofPlatform().daemon().name("seeded fault").start(task);
        Duration left = limit;
        while (!thread.join(left)) {
            try {
                left = limit.minusNanos(THREADS.getThreadCpuTime(thread.threadId()));
            } catch (OutOfMemoryError e) {
                // A fault that fills the memory leaves none to ask for the time. It ends with this error itself.
            }
            if (!left.isPositive() || System.nanoTime() - start > LONGEST_WAIT.toNanos()) {
                thread.interrupt();
                return false;
            }
        }
        return true;
    }

    /** Has the unchanged target pass the way each changed one goes, and gives the time that a changed one may take. */
    private static Duration timeLimit(Law law, VecFile data, Class<? extends LawBinding> binding) {
        Class<?> target = law.target();
        long start = System.nanoTime();
        try {
            new LawRun(law.value(), data, MutantLoader.load(target, MutantLoader.bytes(target), binding))
                    .all()
                    .requireGreen();
        } catch (AssertionError e) {
            throw new AssertionError("Without a fault, " + target.getName() + " fails in the loader for faults", e);
        }

        Duration limit = Duration.ofNanos(TIMES_UNCHANGED * (System.nanoTime() - start));
        return limit.compareTo(LEAST_TIME) < 0 ? LEAST_TIME : limit;
    }

    static boolean isFound(Law law, VecFile data, Class<? extends LawBinding> binding, Mutant mutant, Duration limit)
            throws InterruptedException {
        LawRun run;
        try {
            Class<? extends LawBinding> changed = MutantLoader.load(law.target(), mutant.bytes(), binding);
            FutureTask<LawRun> task = new FutureTask<>(() -> new LawRun(law.value(), data, changed).untilMismatch());
            if (!ends(task, limit)) return true;
            run = task.resultNow();
        } catch (LinkageError e) {
            throw invalid(mutant, e);
        }

        // A changed method may also break the set-up of its class, and that is a fault that is found.
        if (run.firstError() instanceof LinkageError e && !(e instanceof ExceptionInInitializerError)) {
            throw invalid(mutant, e);
        }
        return run.mismatches() > 0;
    }

    private static AssertionError invalid(Mutant mutant, LinkageError error) {
        return new AssertionError("The seeded fault makes an invalid class: " + mutant.name(), error);
    }
}
