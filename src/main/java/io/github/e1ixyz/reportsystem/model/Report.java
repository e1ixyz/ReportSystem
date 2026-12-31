package io.github.e1ixyz.reportsystem.model;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class Report {
    public long id;
    public String reporter;
    public String reported;
    public String typeId;
    public String typeDisplay;
    public String categoryId;
    public String categoryDisplay;
    public String reason;
    public long timestamp;
    public int count;
    public ReportStatus status = ReportStatus.OPEN;

    /** Optional assignee username (staff) */
    public String assignee = null;

    /** where the report was filed from (proxy server name) */
    public String sourceServer = null;

    /** Chat messages captured for chat reports. Thread-safe: appended from the chat
     *  event thread while iterated from command/HTTP threads. */
    public List<ChatMessage> chat = new CopyOnWriteArrayList<>();

    /** The first reporter's own words, once {@link #reason} has other people's in it too. */
    public String firstReason = null;

    /** Everyone else who reported the same thing. */
    public List<Filed> others = new CopyOnWriteArrayList<>();

    public record Filed(String reporter, String reason) {}

    /** What this player wrote, or null if it isn't their report. */
    public String wordsOf(String player) {
        if (player.equalsIgnoreCase(reporter)) return firstReason != null ? firstReason : reason == null ? "" : reason;
        return others.stream().filter(f -> f.reporter().equalsIgnoreCase(player)).map(Filed::reason).findFirst().orElse(null);
    }

    /** Deliver to the reporting player when the report is resolved. */
    public boolean pendingReporterResolutionNotice = false;

    public Report() {}

    public Report(long id, String reporter, String reported, ReportType rt, String reason, long timestamp) {
        this.id = id;
        this.reporter = reporter;
        this.reported = reported;
        this.typeId = rt.typeId;
        this.typeDisplay = rt.typeDisplay;
        this.categoryId = rt.categoryId;
        this.categoryDisplay = rt.categoryDisplay;
        this.reason = reason;
        this.timestamp = timestamp;
        this.count = 1;
    }

    public boolean isOpen() { return status == ReportStatus.OPEN; }
}
