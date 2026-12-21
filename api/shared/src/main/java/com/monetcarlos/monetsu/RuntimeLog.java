package com.monetcarlos.monetsu;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Bounded diagnostics for events explicitly recorded by MonetSU in this process. */
public final class RuntimeLog {
    public enum Level { INFO, WARNING, ERROR }

    public static final class Entry {
        public final long timestamp;
        public final Level level;
        public final String line;

        public Entry(long timestamp, Level level, String line) {
            this.timestamp = timestamp;
            this.level = level;
            this.line = line;
        }
    }

    private static final int MAX_ENTRIES = 200;
    private static final int MAX_ENTRY_CHARS = 256;
    private static final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private static final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private static boolean enabled;

    private RuntimeLog() {}

    public static synchronized boolean setEnabled(boolean collect) {
        boolean changed = enabled != collect;
        enabled = collect;
        if (!collect) entries.clear();
        return changed;
    }

    public static void add(String event) {
        add(Level.INFO, event);
    }

    public static synchronized void add(Level level, String event) {
        if (!enabled) return;
        String bounded = event.substring(0, Math.min(event.length(), MAX_ENTRY_CHARS));
        if (entries.size() == MAX_ENTRIES) entries.removeFirst();
        long timestamp = System.currentTimeMillis();
        entries.addLast(new Entry(timestamp, level, clock.format(new Date(timestamp)) + "  " + bounded));
    }

    public static synchronized void clear() {
        entries.clear();
    }

    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(entries);
    }
}
