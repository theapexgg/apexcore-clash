package gg.theapex.core.tournament;

import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

public final class TournamentMessages {

    public static final String PREFIX = "&6&lTOURNAMENT &8| ";

    private TournamentMessages() {}

    public static String prefix(String body) {
        return ChatUtil.color(PREFIX + body);
    }

    public static void send(Player p, String body) {
        p.sendMessage(prefix(body));
    }

    public static void send(CommandSender sender, String body) {
        sender.sendMessage(prefix(body));
    }

    public static void error(Player p, String body) {
        p.sendMessage(ChatUtil.color("&c&l! &7" + body));
    }

    public static void announceHost(String modeStr, String prizeKey, String kitName, List<String> prizeLines) {
        BroadcastUtil.frame(
                "&6&lTOURNAMENT &8| &e" + modeStr.toUpperCase(),
                "&7Registration is open.",
                "&7Kit: &f" + kitName + "  &8|  &7Prize: &f" + prizeKey
        );
        for (String line : prizeLines) {
            BroadcastUtil.inline(line.startsWith("&") ? line : "&7" + line);
        }
    }

    public static void announceChampion(String teamName, List<String> prizeLines) {
        BroadcastUtil.frame(
                "&6&lTOURNAMENT CHAMPIONS",
                "&e&l" + teamName
        );
        BroadcastUtil.inline("&7First place prizes:");
        for (String line : prizeLines) {
            BroadcastUtil.inline(line.startsWith("&") ? line : "&7" + line);
        }
    }
}
