package io.github.e1ixyz.reportsystem.util;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;

import java.util.Comparator;
import java.util.List;

/** What the network's other proxy plugins know about players. Without them everybody and every server is shown. */
public final class Others {

    private Others() {}

    /** Everyone online this player may know about, by name. Leaves out themselves and who's vanished. */
    public static List<Player> online(ProxyServer proxy, Player viewer) {
        return proxy.getAllPlayers().stream().filter(p -> !p.equals(viewer) && ask(proxy, "serverbridgeproxy", new Class<?>[]{Player.class, Player.class}, viewer, p))
                .sorted(Comparator.comparing(Player::getUsername, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Someone by name, or null when they're offline or this player shouldn't know that they aren't. */
    public static Player find(ProxyServer proxy, Player viewer, String name) {
        return proxy.getPlayer(name).filter(p -> ask(proxy, "serverbridgeproxy", new Class<?>[]{Player.class, Player.class}, viewer, p)).orElse(null);
    }

    /** Names to complete a command with. The console gets everybody's. */
    public static List<String> names(ProxyServer proxy, CommandSource viewer) {
        return (viewer instanceof Player player ? online(proxy, player) : List.copyOf(proxy.getAllPlayers())).stream().map(Player::getUsername).toList();
    }

    /** Where someone is, or null if this player shouldn't hear of that server. */
    public static String server(ProxyServer proxy, Player viewer, Player of) {
        String name = of.getCurrentServer().map(s -> s.getServerInfo().getName()).orElse(null);
        return name != null && ask(proxy, "servermanager", new Class<?>[]{CommandSource.class, String.class}, viewer, name) ? name : null;
    }

    private static boolean ask(ProxyServer proxy, String plugin, Class<?>[] types, Object... args) {
        Object instance = proxy.getPluginManager().getPlugin(plugin).flatMap(c -> c.getInstance()).orElse(null);
        if (instance == null) return true;
        try {
            return !Boolean.FALSE.equals(instance.getClass().getMethod("canSee", types).invoke(instance, args));
        } catch (ReflectiveOperationException ex) {
            return true; // an older version
        }
    }
}
