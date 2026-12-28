package dev.aetherstaff.server;

import dev.aetherstaff.AetherstaffMod;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the handful of tasks that need to land a few ticks after a cast: the delayed
 * detonation and the expanding shockwave rings. One list, one tick hook, empty unless
 * something is actually in flight.
 */
public final class ServerScheduler {

    private static final List<Task> TASKS = new ArrayList<>();
    private static final int MAX_TASKS = 256;

    private ServerScheduler() {
    }

    public static void schedule(int delayTicks, Runnable action) {
        if (delayTicks <= 0) {
            action.run();
            return;
        }
        if (TASKS.size() >= MAX_TASKS) {
            AetherstaffMod.LOGGER.warn("Aetherstaff scheduler is full, dropping a delayed task");
            return;
        }
        TASKS.add(new Task(delayTicks, action));
    }

    public static void tick() {
        if (TASKS.isEmpty()) {
            return;
        }

        List<Task> due = new ArrayList<>(2);
        for (Task task : TASKS) {
            if (--task.delay <= 0) {
                due.add(task);
            }
        }
        if (due.isEmpty()) {
            return;
        }

        TASKS.removeAll(due);
        for (Task task : due) {
            try {
                task.action.run();
            } catch (RuntimeException e) {
                AetherstaffMod.LOGGER.warn("Aetherstaff delayed task failed", e);
            }
        }
    }

    public static void clear() {
        TASKS.clear();
    }

    private static final class Task {

        int delay;
        final Runnable action;

        Task(int delay, Runnable action) {
            this.delay = delay;
            this.action = action;
        }
    }
}
