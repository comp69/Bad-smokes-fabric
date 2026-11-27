package com.badsmokes.util;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Tiny server-thread scheduler, so an effect can land on the frame of the
 * animation that causes it (the cap comes off when the blades close, the
 * smoke changes hands when the fingers close on it, ...).
 */
public final class ServerTasks {

    private ServerTasks() {}

    private static final class Task {
        int ticks;
        final Runnable run;
        Task(int ticks, Runnable run) { this.ticks = ticks; this.run = run; }
    }

    private static final List<Task> TASKS = new ArrayList<>();
    private static final List<Task> ADDED = new ArrayList<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TASKS.addAll(ADDED);
            ADDED.clear();
            Iterator<Task> it = TASKS.iterator();
            while (it.hasNext()) {
                Task t = it.next();
                if (--t.ticks <= 0) {
                    it.remove();
                    try {
                        t.run.run();
                    } catch (Throwable e) {
                        com.badsmokes.BadSmokes.LOGGER.warn("[Bad Smokes] delayed task failed", e);
                    }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            TASKS.clear();
            ADDED.clear();
        });
    }

    /** Runs {@code run} on the server thread after {@code ticks} ticks (min 1). */
    public static void later(int ticks, Runnable run) {
        ADDED.add(new Task(Math.max(1, ticks), run));
    }
}
