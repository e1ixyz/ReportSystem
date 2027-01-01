package io.github.e1ixyz.reportsystem.service;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import io.github.e1ixyz.reportsystem.config.PluginConfig;
import io.github.e1ixyz.reportsystem.util.Others;
import io.github.e1ixyz.chatmenu.proxy.ProxyScreen;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The /report screens: what it's about, then who, then what happened. ChatMenu draws them.
 *
 * Each button runs /report with a bit more filled in, and anything unfinished opens the next screen. The last
 * button runs the same full command a player could type. Players are written as @name between screens, so
 * someone called "bug" isn't taken for a report type.
 */
public final class ReportScreens {

    private static final String PLAYER = "player";
    private static final String SOMEONE_ELSE = "*";
    private static final Pattern NAME = Pattern.compile("\\.?\\w{1,16}");
    private static final int MAX_PLAYERS = 100;
    private static final int LONGEST = 200;

    private final ProxyServer proxy;
    private final ReportManager reports;

    public ReportScreens(ProxyServer proxy, ReportManager reports) {
        this.proxy = proxy;
        this.reports = reports;
    }

    /** Opens the screen for an unfinished /report. False if the command is complete or wrong, or nothing could be sent. */
    public boolean open(Player viewer, String[] args, PluginConfig config) {
        if (!config.reportMenuEnabled || !config.reportMenuDialog || config.reportTypes.isEmpty()) return false;
        ProxyScreen screen = screen(viewer, args, config);
        return screen != null && screen.show(viewer);
    }

    private ProxyScreen screen(Player viewer, String[] args, PluginConfig config) {
        if (args.length == 0) return types(viewer, config);
        boolean players = config.reportTypes.containsKey(PLAYER);
        String first = args[0].toLowerCase(Locale.ROOT);
        if (players && first.startsWith("@")) {
            String name = String.join(" ", args).substring(1).trim();
            return NAME.matcher(name).matches() ? about(viewer, name, "", config)
                    : typeName(config.msg("report-screen-bad-name", "&cThat isn't a player name. Check the spelling."), config);
        }
        if (first.equals(PLAYER) && players) {
            boolean category = args.length > 1 && reports.resolveType(PLAYER, args[1]) != null;
            if (args.length == 1 || args.length == 2 && category) return players(viewer, config);
            if (args[1].equals(SOMEONE_ELSE)) return typeName("", config);
            if (args.length == 2 || args.length == 3 && category) {
                String name = args[args.length - 1];
                return NAME.matcher(name).matches() ? about(viewer, name, "", config) : null;
            }
            return null;
        }
        if (config.reportTypes.containsKey(first)) {
            return args.length == 1 || args.length == 2 && reports.resolveType(first, args[1]) != null
                    ? details(first, config.msg("report-screen-title-" + first, "Report: " + display(first, config)), "report " + first, null, "", "", config) : null;
        }
        // "/report Steve" or "/report Steve broke my house"
        if (!players || !NAME.matcher(args[0]).matches()) return null;
        if (args.length == 1) return about(viewer, args[0], "", config);
        return Others.find(proxy, viewer, args[0]) != null
                ? about(viewer, args[0], String.join(" ", Arrays.copyOfRange(args, 1, args.length)), config) : types(viewer, config);
    }

    private ProxyScreen types(Player viewer, PluginConfig config) {
        ProxyScreen s = new ProxyScreen("report", config.msg("report-screen-title", "Report"), "report").picture("report")
                .under(config.msg("report-screen-what", "&7What do you want to report?"));
        for (String type : config.reportTypes.keySet()) {
            ProxyScreen.Button b = s.button(config.msg("report-screen-type-" + type, display(type, config)))
                    .icon(type.equals(PLAYER) ? "person" : "bug").opens("report " + type);
            String hover = config.msg("report-screen-hover-" + type, "");
            if (!hover.isBlank()) b.hover(hover);
        }
        int mine = reports.getFiledBy(viewer.getUsername()).size();
        if (mine > 0) s.button("My Reports").icon("scroll").value("&7" + mine).hover("&7What you reported and what became of it").opens("reports filed");
        if (viewer.hasPermission(config.staffPermission)) {
            s.button(config.msg("report-screen-open-reports", "Open Reports")).icon("list").value("&e" + reports.getOpenReportsDescending().size())
                    .hover("&7Staff only").opens("reports");
        }
        return s;
    }

    private ProxyScreen players(Player viewer, PluginConfig config) {
        List<Player> others = Others.online(proxy, viewer);
        if (others.isEmpty()) return typeName(config.msg("report-screen-alone", "&7Nobody else is online right now."), config);
        ProxyScreen s = new ProxyScreen("report-who", config.msg("report-screen-title-player", "Report a Player"), "report " + PLAYER).picture("report")
                .under(config.msg("report-screen-who", "&7Who is it about?"));
        for (Player p : others.subList(0, Math.min(MAX_PLAYERS, others.size()))) {
            String server = Others.server(proxy, viewer, p);
            ProxyScreen.Button b = s.button(p.getUsername()).face(p.getUsername(), p).opens("report @" + p.getUsername());
            if (server != null) b.hover("&7On " + server);
        }
        s.button(config.msg("report-screen-someone-else", "Someone Else")).icon("question")
                .hover(config.msg("report-screen-hover-someone-else", "&7Type the name of a player who isn't online"))
                .opens("report " + PLAYER + " " + SOMEONE_ELSE);
        return s;
    }

    private ProxyScreen typeName(String notice, PluginConfig config) {
        ProxyScreen s = new ProxyScreen("report-name", config.msg("report-screen-title-player", "Report a Player"), "report " + PLAYER + " " + SOMEONE_ELSE)
                .picture("report").input(config.msg("report-screen-name-box", "Player name"), "", 16);
        if (!notice.isBlank()) s.under(notice);
        s.button(config.msg("report-screen-next", "Next")).icon("check").opens("report @%typed%");
        return s;
    }

    private ProxyScreen about(Player viewer, String name, String typed, PluginConfig config) {
        Player online = Others.find(proxy, viewer, name);
        String shown = online == null ? name : online.getUsername();
        String notice = online != null ? null : config.msg("report-screen-offline", "&e%player% isn't online right now, so check the spelling.").replace("%player%", name);
        return details(PLAYER, config.msg("report-screen-title-about", "Report %player%").replace("%player%", shown), "report @" + shown, notice, shown + " ", typed, config)
                .person(shown, online);
    }

    /** The last screen: a box for what happened and a button per category, which sends the report. */
    private ProxyScreen details(String type, String title, String self, String notice, String target, String typed, PluginConfig config) {
        ProxyScreen s = new ProxyScreen("report-details", title, self).picture("report")
                .input(config.msg("report-screen-details-box", "What happened?"), typed.length() > LONGEST ? typed.substring(0, LONGEST) : typed, LONGEST);
        if (notice != null) s.under(notice);
        s.under(config.msg("report-screen-send", "&7Fill in the box, then pick a reason to send it. Only staff see reports."));
        config.reportTypes.get(type).categories.forEach((id, label) -> {
            ProxyScreen.Button b = s.button(label).icon(icon(id)).runs("report " + type + " " + id + " " + target + "%typed%");
            String hover = config.msg("report-screen-hover-" + type + "-" + id, "");
            if (!hover.isBlank()) b.hover(hover);
        });
        return s;
    }

    static String icon(String category) {
        return switch (category == null ? "" : category.toLowerCase(Locale.ROOT)) {
            case "chat" -> "bubble";
            case "cheat" -> "eye";
            case "grief" -> "fire";
            case "crash" -> "bug";
            case "lag" -> "clock";
            default -> "dots";
        };
    }

    private static String display(String type, PluginConfig config) {
        String display = config.reportTypes.get(type).display;
        return display == null || display.isBlank() ? type : display;
    }
}
