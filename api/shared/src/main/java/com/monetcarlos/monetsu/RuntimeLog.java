package com.monetcarlos.monetsu;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Bounded diagnostics for events explicitly recorded by MonetSU in this process. */
public final class RuntimeLog {
    private static final int MAX_ENTRIES = 200;
    private static final int MAX_ENTRY_CHARS = 256;
    private static final ArrayDeque<String> entries = new ArrayDeque<>();
    private static final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private static boolean enabled;

    private RuntimeLog() {}

    public static synchronized boolean setEnabled(boolean collect) {
        boolean changed = enabled != collect;
        enabled = collect;
        if (!collect) entries.clear();
        return changed;
    }

    public static synchronized void add(String event) {
        if (!enabled) return;
        String bounded = event.substring(0, Math.min(event.length(), MAX_ENTRY_CHARS));
        if (entries.size() == MAX_ENTRIES) entries.removeFirst();
        entries.addLast(clock.format(new Date()) + "  " + bounded);
    }

    public static synchronized void clear() {
        entries.clear();
    }

    public static synchronized List<String> snapshot() {
        return new ArrayList<>(entries);
    }
}
