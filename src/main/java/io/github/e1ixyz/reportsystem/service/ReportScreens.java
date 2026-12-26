package io.github.e1ixyz.reportsystem.service;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import io.github.e1ixyz.reportsystem.config.PluginConfig;
import io.github.e1ixyz.reportsystem.util.ChatMenuScreen;
import io.github.e1ixyz.reportsystem.util.ChatMenuScreen.Button;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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

    private final ProxyServer proxy;
    private final ReportManager reports;

    public ReportScreens(ProxyServer proxy, ReportManager reports) {
        this.proxy = proxy;
        this.reports = reports;
    }

    /** Opens the screen for an unfinished /report. False if the command is complete or wrong, or nothing could be sent. */
    public boolean open(Player viewer, String[] args, PluginConfig config) {
        if (!config.reportMenuEnabled || !config.reportMenuDialog || config.reportTypes.isEmpty()) return false;
        ChatMenuScreen screen = screen(viewer, args, config);
        return screen != null && screen.sendTo(viewer);
    }

    private ChatMenuScreen screen(Player viewer, String[] args, PluginConfig config) {
        if (args.length == 0) return types(viewer, config);
        boolean players = config.reportTypes.containsKey(PLAYER);
        String first = args[0].toLowerCase(Locale.ROOT);
        if (players && first.startsWith("@")) {
            String name = String.join(" ", args).substring(1).trim();
            return NAME.matcher(name).matches() ? about(name, "", config)
                    : typeName(config.msg("report-screen-bad-name", "&cThat isn't a player name. Check the spelling."), config);
        }
        if (first.equals(PLAYER) && players) {
            boolean category = args.length > 1 && reports.resolveType(PLAYER, args[1]) != null;
            if (args.length == 1 || args.length == 2 && category) return players(viewer, config);
            if (args[1].equals(SOMEONE_ELSE)) return typeName("", config);
            if (args.length == 2 || args.length == 3 && category) {
                String name = args[args.length - 1];
                return NAME.matcher(name).matches() ? about(name, "", config) : null;
            }
            return null;
        }
        if (config.reportTypes.containsKey(first)) {
            return args.length == 1 || args.length == 2 && reports.resolveType(first, args[1]) != null
                    ? details(first, config.msg("report-screen-title-" + first, "Report: " + display(first, config)), List.of(), "", "", config) : null;
        }
        // "/report Steve" or "/report Steve broke my house"
        if (!players || !NAME.matcher(args[0]).matches()) return null;
        if (args.length == 1) return about(args[0], "", config);
        return proxy.getPlayer(args[0]).isPresent()
                ? about(args[0], String.join(" ", Arrays.copyOfRange(args, 1, args.length)), config) : types(viewer, config);
    }

    private ChatMenuScreen types(Player viewer, PluginConfig config) {
        List<Button> buttons = new ArrayList<>();
        for (String type : config.reportTypes.keySet()) {
            buttons.add(new Button("&e" + config.msg("report-screen-type-" + type, display(type, config)),
                    config.msg("report-screen-hover-" + type, ""), "report " + type, true));
        }
        if (viewer.hasPermission(config.staffPermission)) {
            buttons.add(new Button("&c" + config.msg("report-screen-open-reports", "Open Reports") + "&7: &f" + reports.getOpenReportsDescending().size(),
                    config.msg("report-screen-hover-open-reports", "&7Staff only. Lists them in chat"), "reports", false));
        }
        return new ChatMenuScreen(config.msg("report-screen-title", "Report"),
                List.of(config.msg("report-screen-what", "&7What do you want to report?")), buttons, "", "");
    }

    private ChatMenuScreen players(Player viewer, PluginConfig config) {
        List<Button> buttons = new ArrayList<>();
        proxy.getAllPlayers().stream().filter(p -> !p.getUniqueId().equals(viewer.getUniqueId()))
                .sorted(Comparator.comparing(Player::getUsername, String.CASE_INSENSITIVE_ORDER)).limit(MAX_PLAYERS)
                .forEach(p -> buttons.add(new Button("&f" + p.getUsername(),
                        p.getCurrentServer().map(s -> "&7On " + s.getServerInfo().getName()).orElse(""), "report @" + p.getUsername(), true)));
        if (buttons.isEmpty()) return typeName(config.msg("report-screen-alone", "&7Nobody else is online right now."), config);
        buttons.add(new Button("&e" + config.msg("report-screen-someone-else", "Someone Else"),
                config.msg("report-screen-hover-someone-else", "&7Type the name of a player who isn't online"),
                "report " + PLAYER + " " + SOMEONE_ELSE, true));
        return new ChatMenuScreen(config.msg("report-screen-title-player", "Report a Player"),
                List.of(config.msg("report-screen-who", "&7Who is it about?")), buttons, "", "");
    }

    private ChatMenuScreen typeName(String notice, PluginConfig config) {
        return new ChatMenuScreen(config.msg("report-screen-title-player", "Report a Player"), notice.isBlank() ? List.of() : List.of(notice),
                List.of(new Button("&a" + config.msg("report-screen-next", "Next"), "", "report @%context%", true)),
                config.msg("report-screen-name-box", "Player name"), "");
    }

    private ChatMenuScreen about(String name, String typed, PluginConfig config) {
        String known = proxy.getPlayer(name).map(Player::getUsername).orElse(null);
        List<String> notice = known != null ? List.of()
                : List.of(config.msg("report-screen-offline", "&e%player% isn't online right now, so check the spelling.").replace("%player%", name));
        String shown = known == null ? name : known;
        return details(PLAYER, config.msg("report-screen-title-about", "Report %player%").replace("%player%", shown), notice, shown + " ", typed, config);
    }

    /** The last screen: a box for what happened and a button per category, which sends the report. */
    private ChatMenuScreen details(String type, String title, List<String> notice, String target, String typed, PluginConfig config) {
        List<String> info = new ArrayList<>(notice);
        info.add(config.msg("report-screen-send", "&7Fill in the box, then pick a reason to send it. Only staff see reports."));
        List<Button> buttons = new ArrayList<>();
        config.reportTypes.get(type).categories.forEach((id, label) -> buttons.add(new Button("&a" + label,
                config.msg("report-screen-hover-" + type + "-" + id, ""), "report " + type + " " + id + " " + target + "%context%", false)));
        return new ChatMenuScreen(title, info, buttons, config.msg("report-screen-details-box", "What happened?"), typed);
    }

    private static String display(String type, PluginConfig config) {
        String display = config.reportTypes.get(type).display;
        return display == null || display.isBlank() ? type : display;
    }
}
