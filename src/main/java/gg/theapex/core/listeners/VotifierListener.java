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
                // Defer personal rewards if player is currently in combat
                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                    plugin.getVoteManager().deferVoteReward(player.getUniqueId());
                    player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&b&lVOTE &8» &7Thanks for voting! &cYou are in combat &8— rewards will be delivered once you leave combat."));
                    broadcastVote(player.getName());
                } else {
                    giveRewards(player);
                    broadcastVote(player.getName());
                }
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
            double money = plugin.getConfig().getDouble("vote.rewards.money", 400) * multiplier;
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
            plugin.getVoteManager().sendVoteRewardSummary(player, money, keys, totalXp, 0, doubleVotesActive);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);

        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "An error occurred with your vote rewards. Please contact an admin.");
            plugin.getLogger().severe("[VOTE] Reward failure for " + player.getName() + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void broadcastVote(String playerName) {
        Bukkit.broadcastMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                "&b&lVOTE &8» &f" + playerName + " &7voted! &8(&7/vote&8)"));
    }
}
