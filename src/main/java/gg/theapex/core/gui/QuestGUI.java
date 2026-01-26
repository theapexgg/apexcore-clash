package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.Quest;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class QuestGUI implements Listener {

    private final ApexCore plugin;

    public QuestGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Daily Quests & Missions");

        // Premium Background
        fillBackground(inv);

        // PERSONAL QUESTS (Left: 10-12)
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data != null) {
            plugin.getQuestManager().checkAndResetQuests(data);
            int slot = 10;
            for (Quest q : data.getDailyQuests()) {
                if (slot > 12) break;
                inv.setItem(slot++, createQuestItem(q, false));
            }
        }

        // CLAN MISSIONS (Right: 14-16)
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        if (clan != null) {
            if (clan.getActiveMissions().isEmpty()) {
                plugin.getQuestManager().generateClanMissions(clan);
            }
            int slot = 14;
            for (Quest q : clan.getActiveMissions()) {
                if (slot > 16) break;
                inv.setItem(slot++, createQuestItem(q, true));
            }
        } else {
            // No Clan (Slot 15)
            ItemStack noClan = new ItemStack(Material.BARRIER);
            ItemMeta meta = noClan.getItemMeta();
            meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "NO CLAN");
            meta.setLore(colorLore(Arrays.asList(
                    "",
                    "§7Join a Clan to unlock",
                    "§7Group Missions!",
                    "",
                    "§e/clan create <name>"
            )));
            noClan.setItemMeta(meta);
            inv.setItem(15, noClan);
        }

        // CONTROLS (Bottom row) - 1.8 COMPATIBLE
        inv.setItem(22, createButton(Material.BARRIER, ChatColor.RED + "Close",
                Arrays.asList(ChatColor.GRAY + "Close menu")));
        inv.setItem(26, createButton(Material.SEEDS, ChatColor.YELLOW + "Refresh",
                Arrays.asList(ChatColor.GRAY + "Reload quests")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.7f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().equals(ChatColor.DARK_GRAY + "Daily Quests & Missions")) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();

        if (item == null || item.getType() == Material.STAINED_GLASS_PANE ||
                item.getType() == Material.AIR) return;

        // Close Button
        if (item.getType() == Material.BARRIER) {
            p.closeInventory();
            return;
        }

        // Refresh Button (SEEDS for 1.8)
        if (item.getType() == Material.SEEDS) {
            p.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> open(p), 2L);
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.5f);
            return;
        }

        // No Clan
        if (item.getItemMeta() != null &&
                item.getItemMeta().getDisplayName().equals(ChatColor.RED + "" + ChatColor.BOLD + "NO CLAN")) {
            p.closeInventory();
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "§6§lCLANS §8» §7Use §e/clan §7to create or join!"));
            return;
        }

        // Quest Click
        p.playSound(p.getLocation(), Sound.CLICK, 0.8f, 1f);
        p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "§e§lQuest §7Progress tracked automatically!"));
    }

    private ItemStack createQuestItem(Quest q, boolean isClan) {
        boolean complete = q.isCompleted();
        ItemStack item = complete ? new ItemStack(Material.EMERALD) : new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();

        // Dynamic Title
        String title = (isClan ? "§6§lCLAN MISSION" : "§e§lDAILY QUEST") +
                " §8• §f" + q.getType().getName();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', title));

        // Rich Lore with Descriptions
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("§7" + q.getType().getDescription(q.getRequiredAmount()));
        lore.add("");

        // Progress Bar (1.8 Manual)
        lore.add(getProgressBar(q.getCurrentProgress(), q.getRequiredAmount()));
        lore.add("§7Progress: §f" + q.getCurrentProgress() + "§7/§f" + q.getRequiredAmount());
        lore.add("");

        // Rewards
        if (complete) {
            lore.add("§a§l✔ COMPLETED");
            item = new ItemStack(Material.EMERALD);  // Line ~149
            item.addEnchantment(Enchantment.DURABILITY, 1);  // Now safe
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        } else {
            lore.add("§7Reward:");
            if (isClan) {
                lore.add(" §6+5 Clan Points");
                lore.add(" §a+$" + String.format("%.0f", q.getRewardMoney()) + " §7(Bank)");
            } else {
                lore.add(" §a+$" + String.format("%.0f", q.getRewardMoney()));
            }
            lore.add("");
            lore.add("§eClick for details!");
        }

        meta.setLore(colorLore(lore));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createButton(Material mat, String name, List<String> loreList) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(colorLore(loreList));
        item.setItemMeta(meta);
        return item;
    }

    // 1.8 Progress Bar (Manual repeat)
    private String getProgressBar(int current, int max) {
        double percent = Math.min(1.0, (double) current / max);
        int filled = (int) (percent * 10);
        int empty = 10 - filled;

        StringBuilder bar = new StringBuilder(ChatColor.DARK_GRAY + "[");
        for (int i = 0; i < filled; i++) bar.append(ChatColor.GREEN + "█");
        for (int i = 0; i < empty; i++) bar.append(ChatColor.GRAY + "░");
        bar.append(ChatColor.DARK_GRAY + "]");
        return bar.toString();
    }

    private void fillBackground(Inventory inv) {
        ItemStack gray = createGlass(7);
        ItemStack black = createGlass(15);

        // Gray fill
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, gray);
        }

        // Black frame (27-slot standard)
        int[] frame = {0,1,2,3,4,5,6,7,8,9,17,18,19,20,21,22,23,24,25,26,13};
        for (int slot : frame) {
            inv.setItem(slot, black);
        }
    }

    private ItemStack createGlass(int data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private List<String> colorLore(List<String> lore) {
        List<String> colored = new ArrayList<>();
        for (String line : lore) {
            colored.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        return colored;
    }
}
