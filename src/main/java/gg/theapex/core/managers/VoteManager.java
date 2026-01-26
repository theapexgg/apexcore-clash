package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import java.util.HashSet;
import java.util.Set;

public class VoteManager {

    private final ApexCore plugin;
    private final Set<String> pendingRewards = new HashSet<>();

    // Vote Party Counter
    private int partyVotes;

    public VoteManager(ApexCore plugin) {
        this.plugin = plugin;

        // Load persistent votes from config on startup so we don't reset on restart
        this.partyVotes = plugin.getConfig().getInt("data.vote-party", 0);

        plugin.getLogger().info("[VOTE] VoteManager initialized - Party at: " + partyVotes + "/50");
    }

    /**
     * Call this whenever a valid vote is received.
     * Handles the counter, saving, and the 50-vote reward.
     */
    public void processVoteParty() {
        this.partyVotes++;

        // 1. Save immediately to prevent data loss on crash
        plugin.getConfig().set("data.vote-party", this.partyVotes);
        plugin.saveConfig();

        // 2. Broadcast progress (optional polish, every 10 votes)
        if (this.partyVotes % 10 == 0 && this.partyVotes != 50) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lVOTE PARTY &8» &e" + this.partyVotes + "&7/&e500 &7votes reached!"));
        }

        // 3. Check for goal
        if (this.partyVotes >= 50) {
            triggerVoteParty();
        }
    }

    private void triggerVoteParty() {
        // Reset and Save
        this.partyVotes = 0;
        plugin.getConfig().set("data.vote-party", 0);
        plugin.saveConfig();

        // Broadcast
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lVOTE PARTY &8» &a&lGOAL REACHED! &fAll online players received a &eVote Key&f!"));

        // Give Rewards to all online players
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.getCrateManager().giveKey(player, "vote", 1);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1.0f, 0.5f);
            player.sendMessage(ChatColor.GREEN + "You received a Vote Key from the VoteParty!");
        }
    }

    public int getPartyVotes() {
        return partyVotes;
    }

    // --- Existing Offline/Pending Logic Below ---

    public void queueOfflineReward(String username) {
        pendingRewards.add(username.toLowerCase());
    }

    public void checkPending(Player player) {
        if (pendingRewards.remove(player.getName().toLowerCase())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    giveRewards(player);
                    broadcastVote(player.getName());
                }
            }, 40L); // 2s delay after login
        }
    }

    private void giveRewards(Player player) {
        try {
            plugin.getEconomyManager().deposit(player, 150);
            player.sendMessage(ChatColor.GOLD + "Thanks for voting! You have received double rewards!");
            player.sendMessage(ChatColor.GREEN + " +$15s + 2 Vote Keys");
            plugin.getCrateManager().giveKey(player, "vote", 2);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "Vote recorded but rewards failed.");
            plugin.getLogger().severe("[VOTE] Reward failure: " + e.getMessage());
        }
    }

    private void broadcastVote(String playerName) {
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&a" + playerName + " &7has voted and received rewards! &e/vote"));
    }
}
