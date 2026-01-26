package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.hooks.NametagHook;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;

public class JoinListener implements Listener {

    private final ApexCore plugin;

    public JoinListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        event.setJoinMessage(null);
        player.setMaximumNoDamageTicks(20);

        boolean isFirstJoin = !plugin.getPlayerDataManager().hasPlayedBefore(player.getUniqueId());

        plugin.getPlayerDataManager().loadPlayerAsync(player, () -> {
            if (!player.isOnline()) return;

            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    if (isFirstJoin) {
                        plugin.getKitManager().equipPlayer(player);
                        Bukkit.broadcastMessage("§7§l[§a§l+§7§l] §a" + player.getName());
                        plugin.getPlayerDataManager().setHasPlayedBefore(player.getUniqueId());
                    } else {
                        plugin.getPlayerDataManager().restoreInventoryFromData(player);
                    }

                    updateTabName(player); // Vault prefix

                    // --- NAMETAG SYNC ---
                    Clan clan = plugin.getClanManager().getClanByPlayer(player);
                    NametagHook.update(player, clan); // <--- NEW HOOK

                    // Welcome Message
                    List<String> welcomeLines = plugin.getConfig().getStringList("messages.welcome");
                    for (String line : welcomeLines) {
                        player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                                line.replace("%player%", player.getName())));
                    }

                    plugin.getVoteManager().checkPending(player);
                    plugin.getBardManager().checkBardStatus(player); // Syncs Bard tag if wearing armor

                } catch (Exception ex) {
                    plugin.getLogger().warning("Join error: " + ex.getMessage());
                    ex.printStackTrace();
                }
            });
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        event.setQuitMessage(null);

        if (plugin.getCombatManager().isTagged(player)) {
            // Tag logic
        }

        plugin.getPlayerDataManager().saveInventoryToData(player);
        plugin.getPlayerDataManager().setLastLocation(player.getUniqueId(), player.getLocation());
        plugin.getPlayerDataManager().savePlayer(player.getUniqueId());
    }

    private void updateTabName(Player player) {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) return;
        try {
            net.milkbowl.vault.chat.Chat chat =
                    plugin.getServer().getServicesManager()
                            .getRegistration(net.milkbowl.vault.chat.Chat.class)
                            .getProvider();
            String prefix = chat.getPlayerPrefix(player);
            if (prefix != null && !prefix.isEmpty()) {
                String translated = ChatColor.translateAlternateColorCodes('&', prefix);
                String color = ChatColor.getLastColors(translated);
                player.setPlayerListName(color + player.getName());
            } else {
                player.setPlayerListName(player.getName());
            }
        } catch (Exception e) {
            player.setPlayerListName(player.getName());
        }
    }
}
