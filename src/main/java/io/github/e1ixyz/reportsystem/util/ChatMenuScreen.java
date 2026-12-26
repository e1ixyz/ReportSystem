package io.github.e1ixyz.reportsystem.util;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * A one-section menu for ChatMenu (2.7+) on the player's backend to draw. The layout matches ChatMenu's ProxyMenus.
 * {@code input} names the text box, shown when a button's command contains %context%; {@code typed} is what it starts with.
 */
public record ChatMenuScreen(String title, List<String> info, List<Button> buttons, String input, String typed) {
    private static final MinecraftChannelIdentifier CHANNEL = MinecraftChannelIdentifier.from("chatmenu:menu");
    private static final int ON_PROXY = 1;
    private static final int OPENS_MENU = 2;
    /** Backends drop the connection above 32767 bytes. */
    private static final int MAX_BYTES = 30_000;

    /** {@code opensMenu}: the command answers with another screen, so this one stays up until then and Back returns to it. */
    public record Button(String label, String hover, String command, boolean opensMenu) {}

    /** False if it couldn't be sent, so the caller can fall back to chat. */
    public boolean sendTo(Player player) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF("report");
            out.writeUTF(title);
            out.writeInt(0); // body lines; the section's info lines are used instead because they're wider
            out.writeInt(1);
            out.writeUTF("");
            out.writeInt(info.size());
            for (String line : info) out.writeUTF(line);
            out.writeInt(buttons.size());
            for (Button button : buttons) {
                out.writeUTF(button.label());
                out.writeUTF(button.hover());
                out.writeByte(button.opensMenu() ? ON_PROXY | OPENS_MENU : ON_PROXY);
                out.writeUTF(button.command());
            }
            out.writeUTF(input);
            out.writeUTF(typed);
        } catch (IOException ex) {
            return false;
        }
        return bytes.size() <= MAX_BYTES
                && player.getCurrentServer().map(server -> server.sendPluginMessage(CHANNEL, bytes.toByteArray())).orElse(false);
    }
}
