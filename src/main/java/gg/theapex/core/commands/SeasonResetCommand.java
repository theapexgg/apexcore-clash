package gg.theapex.core.commands;

import com.mongodb.client.MongoCollection;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ClanTopCache;
import gg.theapex.core.utils.ChatUtil;
import net.milkbowl.vault.economy.Economy;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /apexcore seasonreset       — show what will happen (requires confirm)
 * /apexcore seasonreset confirm — wipe ApexCore Mongo + local state (Map / season reset)
 */
public class SeasonResetCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    private final ApexCore plugin;

    public SeasonResetCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 1 || !"seasonreset".equalsIgnoreCase(args[0])) {
            sendUsage(sender);
            return true;
        }

        if (args.length < 2 || !"confirm".equalsIgnoreCase(args[1])) {
            sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
            sender.sendMessage(ChatUtil.color("&6&lAPEX CORE &8» &cSeason reset"));
            sender.sendMessage(ChatUtil.color("&7This will permanently delete:"));
            sender.sendMessage(ChatUtil.color("  &8- &fMongoDB &7collections: &fplayers&7, &fclans&7, &fauctions&7,"));
            sender.sendMessage(ChatUtil.color("    &finventory_backups"));
            sender.sendMessage(ChatUtil.color("  &8- &7In-memory caches, &fbounties.json&7, &fshop-stock.yml&7,"));
            sender.sendMessage(ChatUtil.color("    &fgifts.yml&7, clan war season config, quests week baseline"));
            sender.sendMessage(ChatUtil.color("  &8- &7Resets lottery tickets/pot (runtime)"));
            sender.sendMessage(ChatUtil.color("&7&oPunishments Mongo collection is &lNOT&7&o cleared."));
            sender.sendMessage(ChatUtil.color("&7Offline &fVault &7balances are &onot&7 reset — clear your"));
            sender.sendMessage(ChatUtil.color("&e economy plugin &7data or use its bulk reset if needed."));
            sender.sendMessage(ChatUtil.color("&eRun: &f/apexcore seasonreset confirm"));
            sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
            return true;
        }

        if (plugin.getMongoManager() == null
                || plugin.getMongoManager().getPlayerCollection() == null) {
            sender.sendMessage(ChatUtil.color("&cMongoDB is not connected — aborting."));
            return true;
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

                try {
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

                    double startBal = plugin.getConfig().getDouble("economy.season-reset-starting-balance", 0.0);
                    Economy eco = plugin.getEconomy();
                    List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
                    for (Player p : online) {
                        if (eco != null) {
                            double bal = eco.getBalance(p);
                            if (bal > 0.0) eco.withdrawPlayer(p, bal);
                            if (startBal > 0.0) eco.depositPlayer(p, startBal);
                        }
                        p.getInventory().clear();
                        p.getEnderChest().clear();
                        p.setHealth(p.getMaxHealth());
                        p.setFoodLevel(20);
                        p.kickPlayer(ChatUtil.color("&6The Apex &8» &7Map season reset. Please rejoin."));
                    }

                    plugin.getLogger().warning("[SeasonReset] Completed — removed Mongo docs: players="
                            + fP + " clans=" + fC + " auctions=" + fA + " inventory_backups=" + fI);

                    sender.sendMessage(ChatUtil.color("&aSeason reset complete. &7Mongo removed: &f" + fP
                            + "&7/&f" + fC + "&7/&f" + fA + "&7/&f" + fI
                            + "&7. &eAll players were kicked."));
                } finally {
                    plugin.setMongoWritesSuspended(false);
                }
            });
        });

        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset &8— &7Preview map/season wipe"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset confirm &8— &cExecute wipe"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();

        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            if ("seasonreset".startsWith(p)) out.add("seasonreset");
            return out;
        }
        if (args.length == 2 && "seasonreset".equalsIgnoreCase(args[0])) {
            String p = args[1].toLowerCase(Locale.ROOT);
            if ("confirm".startsWith(p)) out.add("confirm");
            return out;
        }
        return Collections.emptyList();
    }
}
