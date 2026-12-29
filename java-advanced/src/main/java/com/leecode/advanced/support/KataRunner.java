package com.leecode.advanced.support;

import java.util.Objects;

/**
 * Zero-dependency self-checking Kata runner & assertion library.
 *
 * Supports three outcomes per exercise:
 *   - [PASS] All assertions succeeded
 *   - [TODO] Still stubbed via KataRunner.todo(...)
 *   - [FAIL] Assertion mismatch or unexpected exception
 */
public final class KataRunner {

    private KataRunner() {}

    public static final class TodoExerciseException extends RuntimeException {
        public TodoExerciseException(String exercise) {
            super(exercise);
        }
    }

    @FunctionalInterface
    public interface CheckedBlock {
        void run() throws Exception;
    }

    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Throwable;
    }

    /**
     * Placeholder used inside Kata exercise methods before you implement them.
     */
    public static <T> T todo(String exerciseLabel) {
        throw new TodoExerciseException(exerciseLabel);
    }

    public static Suite suite(String title) {
        return new Suite(title);
    }

    public static final class Suite {
        private final String title;
        private int passed;
        private int todos;
        private int failed;

        private Suite(String title) {
            this.title = title;
            System.out.println("======================================================================");
            System.out.println("  " + title);
            System.out.println("======================================================================");
        }

        public Suite exercise(String id, String description, CheckedBlock block) {
            long startNanos = System.nanoTime();
            try {
                block.run();
                long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
                passed++;
                System.out.printf("  [PASS] %-6s %-46s (%d ms)%n", id, description, elapsedMs);
            } catch (TodoExerciseException todoEx) {
                todos++;
                System.out.printf("  [TODO] %-6s %s -> Not implemented yet (%s)%n",
                        id, description, todoEx.getMessage());
            } catch (UnsupportedOperationException uoe) {
                todos++;
                System.out.printf("  [TODO] %-6s %s -> %s%n",
                        id, description, uoe.getMessage());
            } catch (AssertionError ae) {
                failed++;
                System.out.printf("  [FAIL] %-6s %s%n         Reason: %s%n",
                        id, description, ae.getMessage());
            } catch (Throwable t) {
                // Unwrap TodoExerciseException if wrapped inside ExecutionException / RuntimeException
                Throwable root = rootCause(t);
                if (root instanceof TodoExerciseException todoEx) {
                    todos++;
                    System.out.printf("  [TODO] %-6s %s -> Not implemented yet (%s)%n",
                            id, description, todoEx.getMessage());
                } else {
                    failed++;
                    System.out.printf("  [FAIL] %-6s %s%n         Unexpected %s: %s%n",
                            id, description, t.getClass().getSimpleName(), t.getMessage());
                }
            }
            return this;
        }

        public int finish(String[] args) {
            boolean strict = false;
            if (args != null) {
                for (String arg : args) {
                    if ("--strict".equals(arg)) {
                        strict = true;
                        break;
                    }
                }
            }
            System.out.println("----------------------------------------------------------------------");
            System.out.printf("  Summary: %d passed | %d remaining TODO | %d failed%n",
                    passed, todos, failed);
            System.out.println("======================================================================");
            System.out.println();

            if (failed > 0 || (strict && todos > 0)) {
                return 1;
            }
            return 0;
        }

        public void finishAndExitOnFailure(String[] args) {
            int code = finish(args);
            if (code != 0) {
                System.exit(code);
            }
        }

        private static Throwable rootCause(Throwable t) {
            Throwable cur = t;
            while (cur.getCause() != null && cur.getCause() != cur) {
                cur = cur.getCause();
            }
            return cur;
        }
    }

    // -------------------------------------------------------------------------
    // Assertion Helpers
    // -------------------------------------------------------------------------

    public static void assertEquals(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void assertEquals(Object expected, Object actual, String context) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(context + " — Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void assertDoubleEquals(double expected, double actual, double epsilon, String context) {
        if (Math.abs(expected - actual) > epsilon) {
            throw new AssertionError(context + " — Expected <" + expected + "> (+/- " + epsilon + ") but got <" + actual + ">");
        }
    }

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertFalse(boolean condition, String message) {
        if (condition) {
            throw new AssertionError(message);
        }
    }

    public static <E extends Throwable> E assertThrows(Class<E> expectedType, ThrowingSupplier<?> block, String message) {
        try {
            Object result = block.get();
            throw new AssertionError(message + " — Expected " + expectedType.getSimpleName()
                    + " to be thrown, but returned <" + result + ">");
        } catch (TodoExerciseException todoEx) {
            throw todoEx;
        } catch (AssertionError ae) {
            throw ae;
        } catch (Throwable actual) {
            if (expectedType.isInstance(actual)) {
                return expectedType.cast(actual);
            }
            throw new AssertionError(message + " — Expected " + expectedType.getSimpleName()
                    + " but caught " + actual.getClass().getSimpleName() + ": " + actual.getMessage());
        }
    }
}
