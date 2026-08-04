package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import gg.theapex.core.ApexCore;
import gg.theapex.core.economy.ApexEconomy;
import gg.theapex.core.utils.ChatUtil;
import net.milkbowl.vault.economy.Economy;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orchestrates a full map/season wipe for {@code /apexcore seasonreset confirm}.
 */
public class SeasonResetManager {

    private static final Pattern RECLAIM_MAP_SUFFIX = Pattern.compile("^(.*-)(\\d+)$");

    private final ApexCore plugin;

    public SeasonResetManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static final class ResetReport {
        public long removedPlayers;
        public long removedClans;
        public long removedAuctions;
        public long removedInvBackups;
        public String reclaimMapIdBefore;
        public String reclaimMapIdAfter;
        public int pendingEventKeysCleared;
        public int pendingMoneyPouchesCleared;
        public int playersKicked;
        public boolean usedNativeEconomy;

        public String summary() {
            return "players=" + removedPlayers
                    + " clans=" + removedClans
                    + " auctions=" + removedAuctions
                    + " invBackups=" + removedInvBackups
                    + " reclaim=" + reclaimMapIdBefore + "->" + reclaimMapIdAfter
                    + " eventKeys=" + pendingEventKeysCleared
                    + " moneyPouches=" + pendingMoneyPouchesCleared
                    + " kicked=" + playersKicked;
        }
    }

    public void preview(CommandSender sender) {
        double startBal = plugin.getConfig().getDouble("economy.season-reset-starting-balance", 150.0);
        String currentMapId = plugin.getConfig().getString("reclaim.map-id", "map-1").trim();
        String nextMapId = bumpReclaimMapId(currentMapId);
        boolean nativeEco = plugin.getApexEconomy() != null && plugin.getEconomy() == plugin.getApexEconomy();

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lAPEX CORE &8» &cSeason reset preview"));
        sender.sendMessage(ChatUtil.color("&7This will permanently delete:"));
        sender.sendMessage(ChatUtil.color("  &8- &fMongoDB &7collections: &fplayers&7, &fclans&7, &fauctions&7,"));
        sender.sendMessage(ChatUtil.color("    &finventory_backups"));
        sender.sendMessage(ChatUtil.color("  &8- &7In-memory caches, &fbounties.json&7, &fshop-stock.yml&7,"));
        sender.sendMessage(ChatUtil.color("    &fgifts.yml&7, clan war season config, quests week baseline"));
        sender.sendMessage(ChatUtil.color("  &8- &7Lottery tickets/pot, vote party counter, pending queues"));
        sender.sendMessage(ChatUtil.color("  &8- &7Virtual crate keys &8+ &7personal vault storage (Mongo players wipe)"));
        sender.sendMessage(ChatUtil.color("&7Post-reset player rules:"));
        sender.sendMessage(ChatUtil.color("  &8- &7Everyone starts at &a$" + formatBalance(startBal)));
        sender.sendMessage(ChatUtil.color("  &8- &7Veterans: welcome back, &fno&7 starter kit"));
        sender.sendMessage(ChatUtil.color("  &8- &7True first-timers: starter kit + welcome broadcast"));
        sender.sendMessage(ChatUtil.color("  &8- &7Stale physical crate keys stripped on veteran rejoin"));
        if (nativeEco) {
            sender.sendMessage(ChatUtil.color("  &8- &7ApexEconomy balances reset (online + offline cache)"));
        } else {
            sender.sendMessage(ChatUtil.color("  &8- &cExternal Vault economy &7— reset balances manually if needed"));
        }
        sender.sendMessage(ChatUtil.color("&7Config auto-change:"));
        sender.sendMessage(ChatUtil.color("  &8- &freclaim.map-id &7&8: &f" + currentMapId + " &7→ &a" + nextMapId));
        sender.sendMessage(ChatUtil.color("&7Manual reminder:"));
        sender.sendMessage(ChatUtil.color("  &8- &7Update &fseason.map-end-date &7and &fseason.map-end-label"));
        sender.sendMessage(ChatUtil.color("&7&oPreserved: &7punishments, alt/IP tracking, kill/death history"));
        sender.sendMessage(ChatUtil.color("&eRun: &f/apexcore seasonreset confirm"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    public boolean canExecute() {
        return plugin.getMongoManager() != null
                && plugin.getMongoManager().getPlayerCollection() != null;
    }

    public void execute(CommandSender sender) {
        if (!canExecute()) {
            sender.sendMessage(ChatUtil.color("&cMongoDB is not connected — aborting."));
            return;
        }

        sender.sendMessage(ChatUtil.color("&6&lAPEX &8» &7Season reset started…"));
        plugin.setMongoWritesSuspended(true);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long removedPlayers = 0, removedClans = 0, removedAuctions = 0, removedInvBackups = 0;
            Exception err = null;
            try {
                Document all = new Document();
                MongoCollection<Document> players = plugin.getMongoManager().getPlayerCollection();
                MongoCollection<Document> clans = plugin.getMongoManager().getClanCollection();
                MongoCollection<Document> auctions = plugin.getMongoManager().getAuctionCollection();
                MongoCollection<Document> invBack = plugin.getMongoManager().getInventoryCollection();

                if (players != null) removedPlayers = players.deleteMany(all).getDeletedCount();
                if (clans != null) removedClans = clans.deleteMany(all).getDeletedCount();
                if (auctions != null) removedAuctions = auctions.deleteMany(all).getDeletedCount();
                if (invBack != null) removedInvBackups = invBack.deleteMany(all).getDeletedCount();
            } catch (Exception e) {
                err = e;
                plugin.getLogger().severe("[SeasonReset] Mongo wipe failed: " + e.getMessage());
            }

            final long fP = removedPlayers, fC = removedClans, fA = removedAuctions, fI = removedInvBackups;
            final Exception fe = err;

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (fe != null) {
                    plugin.setMongoWritesSuspended(false);
                    sender.sendMessage(ChatUtil.color("&cSeason reset failed — see console. Mongo writes re-enabled."));
                    return;
                }

                ResetReport report = new ResetReport();
                report.removedPlayers = fP;
                report.removedClans = fC;
                report.removedAuctions = fA;
                report.removedInvBackups = fI;

                try {
                    applyLocalReset(report);
                    resetOnlinePlayers(report);
                    bumpReclaimMapIdConfig(report);

                    plugin.getLogger().warning("[SeasonReset] Completed — " + report.summary());
                    sendCompletion(sender, report);
                } finally {
                    plugin.setMongoWritesSuspended(false);
                }
            });
        });
    }

    private void applyLocalReset(ResetReport report) {
        if (plugin.getPlayerDataManager() != null) {
            plugin.getPlayerDataManager().clearAllLocalCachesForSeasonReset();
        }
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().resetForNewMapSeason();
        }
        if (plugin.getClanManager() != null) {
            plugin.getClanManager().clearAllCachesForSeasonReset();
        }
        if (plugin.getAuctionManager() != null) {
            plugin.getAuctionManager().clearAllForSeasonReset();
        }
        if (plugin.getBountyManager() != null) {
            plugin.getBountyManager().clearAllForSeasonReset();
        }
        if (plugin.getShopManager() != null) {
            plugin.getShopManager().clearAllStockForSeasonReset();
        }
        if (plugin.getGiftManager() != null) {
            plugin.getGiftManager().clearAllStoredGifts();
        }
        if (plugin.getStatsManager() != null) {
            plugin.getStatsManager().clearForSeasonReset();
        }
        if (plugin.getLeaderboardManager() != null) {
            plugin.getLeaderboardManager().clearCachedLeaderboards();
        }
        if (plugin.getClanWarManager() != null) {
            plugin.getClanWarManager().hardResetForNewMapSeason();
        }
        if (plugin.getLotteryManager() != null) {
            plugin.getLotteryManager().resetForMapSeason();
        }
        if (plugin.getBalanceTopManager() != null) {
            plugin.getBalanceTopManager().clearCachedTop();
        }
        ClanTopCache.clearStaticTop();

        ApexEconomy apexEconomy = plugin.getApexEconomy();
        if (apexEconomy != null) {
            apexEconomy.clearForSeasonReset();
            report.usedNativeEconomy = true;
        }

        if (plugin.getEventManager() != null) {
            report.pendingEventKeysCleared = plugin.getEventManager().clearAllPendingEventKeys();
        }
        if (plugin.getMoneyPouchManager() != null) {
            report.pendingMoneyPouchesCleared = plugin.getMoneyPouchManager().clearAllPending();
        }
        if (plugin.getVoteManager() != null) {
            plugin.getVoteManager().resetForSeasonReset();
        }
        if (plugin.getDuelManager() != null) {
            plugin.getDuelManager().clearAllPendingSpawnReturns();
        }
    }

    private void resetOnlinePlayers(ResetReport report) {
        double startBal = plugin.getConfig().getDouble("economy.season-reset-starting-balance", 150.0);
        Economy eco = plugin.getEconomy();
        List<Player> online = new ArrayList<Player>(Bukkit.getOnlinePlayers());
        CrateManager crateManager = plugin.getCrateManager();

        for (Player p : online) {
            if (eco != null) {
                double bal = eco.getBalance(p);
                if (bal > 0.0) eco.withdrawPlayer(p, bal);
                if (startBal > 0.0) eco.depositPlayer(p, startBal);
            }
            if (crateManager != null && crateManager.useVirtualKeys()) {
                crateManager.forfeitPhysicalKeys(p);
            }
            p.getInventory().clear();
            p.getEnderChest().clear();
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.kickPlayer(ChatUtil.color("&6The Apex &8» &7Map season reset. Please rejoin."));
            report.playersKicked++;
        }
    }

    private void bumpReclaimMapIdConfig(ResetReport report) {
        report.reclaimMapIdBefore = plugin.getConfig().getString("reclaim.map-id", "map-1").trim();
        report.reclaimMapIdAfter = bumpReclaimMapId(report.reclaimMapIdBefore);
        plugin.getConfig().set("reclaim.map-id", report.reclaimMapIdAfter);
        plugin.saveConfig();
    }

    public static String bumpReclaimMapId(String current) {
        if (current == null || current.trim().isEmpty()) return "map-2";
        String trimmed = current.trim();
        Matcher matcher = RECLAIM_MAP_SUFFIX.matcher(trimmed);
        if (matcher.matches()) {
            int n = Integer.parseInt(matcher.group(2));
            return matcher.group(1) + (n + 1);
        }
        return trimmed + "-2";
    }

    private void sendCompletion(CommandSender sender, ResetReport report) {
        sender.sendMessage(ChatUtil.color("&aSeason reset complete."));
        sender.sendMessage(ChatUtil.color("&7Mongo removed: &f" + report.removedPlayers
                + "&7/&f" + report.removedClans
                + "&7/&f" + report.removedAuctions
                + "&7/&f" + report.removedInvBackups));
        sender.sendMessage(ChatUtil.color("&7Reclaim map: &f" + report.reclaimMapIdBefore
                + " &7→ &a" + report.reclaimMapIdAfter));
        sender.sendMessage(ChatUtil.color("&7Queues cleared: &feventKeys=" + report.pendingEventKeysCleared
                + "&7, &fmoneyPouches=" + report.pendingMoneyPouchesCleared));
        sender.sendMessage(ChatUtil.color("&7Players kicked: &f" + report.playersKicked));
        if (report.usedNativeEconomy) {
            sender.sendMessage(ChatUtil.color("&7Economy: &aApexEconomy cache cleared"));
        }
        sender.sendMessage(ChatUtil.color("&eReminder: &7update &fseason.map-end-date &7and &fseason.map-end-label"));
    }

    private static String formatBalance(double amount) {
        return String.format(Locale.US, "%,.0f", amount);
    }
}
