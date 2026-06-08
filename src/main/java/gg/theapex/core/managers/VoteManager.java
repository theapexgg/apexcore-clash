package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.configuration.ConfigurationSection;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.time.YearMonth;

public class VoteManager {

    private final ApexCore plugin;
    private final Set<String> pendingRewards = new HashSet<>();

    /** Players who voted while in combat — rewards delivered when tag expires. */
    private final Set<UUID> combatDeferredRewards = ConcurrentHashMap.newKeySet();

    // Vote Party Counter
    private int partyVotes;

    public VoteManager(ApexCore plugin) {
        this.plugin = plugin;

        // Load persistent votes from config on startup so we don't reset on restart
        this.partyVotes = plugin.getConfig().getInt("data.vote-party", 0);
        ensureMonthlyVotePeriod();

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
                    "&6&lVOTE PARTY &8» &e" + this.partyVotes + "&7/&e50 &7votes reached!"));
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

    /** Called by VotifierListener when the player is online but in combat. */
    public void deferVoteReward(UUID uuid) {
        combatDeferredRewards.add(uuid);
    }

    /** Called by CombatManager when a player's combat tag expires. */
    public void deliverDeferredVoteRewards(Player player) {
        if (combatDeferredRewards.remove(player.getUniqueId())) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lVOTE &8» &7You left combat — your vote rewards have been delivered!"));
            giveRewards(player);
            broadcastVote(player.getName());
        }
    }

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

    public void giveRewards(Player player) {
        try {
            boolean doubleVotesActive = plugin.getConfig().getBoolean("settings.double-vote-rewards", false);
            int multiplier = doubleVotesActive ? 2 : 1;

            int clanPoints = 10 * multiplier;
            int clanPointsGranted = 0;
            if (plugin.getClanManager() != null) {
                Clan clan = plugin.getClanManager().getClanByPlayer(player);
                if (clan != null) {
                    plugin.getClanManager().addCompetitivePoints(clan, clanPoints, true);
                    clanPointsGranted = clanPoints;
                }
            }

            double money = plugin.getConfig().getDouble("vote.rewards.money", 400) * multiplier;
            if (plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().deposit(player, money);
            }

            int keys = 1 * multiplier;
            if (plugin.getCrateManager() != null) {
                plugin.getCrateManager().giveKey(player, "vote", keys);
            }

            int baseXp = ThreadLocalRandom.current().nextInt(105, 305);
            int totalXp = baseXp * multiplier;
            plugin.getPlayerDataManager().addApexXp(player, totalXp);

            int mobMin = plugin.getConfig().getInt("vote.rewards.mobcoins-min", 50);
            int mobMax = plugin.getConfig().getInt("vote.rewards.mobcoins-max", 100);
            if (mobMax < mobMin) mobMax = mobMin;
            int baseMobCoins = mobMin >= mobMax
                    ? mobMin
                    : ThreadLocalRandom.current().nextInt(mobMin, mobMax + 1);
            int mobCoins = baseMobCoins * multiplier;
            if (mobCoins > 0 && plugin.getMobCoinManager() != null) {
                plugin.getMobCoinManager().addMobCoins(player, mobCoins);
            }

            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().onVote(player);
            }

            recordMonthlyVote(player);

            sendVoteRewardSummary(player, money, keys, totalXp, mobCoins, clanPointsGranted, doubleVotesActive);
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        } catch (Exception e) {
            player.sendMessage(ChatColor.RED + "An error occurred with your vote rewards. Please contact an admin.");
            plugin.getLogger().severe("[VOTE] Reward failure for " + player.getName() + ": " + e.getMessage());
        }
    }

    /**
     * Single compact message block for vote rewards (personal to {@code player}).
     *
     * @param clanPointsAwarded clan points actually granted this vote ({@code 0} if not in a clan)
     */
    public void sendVoteRewardSummary(Player player, double money, int keys, int xp, int mobCoins, int clanPointsAwarded, boolean doubleActive) {
        String moneyStr = String.format(Locale.US, "%,.2f", money);
        String keyWord = keys == 1 ? "vote key" : "vote keys";
        StringBuilder line = new StringBuilder();
        line.append("&a$").append(moneyStr);
        line.append("&7 · &e").append(keys).append(" ").append(keyWord);
        line.append("&7 · &b").append(xp).append(" Apex XP");
        if (mobCoins > 0) {
            line.append("&7 · &6").append(mobCoins).append(" MobCoins");
        }
        if (clanPointsAwarded > 0) {
            line.append("&7 · &6+").append(clanPointsAwarded).append(" clan pts");
        }
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("  &d&lVOTE &8— &fThanks for supporting the server"));
        player.sendMessage(ChatUtil.color("  " + line));
        if (doubleActive) {
            player.sendMessage(ChatUtil.color("  &e✦ &7Double vote rewards applied"));
        }
        player.sendMessage("");
    }

    public void broadcastVote(String playerName) {
        Bukkit.broadcastMessage(ChatUtil.color(
                "&b&lVOTE &8» &f" + playerName + " &7voted! &8(&7/vote&8)"));
    }

    public void recordMonthlyVote(Player player) {
        if (player == null) return;
        ensureMonthlyVotePeriod();
        String base = "data.monthly-votes.players." + player.getUniqueId();
        int current = plugin.getConfig().getInt(base + ".count", 0);
        plugin.getConfig().set(base + ".name", player.getName());
        plugin.getConfig().set(base + ".count", current + 1);
        plugin.saveConfig();
    }

    public void ensureMonthlyVotePeriod() {
        String currentMonth = YearMonth.now().toString();
        String storedMonth = plugin.getConfig().getString("data.monthly-votes.month", "");
        if (!currentMonth.equals(storedMonth)) {
            plugin.getConfig().set("data.monthly-votes.month", currentMonth);
            plugin.getConfig().set("data.monthly-votes.players", null);
            plugin.saveConfig();
        }
    }

    public String getCurrentVoteMonth() {
        ensureMonthlyVotePeriod();
        return plugin.getConfig().getString("data.monthly-votes.month", YearMonth.now().toString());
    }

    public int getMonthlyVotes(Player player) {
        if (player == null) return 0;
        ensureMonthlyVotePeriod();
        return plugin.getConfig().getInt("data.monthly-votes.players." + player.getUniqueId() + ".count", 0);
    }

    public List<MonthlyVoteEntry> getTopMonthlyVotes(int limit) {
        ensureMonthlyVotePeriod();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("data.monthly-votes.players");
        if (section == null) return Collections.emptyList();

        List<MonthlyVoteEntry> entries = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            String path = "data.monthly-votes.players." + key;
            String name = plugin.getConfig().getString(path + ".name", key);
            int count = plugin.getConfig().getInt(path + ".count", 0);
            if (count > 0) entries.add(new MonthlyVoteEntry(name, count));
        }
        entries.sort(new Comparator<MonthlyVoteEntry>() {
            @Override public int compare(MonthlyVoteEntry a, MonthlyVoteEntry b) {
                return Integer.compare(b.getVotes(), a.getVotes());
            }
        });
        if (entries.size() > limit) {
            return new ArrayList<>(entries.subList(0, limit));
        }
        return entries;
    }

    public List<String> getVoteLinks() {
        List<String> links = plugin.getConfig().getStringList("vote.links");
        if (links != null && !links.isEmpty()) return links;

        List<String> fallback = new ArrayList<>();
        fallback.add("https://topminecraftservers.org/server/42570");
        fallback.add("https://minecraftservers.org/server/682214");
        fallback.add("https://minecraft.buzz/server/18480");
        fallback.add("https://minecraft-mp.com/server-s352777");
        fallback.add("https://minecraft-server-list.com/server/520717/vote/");
        return fallback;
    }

    public static final class MonthlyVoteEntry {
        private final String name;
        private final int votes;

        public MonthlyVoteEntry(String name, int votes) {
            this.name = name;
            this.votes = votes;
        }

        public String getName() { return name; }
        public int getVotes() { return votes; }
    }
}
