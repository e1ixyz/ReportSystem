package io.github.e1ixyz.reportsystem.service;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import io.github.e1ixyz.chatmenu.proxy.ProxyScreen;
import io.github.e1ixyz.reportsystem.ReportSystem;
import io.github.e1ixyz.reportsystem.config.PluginConfig;
import io.github.e1ixyz.reportsystem.model.ChatMessage;
import io.github.e1ixyz.reportsystem.model.Report;
import io.github.e1ixyz.reportsystem.util.Others;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.Locale;

/**
 * /reports as menus. Everyone can see what they reported themselves and how it's going. Staff get the whole queue, and a page
 * per report to take it, punish, and close it. ChatMenu draws them.
 *
 * Every page and every button is a /reports command, which this looks at before the ones that answer in chat.
 */
public final class ReportsMenu {

    private static final int LINES = 8;
    private static final int MOST = 200;

    private final ReportSystem plugin;
    private final ReportManager reports;
    private final ProxyServer proxy;

    public ReportsMenu(ReportSystem plugin, ReportManager reports) {
        this.plugin = plugin;
        this.reports = reports;
        this.proxy = plugin.proxy();
    }

    /** False if the command should be answered in chat. */
    public boolean open(Player viewer, String[] args, PluginConfig config) {
        if (!config.reportMenuEnabled || !config.reportMenuDialog) return false;
        String what = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT), arg = args.length > 1 ? args[1] : "";
        Report r = reports.get(number(arg));
        if (what.equals("filed") || !viewer.hasPermission(config.staffPermission)) {
            return (r != null && r.wordsOf(viewer.getUsername()) != null ? own(viewer, r) : filed(viewer)).show(viewer);
        }
        ProxyScreen screen = switch (what) {
            case "", "queue" -> queue(viewer, null);
            case "closed" -> closed(null);
            case "about" -> arg.isEmpty() ? null : about(arg);
            case "view" -> r == null ? queue(viewer, bad("There's no report " + arg + ".")) : page(viewer, r, null, config);
            case "log" -> r == null ? queue(viewer, null) : log(r, (int) number(args.length > 2 ? args[2] : ""));
            case "take", "drop", "done", "reopen" -> r == null ? queue(viewer, bad("There's no report " + arg + ".")) : change(viewer, r, what, config);
            default -> null;
        };
        return screen != null && screen.show(viewer);
    }

    /* ------------------------------ everyone ------------------------------ */

    private ProxyScreen filed(Player viewer) {
        List<Report> mine = reports.getFiledBy(viewer.getUsername());
        ProxyScreen s = new ProxyScreen("my-reports", "My Reports", "reports filed").picture("report").columns(1)
                .under(mine.isEmpty() ? "&7You haven't reported anything" : "&7Only you and staff can see these");
        s.button("New Report").icon("plus").opens("report");
        for (Report r : mine.subList(0, Math.min(MOST, mine.size()))) {
            subject(s.button(name(r)), r).value(status(r)).hover("&7" + ago(r.timestamp)).opens("reports filed " + r.id);
        }
        return s;
    }

    private ProxyScreen own(Player viewer, Report r) {
        return new ProxyScreen("my-report", "Report #" + r.id, "reports filed " + r.id).picture("report")
                .text(Component.text(name(r), NamedTextColor.WHITE)).text("&7You reported this " + ago(r.timestamp) + ".")
                .text(quote(r.wordsOf(viewer.getUsername())))
                .text(!r.isOpen() ? "&7Staff looked at it and closed it " + ago(reports.closedAt(r.id)) + "." : taken(r) ? "&bStaff are looking at it." : "&eIt's waiting for staff.");
    }

    /** Players only hear that somebody is on it, not who. */
    private static String status(Report r) {
        return !r.isOpen() ? "&7closed" : taken(r) ? "&bin progress" : "&ewaiting";
    }

    /* ------------------------------ staff ------------------------------ */

    private ProxyScreen queue(Player viewer, Component notice) {
        // The newest first. The priority that /reports claim goes by puts old ones at the top and keeps them there.
        List<Report> open = reports.getOpenReportsDescending().stream().sorted(java.util.Comparator.comparingLong((Report r) -> r.timestamp).reversed()).toList();
        long mine = open.stream().filter(r -> viewer.getUsername().equalsIgnoreCase(r.assignee)).count();
        ProxyScreen s = new ProxyScreen("reports", "Reports", "reports").picture("report").columns(1).notice(notice)
                .under(open.isEmpty() ? "&7Nothing is waiting" : "&7" + open.size() + " open" + (mine > 0 ? ", " + mine + " of them yours" : ""));
        for (Report r : open.subList(0, Math.min(MOST, open.size()))) entry(s, r, r.assignee == null || r.assignee.isBlank() ? "&e" + since(r.timestamp)
                : viewer.getUsername().equalsIgnoreCase(r.assignee) ? "&byours" : "&7" + r.assignee);
        int closed = reports.countClosedReports();
        if (closed > 0) s.button("Closed Reports").icon("check").value("&7" + closed).opens("reports closed");
        s.button("File a Report").icon("plus").hover("&7Yourself, like any player").opens("report");
        return s;
    }

    private ProxyScreen closed(Component notice) {
        ProxyScreen s = new ProxyScreen("closed-reports", "Closed Reports", "reports closed").picture("report").columns(1).notice(notice).under("&7The last one closed comes first");
        List<Report> all = reports.getClosedReportsDescending();
        for (Report r : all.subList(0, Math.min(MOST, all.size()))) entry(s, r, "&7" + since(Math.max(reports.closedAt(r.id), r.timestamp)));
        return s;
    }

    private ProxyScreen about(String player) {
        List<Report> all = reports.getAbout(player);
        long open = all.stream().filter(Report::isOpen).count();
        ProxyScreen s = new ProxyScreen("reports-about", "About " + player, "reports about " + player).picture("report").columns(1)
                .under(all.isEmpty() ? "&7Nobody has reported them" : "&7" + open + " open, " + (all.size() - open) + " closed");
        for (Report r : all.subList(0, Math.min(MOST, all.size()))) {
            s.button(r.categoryDisplay).icon(ReportScreens.icon(r.categoryId)).value(r.isOpen() ? "&eopen" : "&7" + since(r.timestamp))
                    .hover(quote(r.reason)).opens("reports view " + r.id);
        }
        return s;
    }

    private void entry(ProxyScreen s, Report r, String value) {
        subject(s.button(name(r)), r).value(value + (r.count > 1 ? " &cx" + r.count : "")).hover(quote(r.reason))
                .hover(Component.text("By " + r.reporter + ", " + ago(r.timestamp), NamedTextColor.GRAY)).opens("reports view " + r.id);
    }

    private ProxyScreen page(Player viewer, Report r, Component notice, PluginConfig config) {
        ProxyScreen s = new ProxyScreen("report-page", "Report #" + r.id, "reports view " + r.id).picture("report").notice(notice);
        s.under(!r.isOpen() ? "&7Closed " + ago(reports.closedAt(r.id)) : taken(r) ? "&bTaken by " + r.assignee : "&eNobody has taken it yet");
        s.text(Component.text(name(r), NamedTextColor.WHITE));
        s.text("&7By " + r.reporter + ", " + ago(r.timestamp) + (r.sourceServer == null ? "" : " on " + r.sourceServer) + ":");
        s.text(quote(r.firstReason != null && !r.others.isEmpty() ? r.firstReason : r.reason));
        for (Report.Filed f : r.others) s.text(Component.text("And " + f.reporter() + ": ", NamedTextColor.GRAY).append(quote(f.reason())));

        String id = " " + r.id;
        boolean yours = viewer.getUsername().equalsIgnoreCase(r.assignee);
        if (r.isOpen()) {
            if (yours) s.button("Give It Back").icon("undo").hover("&7So somebody else can take it").opens("reports drop" + id);
            else if (!taken(r) || forces(viewer, config)) s.button(taken(r) ? "Take It Over" : "Take It").icon("flag").hover("&7Shows other staff you're on it").opens("reports take" + id);
            s.button("Close It").icon("check").hover("&7Tells " + r.reporter + " it's been looked at").opens("reports done" + id);
        } else s.button("Open Again").icon("undo").opens("reports reopen" + id);
        if (r.chat != null && !r.chat.isEmpty()) s.button("Chat Log").icon("bubble").value("&7" + r.chat.size()).opens("reports log" + id);
        if (isPlayer(r)) {
            if (config.punishCommand != null && !config.punishCommand.isBlank() && r.isOpen()) {
                s.button("Punish").icon("gavel").color(NamedTextColor.RED).opensHere(config.punishCommand.replaceFirst("^/", "").replace("%player%", r.reported).replace("%report-id%", String.valueOf(r.id)), "chatmenu.punish");
            }
            if (Others.find(proxy, viewer, r.reported) != null) s.button("Go to Them").icon("pearl").here("tp " + r.reported, "essentials.tp");
            if (proxy.getCommandManager().hasCommand("staff", viewer)) s.button("Player Page").icon("person").opens("staff player " + r.reported);
        }
        Player reporter = Others.find(proxy, viewer, r.reporter);
        if (reporter != null && reporter != viewer && proxy.getCommandManager().hasCommand("players")) {
            s.button("Ask " + r.reporter).icon("mail").hover("&7Sends " + r.reporter + " a private message").opens("players write " + r.reporter);
        }
        return s;
    }

    private ProxyScreen change(Player viewer, Report r, String what, PluginConfig config) {
        String me = viewer.getUsername();
        switch (what) {
            case "take" -> {
                if (!r.isOpen()) return page(viewer, r, bad("It's closed already."), config);
                if (taken(r) && !me.equalsIgnoreCase(r.assignee) && !forces(viewer, config)) return page(viewer, r, bad(r.assignee + " has it already."), config);
                reports.assign(r.id, me);
                plugin.notifier().notifyAssigned(r, me);
                return page(viewer, r, good("It's yours."), config);
            }
            case "drop" -> {
                if (!me.equalsIgnoreCase(r.assignee)) return page(viewer, r, bad("It isn't yours."), config);
                reports.unassign(r.id);
                plugin.notifier().notifyUnassigned(r);
                return page(viewer, r, good("Anyone can take it now."), config);
            }
            case "reopen" -> {
                reports.reopen(r.id);
                plugin.notifier().notifyReopened(r);
                return page(viewer, r, good("It's open again."), config);
            }
            default -> {
                if (!r.isOpen()) return page(viewer, r, bad("It's closed already."), config);
                reports.close(r.id);
                plugin.playerNotifications().deliverPendingResolvedNotificationsIfOnline(r.reporter);
                plugin.notifier().notifyClosed(r);
                return queue(viewer, good("Closed report #" + r.id + "."));
            }
        }
    }

    /** What the reported player said around that time, the newest page first. */
    private ProxyScreen log(Report r, int page) {
        List<ChatMessage> chat = List.copyOf(r.chat);
        int pages = Math.max(1, (chat.size() + LINES - 1) / LINES), at = page < 1 ? pages : Math.min(page, pages);
        ProxyScreen s = new ProxyScreen("report-log", "Chat Log #" + r.id, "reports log " + r.id).picture("report").under("&7Page " + at + " of " + pages);
        for (ChatMessage m : chat.subList((at - 1) * LINES, Math.min(chat.size(), at * LINES))) {
            s.text(Component.text(since(m.time) + " " + m.player + ": ", NamedTextColor.GRAY).append(Component.text(cut(m.message, 120), NamedTextColor.WHITE)));
        }
        if (at > 1) s.button("Older").icon("undo").opens("reports log " + r.id + " " + (at - 1));
        if (at < pages) s.button("Newer").icon("arrow").opens("reports log " + r.id + " " + (at + 1));
        return s;
    }

    /* ------------------------------ small things ------------------------------ */

    private boolean forces(Player viewer, PluginConfig config) {
        return viewer.hasPermission(config.forceClaimPermission) || viewer.hasPermission(config.adminPermission);
    }

    private static boolean taken(Report r) { return r.assignee != null && !r.assignee.isBlank(); }

    private static boolean isPlayer(Report r) {
        return "player".equalsIgnoreCase(r.typeId) && r.reported != null && r.reported.matches("\\.?\\w{1,16}");
    }

    private static String name(Report r) { return isPlayer(r) ? r.reported + ": " + r.categoryDisplay : r.typeDisplay + ": " + r.categoryDisplay; }

    private ProxyScreen.Button subject(ProxyScreen.Button b, Report r) {
        return isPlayer(r) ? b.face(r.reported, proxy.getPlayer(r.reported).orElse(null)) : b.icon(ReportScreens.icon(r.categoryId));
    }

    private static Component quote(String words) {
        return Component.text(words == null || words.isBlank() ? "(no description)" : "\"" + cut(words, 400) + "\"", NamedTextColor.YELLOW);
    }

    private static String cut(String text, int most) { return text == null ? "" : text.length() <= most ? text : text.substring(0, most) + "..."; }

    private static long number(String text) {
        try {
            return Long.parseLong(text.startsWith("#") ? text.substring(1) : text);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static String since(long time) {
        long minutes = Math.max(0, System.currentTimeMillis() - time) / 60_000;
        return minutes < 1 ? "now" : minutes < 60 ? minutes + "m" : minutes < 48 * 60 ? minutes / 60 + "h" : minutes / (24 * 60) + "d";
    }

    private static String ago(long time) {
        if (time <= 0) return "a while ago";
        long minutes = Math.max(0, System.currentTimeMillis() - time) / 60_000;
        if (minutes < 1) return "just now";
        long count = minutes < 60 ? minutes : minutes < 48 * 60 ? minutes / 60 : minutes / (24 * 60);
        return count + (minutes < 60 ? " minute" : minutes < 48 * 60 ? " hour" : " day") + (count == 1 ? "" : "s") + " ago";
    }

    private static Component good(String text) { return Component.text(text, NamedTextColor.GREEN); }

    private static Component bad(String text) { return Component.text(text, NamedTextColor.RED); }
}
