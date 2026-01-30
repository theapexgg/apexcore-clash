package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

public class StatsGUI {

    public static final String TITLE = ChatColor.DARK_GRAY + "Statistics";
    private static final DecimalFormat DF = new DecimalFormat("0.00");
    private static final DecimalFormat MONEY_DF = new DecimalFormat("#,###.00");

    private final ApexCore plugin;

    public StatsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player viewer, Player target) {
        PlayerData data = plugin.getPlayerDataManager().getData(target);
        if (data == null) {
            viewer.sendMessage(ChatColor.RED + "Could not load stats for " + target.getName());
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        // --- ROW 1: HEADER (PLAYER SKULL + NAME/RANK) ---
        ItemStack skull = createSkull(target, data);
        inv.setItem(13, skull);

        // --- ROW 2-3: CORE STATS ---
        inv.setItem(20, createPvPStats(data));
        inv.setItem(22, createEventsStats(data));
        inv.setItem(24, createDuelsStats(data));

        // --- ROW 4: PROGRESSION + ECONOMY ---
        inv.setItem(29, createProgressionStats(data));
        inv.setItem(31, createEconomyStats(target, data));
        inv.setItem(33, createStreakStats(data));

        // --- ROW 5: FOOTER ---
        inv.setItem(49, createCloseButton());

        // Fill empty slots with glass pane
        fillEmpty(inv, Material.STAINED_GLASS_PANE, (short) 15);

        viewer.openInventory(inv);
    }

    // ========== SKULL (HEADER) ==========
    private ItemStack createSkull(Player target, PlayerData data) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(target.getName());

        // Display name with rank from LuckPerms
        String rank = getRankDisplay(target);
        meta.setDisplayName(rank + " " + ChatColor.YELLOW + target.getName());

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Viewing statistics for:");
        lore.add(ChatColor.WHITE + target.getName());
        lore.add("");
        lore.add(ChatColor.GOLD + "Level: " + ChatColor.WHITE + data.getLevel());
        lore.add(ChatColor.GRAY + "XP: " + ChatColor.YELLOW + data.getXpIntoCurrentLevel() + "/" + data.getXpForNextLevel());
        lore.add("");

        // Temp rank expiry (if exists)
        String tempExpiry = getTempRankExpiry(target, rank);
        if (tempExpiry != null) {
            lore.add(ChatColor.AQUA + "⏱ Expires: " + ChatColor.WHITE + tempExpiry);
            lore.add("");
        }

        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    // ========== PVP STATS ==========
    private ItemStack createPvPStats(PlayerData data) {
        ItemStack item = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "⚔ Combat Statistics");

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.GRAY + "Kills: " + ChatColor.WHITE + data.getKills());
        lore.add(ChatColor.GRAY + "Deaths: " + ChatColor.WHITE + data.getDeaths());
        lore.add(ChatColor.GRAY + "KDR: " + ChatColor.GOLD + DF.format(data.getKDR()));
        lore.add("");
        lore.add(ChatColor.GRAY + "Current Streak: " + ChatColor.YELLOW + data.getCurrentStreak());
        lore.add(ChatColor.GRAY + "Best Streak: " + ChatColor.AQUA + data.getBestStreak());
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== DUELS ==========
    private ItemStack createDuelsStats(PlayerData data) {
        ItemStack item = new ItemStack(Material.IRON_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.LIGHT_PURPLE + "⚔ Duel Statistics");

        List<String> lore = new ArrayList<>();
        lore.add("");

        int totalDuels = data.getDuelWins() + data.getDuelLosses();
        if (totalDuels == 0) {
            lore.add(ChatColor.GRAY + "No duels played yet");
        } else {
            lore.add(ChatColor.GRAY + "Wins: " + ChatColor.GREEN + data.getDuelWins());
            lore.add(ChatColor.GRAY + "Losses: " + ChatColor.RED + data.getDuelLosses());
            lore.add(ChatColor.GRAY + "Win Rate: " + ChatColor.GOLD + DF.format(data.getDuelWinRate()) + "%");
        }
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== EVENTS ==========
    private ItemStack createEventsStats(PlayerData data) {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "★ Event Statistics");

        List<String> lore = new ArrayList<>();
        lore.add("");

        int totalEvents = data.getTargetKills() + data.getTargetSurvivals();
        if (totalEvents == 0) {
            lore.add(ChatColor.GRAY + "No events participated");
        } else {
            lore.add(ChatColor.GRAY + "Target Kills: " + ChatColor.RED + data.getTargetKills());
            lore.add(ChatColor.GRAY + "Target Wins: " + ChatColor.GREEN + data.getTargetSurvivals());
        }
        lore.add("");
        lore.add(ChatColor.GRAY + "Bounties Claimed: " + ChatColor.YELLOW + data.getBountiesClaimedCount());
        lore.add(ChatColor.GRAY + "Bounty Earned: " + ChatColor.GOLD + "$" + MONEY_DF.format(data.getTotalBountyEarned()));
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== PROGRESSION ==========
    private ItemStack createProgressionStats(PlayerData data) {
        ItemStack item = new ItemStack(Material.EXP_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GREEN + "⚡ Progression");

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.GRAY + "Level: " + ChatColor.GOLD + data.getLevel());
        lore.add(ChatColor.GRAY + "XP: " + ChatColor.YELLOW + data.getXpIntoCurrentLevel() + "/" + data.getXpForNextLevel());
        lore.add("");
        lore.add(ChatColor.translateAlternateColorCodes('&', data.getProgressBar()));
        lore.add(ChatColor.GRAY + "Progress: " + ChatColor.WHITE + data.getProgressPercent());
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== ECONOMY ==========
    private ItemStack createEconomyStats(Player target, PlayerData data) {
        ItemStack item = new ItemStack(Material.EMERALD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "$ Economy & Profile");

        List<String> lore = new ArrayList<>();
        lore.add("");

        double balance = plugin.getEconomyManager().getBalance(target);
        lore.add(ChatColor.GRAY + "Balance: " + ChatColor.GREEN + "$" + MONEY_DF.format(balance));
        lore.add("");

        Clan clan = plugin.getClanManager().getClanByPlayer(target);
        String clanName = (clan != null) ? clan.getName() : ChatColor.DARK_GRAY + "None";
        lore.add(ChatColor.GRAY + "Clan: " + ChatColor.AQUA + clanName);
        lore.add("");

        // Coinflip stats
        int cfTotal = data.getCfWins() + data.getCfLosses();
        if (cfTotal > 0) {
            lore.add(ChatColor.GRAY + "Coinflip Wins: " + ChatColor.GREEN + data.getCfWins());
            lore.add(ChatColor.GRAY + "Coinflip Losses: " + ChatColor.RED + data.getCfLosses());
            lore.add(ChatColor.GRAY + "CF Profit: " + (data.getCfProfit() >= 0 ? ChatColor.GREEN : ChatColor.RED) + "$" + MONEY_DF.format(data.getCfProfit()));
            lore.add("");
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== STREAK STATS ==========
    private ItemStack createStreakStats(PlayerData data) {
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "⚡ Killstreaks");

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.GRAY + "Current Streak: " + ChatColor.YELLOW + data.getCurrentStreak());
        lore.add(ChatColor.GRAY + "Best Streak: " + ChatColor.GOLD + data.getBestStreak());
        lore.add("");

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ========== CLOSE BUTTON ==========
    private ItemStack createCloseButton() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "Close");
        item.setItemMeta(meta);
        return item;
    }

    // ========== LUCKPERMS RANK ==========
    private String getRankDisplay(Player player) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            String highest = PlaceholderAPI.setPlaceholders(player, "%luckperms_highest_group_by_weight%");
            if (highest != null && !highest.isEmpty()) {
                return formatRank(highest);
            }
        }
        return ChatColor.GRAY + "[Player]";
    }

    private String getTempRankExpiry(Player player, String rank) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) return null;

        String groupName = PlaceholderAPI.setPlaceholders(player, "%luckperms_highest_group_by_weight%");
        if (groupName == null || groupName.isEmpty()) return null;

        String expiry = PlaceholderAPI.setPlaceholders(player, "%luckperms_inherited_group_expiry_time_" + groupName + "%");
        if (expiry != null && !expiry.isEmpty() && !expiry.equals(groupName)) {
            return expiry;
        }
        return null;
    }

    private String formatRank(String raw) {
        switch (raw.toLowerCase()) {
            case "vip": return ChatColor.GREEN + "[VIP]";
            case "vip+": return ChatColor.AQUA + "[VIP+]";
            case "mvp": return ChatColor.LIGHT_PURPLE + "[MVP]";
            case "mvp+": return ChatColor.GOLD + "[MVP+]";
            case "owner": return ChatColor.DARK_RED + "[OWNER]";
            case "admin": return ChatColor.RED + "[ADMIN]";
            case "mod": return ChatColor.DARK_GREEN + "[MOD]";
            default: return ChatColor.GRAY + "[" + raw.toUpperCase() + "]";
        }
    }

    // ========== FILL EMPTY ==========
    private void fillEmpty(Inventory inv, Material mat, short data) {
        ItemStack filler = new ItemStack(mat, 1, data);
        ItemMeta meta = filler.getItemMeta();
        meta.setDisplayName(" ");
        filler.setItemMeta(meta);
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, filler);
            }
        }
    }
}
