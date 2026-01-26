package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;

public class RetentionGUI {

    private final ApexCore plugin;

    public static final String DAILY_TITLE = "Daily Rewards & Playtime";
    public static final String PLAYTIME_TITLE = "Playtime Rewards";

    // Public constants for handling clicks in GUIListener
    public static final int[] DAILY_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    public static final int DAILY_PLAYTIME_BUTTON_SLOT = 31;

    public static final int[] PLAYTIME_REWARD_SLOTS = {10, 11, 12, 13, 14, 15, 16, 21, 22, 23, 24};
    public static final int PLAYTIME_BACK_SLOT = 36;

    public RetentionGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openDailyGUI(Player p) {
        Inventory inv = Bukkit.createInventory(null, 36, DAILY_TITLE); // Increased to 36 for better spacing
        PlayerData data = plugin.getPlayerDataManager().getData(p);

        int streak = data.getDailyStreak(); // 0-6
        long lastClaim = data.getLastDailyClaim();
        boolean canClaim = (System.currentTimeMillis() - lastClaim) >= 86400000L;

        for (int i = 0; i < 7; i++) {
            int day = i + 1;
            int slot = DAILY_SLOTS[i];
            ItemStack item;
            String status;

            if (i < streak) {
                // Past days (Claimed)
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Lime
                status = "&a&lCLAIMED ✓";
            } else if (i == streak) {
                // Current Day
                if (canClaim) {
                    item = new ItemStack(Material.STORAGE_MINECART); // Glowing claimable
                    status = "&e&lCLICK TO CLAIM!";
                } else {
                    item = new ItemStack(Material.MINECART); // Waiting
                    status = "&7Come back tomorrow!";
                }
            } else {
                // Future days
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 14); // Red
                status = "&c&lLOCKED";
            }

            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lDay " + day));
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Reward: " + ChatColor.GREEN + getDailyRewardLore(i),
                    "",
                    ChatColor.translateAlternateColorCodes('&', status)
            ));
            item.setItemMeta(meta);
            inv.setItem(slot, item);
        }

        // Playtime button (Slot 31 - Centered bottom)
        ItemStack ptItem = new ItemStack(Material.WATCH);
        ItemMeta ptMeta = ptItem.getItemMeta();
        ptMeta.setDisplayName(ChatColor.YELLOW + "" + ChatColor.BOLD + "➤ Playtime Rewards");
        ptMeta.setLore(Arrays.asList(
                ChatColor.GRAY + "Total: " + ChatColor.WHITE + plugin.getRetentionManager().formatTime(data.getPlaytimeSeconds()),
                "",
                ChatColor.GREEN + "Click to view →"
        ));
        ptItem.setItemMeta(ptMeta);
        inv.setItem(DAILY_PLAYTIME_BUTTON_SLOT, ptItem);

        // Fillers
        fillGui(inv);

        p.openInventory(inv);
    }

    public void openPlaytimeGUI(Player p) {
        Inventory inv = Bukkit.createInventory(null, 45, PLAYTIME_TITLE);
        PlayerData data = plugin.getPlayerDataManager().getData(p);

        int[] milestones = plugin.getRetentionManager().getPlaytimeMilestones();
        double[] money = plugin.getRetentionManager().getPlaytimeMoney();

        for (int i = 0; i < milestones.length && i < PLAYTIME_REWARD_SLOTS.length; i++) {
            boolean achieved = data.getPlaytimeSeconds() >= milestones[i];
            boolean claimed = data.hasClaimedPlaytime("pt_" + i);

            ItemStack item;
            if (claimed) {
                item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 5); // Green
            } else if (achieved) {
                item = new ItemStack(Material.EMERALD_BLOCK);
            } else {
                item = new ItemStack(Material.COAL_BLOCK);
            }

            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + plugin.getRetentionManager().formatTime(milestones[i]));
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Reward: " + ChatColor.GREEN + "$" + (int) money[i],
                    "",
                    claimed ? ChatColor.RED + "Already Claimed"
                            : (achieved ? ChatColor.GREEN + "CLICK TO CLAIM" : ChatColor.RED + "Not enough playtime")
            ));
            item.setItemMeta(meta);
            inv.setItem(PLAYTIME_REWARD_SLOTS[i], item);
        }

        // Back Button (Slot 36)
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        bMeta.setDisplayName(ChatColor.RED + "Go Back");
        back.setItemMeta(bMeta);
        inv.setItem(PLAYTIME_BACK_SLOT, back);

        fillGui(inv);
        p.openInventory(inv);
    }

    private void fillGui(Inventory inv) {
        ItemStack filler = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta fMeta = filler.getItemMeta();
        fMeta.setDisplayName(" ");
        filler.setItemMeta(fMeta);
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) inv.setItem(i, filler);
        }
    }

    private String getDailyRewardLore(int dayIndex) {
        // Matches RetentionManager.java
        double[] rewards = {250, 500, 750, 1000, 1500, 2000, 3000};
        String baseReward = dayIndex < rewards.length ? "$" + (int) rewards[dayIndex] : "$500";
        switch (dayIndex) {
            case 2: return baseReward + " + 2 Vote Keys"; // Day 3
            case 6: return baseReward + " + 1 Rare Key"; // Day 7
            default: return baseReward;
        }
    }
}
