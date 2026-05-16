package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffChatManager {

    private final ApexCore plugin;
    private final Set<UUID> toggledPlayers = ConcurrentHashMap.newKeySet();

    private static final String PERMISSION = "apex.staff";

    public StaffChatManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isToggled(Player player) {
        return toggledPlayers.contains(player.getUniqueId());
    }

    public void toggle(Player player) {
        if (toggledPlayers.remove(player.getUniqueId())) {
            player.sendMessage(ChatUtil.color("&8[&6SC&8] &7Staff chat &cdisabled&7."));
        } else {
            toggledPlayers.add(player.getUniqueId());
            player.sendMessage(ChatUtil.color("&8[&6SC&8] &7Staff chat &aenabled&7. Messages go to staff only."));
        }
    }

    public void sendStaffMessage(Player sender, String message) {
        String formatted = ChatUtil.color("&8[&6SC&8] &f" + sender.getName() + " &8» &7" + message);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission(PERMISSION)) {
                p.sendMessage(formatted);
                if (!p.equals(sender)) {
                    p.playSound(p.getLocation(), Sound.NOTE_STICKS, 1f, 1.5f);
                }
            }
        }
        Bukkit.getConsoleSender().sendMessage(formatted);
    }
}
