package gg.theapex.core.listeners;

import com.vexsoftware.votifier.model.Vote;
import com.vexsoftware.votifier.model.VotifierEvent;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.concurrent.ThreadLocalRandom;

public class VotifierListener implements Listener {

    private final ApexCore plugin;

    public VotifierListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onVote(VotifierEvent event) {
        Vote vote = event.getVote();
        String username = vote.getUsername();

        // Handle vote on main thread (Votifier event is async)
        Bukkit.getScheduler().runTask(plugin, () -> {

            // Global party progress (Always counts)
            plugin.getVoteManager().processVoteParty();

            Player player = Bukkit.getPlayerExact(username);

            if (player != null && player.isOnline()) {
                giveRewards(player);
                broadcastVote(player.getName(), vote.getServiceName());
            } else {
                plugin.getVoteManager().queueOfflineReward(username);
                plugin.getLogger().info("[VOTE] Queued reward for offline player: " + username);
            }
        });
    }

    /**
     * Called by this listener (online) AND VoteManager (offline-login)
     */
    public void giveRewards(Player player) {
        try {
            // Check config directly every time rewards are given
            boolean doubleVotesActive = plugin.getConfig().getBoolean("settings.double-vote-rewards", false);
            int multiplier = doubleVotesActive ? 2 : 1;

            // 1. Money
            double money = 100 * multiplier;
            if (plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().deposit(player, money);
            }

            // 2. Keys
            int keys = 1 * multiplier;
            if (plugin.getCrateManager() != null) {
                plugin.getCrateManager().giveKey(player, "vote", keys);
            }

            // 3. XP
            int baseXp = ThreadLocalRandom.current().nextInt(105, 305);
            int totalXp = baseXp * multiplier;
            plugin.getPlayerDataManager().addApexXp(player, totalXp);

            // 4. Quest Progress
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().onVote(player);
            }

            // 5. User Feedback
            sendPersonalMessage(player, money, keys, totalXp, doubleVotesActive);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);

        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "An error occurred with your vote rewards. Please contact an admin.");
            plugin.getLogger().severe("[VOTE] Reward failure for " + player.getName() + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void sendPersonalMessage(Player player, double money, int keys, int xp, boolean doubleActive) {
        player.sendMessage(" ");
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&d&lVOTE RECEIVED!"));

        if (doubleActive) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&e&lDOUBLE REWARDS ACTIVE"));
        }

        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7+ &a$" + money));
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7+ &e" + keys + " Vote Keys"));
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7+ &b" + xp + " APEX XP"));
        player.sendMessage(" ");
    }

    private void broadcastVote(String playerName, String serviceName) {
        String service = (serviceName == null || serviceName.isEmpty()) ? "Unknown" : serviceName;
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&b&lVOTE &8» &f" + playerName + " &7voted and received &d&l$100 + 1 Vote Key&7! &7(&d/vote&7)"));
    }
}
