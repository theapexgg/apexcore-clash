package gg.theapex.core.managers;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NicknameManager {

    private final Map<UUID, String> nickByPlayer = new ConcurrentHashMap<>();

    public boolean hasNick(Player player) {
        return player != null && nickByPlayer.containsKey(player.getUniqueId());
    }

    public String getDisplayName(Player player) {
        if (player == null) return "Unknown";
        String nick = nickByPlayer.get(player.getUniqueId());
        return (nick == null || nick.trim().isEmpty()) ? player.getName() : nick;
    }

    public void setNick(Player player, String nick) {
        if (player == null) return;
        String clean = ChatColor.stripColor(nick == null ? "" : nick).trim();
        if (clean.isEmpty()) {
            clearNick(player);
            return;
        }
        nickByPlayer.put(player.getUniqueId(), clean);
        player.setDisplayName(clean);
        player.setPlayerListName(clean);
    }

    public void clearNick(Player player) {
        if (player == null) return;
        nickByPlayer.remove(player.getUniqueId());
        player.setDisplayName(player.getName());
        player.setPlayerListName(player.getName());
    }
}
