/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * Which bars, labels and buttons TikTok wanted on the videos it showed, for the diagnostic export
 * (#777). Each of them is a class of TikTok's that answers one question per video, and those
 * classes keep their names, so a report about a button nobody here has been served says what the
 * button is. Only a yes is counted. TikTok gives a spot to one of the pieces that want it, so a
 * count can be higher than what was on screen.
 */
public final class FeedCellPieces implements LogBufferManager.ReportSection {
    static final String TITLE = "PIECES ON VIDEOS";
    /** More kinds than TikTok 48.3.3 has, so nothing is left out and a changed build can't grow it. */
    static final int MAX_PIECES = 256;
    private static final int PER_LINE = 6;

    private static final FeedCellPieces INSTANCE = new FeedCellPieces();
    private static final ConcurrentMap<Class<?>, AtomicInteger> WANTED = new ConcurrentHashMap<>();
    private static volatile boolean installed;

    private FeedCellPieces() {
    }

    /**
     * One answer, from TikTok's trigger base, on whichever thread it binds the video. An int
     * because the register is one the verifier may type as int. Never throws into the bind.
     */
    public static void answered(Object trigger, int wanted) {
        if (wanted == 0 || trigger == null) return;
        try {
            Class<?> piece = trigger.getClass();
            AtomicInteger count = WANTED.get(piece);
            if (count == null) {
                if (WANTED.size() >= MAX_PIECES) return;
                AtomicInteger first = new AtomicInteger();
                count = WANTED.putIfAbsent(piece, first);
                if (count == null) count = first;
                if (!installed) {
                    installed = true;
                    LogBufferManager.registerReportSection(INSTANCE);
                }
            }
            count.incrementAndGet();
        } catch (Throwable ignored) {
            // A report that counts one piece fewer beats a video that doesn't bind.
        }
    }

    /** TikTok's class name without the words every one of them ends in. */
    static String name(Class<?> piece) {
        String name = piece.getSimpleName();
        String cut = name.replaceAll("(Trigger|Assem|Component)+(V[0-9]+|)$", "$2");
        return cut.isEmpty() ? name : cut;
    }

    @Override
    public String title() {
        return TITLE;
    }

    /** The rarest first: what a report is about is hardly ever on every video. */
    @Override
    public List<String> lines() {
        // By name first, so pieces met equally often read the same way in two reports.
        Map<String, Integer> counts = new TreeMap<>();
        for (Map.Entry<Class<?>, AtomicInteger> piece : WANTED.entrySet()) {
            String name = name(piece.getKey());
            Integer already = counts.get(name);
            counts.put(name, (already == null ? 0 : already) + piece.getValue().get());
        }
        List<Map.Entry<String, Integer>> rows = new ArrayList<>(counts.entrySet());
        Collections.sort(rows, (a, b) -> Integer.compare(a.getValue(), b.getValue()));
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, Integer> row : rows) names.add(row.getKey() + " " + row.getValue());
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < names.size(); i += PER_LINE) {
            lines.add(String.join(", ", names.subList(i, Math.min(names.size(), i + PER_LINE))));
        }
        return lines;
    }

    static FeedCellPieces sectionForTests() {
        return INSTANCE;
    }

    static void resetForTests() {
        WANTED.clear();
    }
}
