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
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LeaderboardGUI {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("0.00");

    // Titles (Public for Listener checks)
    public static final String TITLE_MAIN = ChatColor.DARK_GRAY + "Leaderboards";
    public static final String TITLE_KILLS = ChatColor.DARK_GRAY + "Top Kills";
    public static final String TITLE_KDR = ChatColor.DARK_GRAY + "Top K/D Ratio";
    public static final String TITLE_STREAK = ChatColor.DARK_GRAY + "Top Streaks";
    public static final String TITLE_TARGET = ChatColor.DARK_GRAY + "Top Target Kills";

    public LeaderboardGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ========================
    // MAIN MENU
    // ========================

    public void openMainMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 36, TITLE_MAIN);

        fillBorder(inv);

        // Category Buttons (Center Row)
        inv.setItem(10, createCategoryItem(Material.DIAMOND_SWORD, "&6&lTOP KILLS",
                "&7Dominate the arena with", "&7the most confirmed kills."));
        inv.setItem(12, createCategoryItem(Material.GOLDEN_APPLE, "&e&lTOP K/D",
                "&7Efficiency is key.", "&7Highest Kill/Death ratio."));
        inv.setItem(14, createCategoryItem(Material.BLAZE_POWDER, "&c&lBEST STREAK",
                "&7Survive the longest.", "&7Highest single-life killstreak."));
        inv.setItem(16, createCategoryItem(Material.BOW, "&a&lTARGET HUNTER",
                "&7Complete the most", "&7Target Events."));

        // Personal Stats (Bottom Center)
        inv.setItem(31, createPersonalStats(p));

        // Close
        inv.setItem(35, createItem(Material.BARRIER, "&c&lCLOSE", "&7Click to close."));

        p.openInventory(inv);
    }

    // ========================
    // SPECIFIC LEADERBOARD
    // ========================

    public void openLeaderboard(Player p, String type) {
        List<PlayerData> leaderboard;
        String title;

        switch (type) {
            case "kdr":
                leaderboard = plugin.getLeaderboardManager().getTopKDR();
                title = TITLE_KDR;
                break;
            case "streak":
                leaderboard = plugin.getLeaderboardManager().getTopStreak();
                title = TITLE_STREAK;
                break;
            case "target":
                leaderboard = plugin.getLeaderboardManager().getTopTargetKills();
                title = TITLE_TARGET;
                break;
            default:
                leaderboard = plugin.getLeaderboardManager().getTopKills();
                title = TITLE_KILLS;
                break;
        }

        Inventory inv = Bukkit.createInventory(null, 45, title);
        fillBorder(inv);

        // Back Button (Slot 36) FIX AFTER LAUNCH
        // inv.setItem(36, createItem(Material.ARROW, "&c&lBACK", "&7Return to categories."));

        // --- PODIUM SETUP ---
        // #1 (Slot 4 - Top Center)
        if (!leaderboard.isEmpty())
            inv.setItem(4, createPodiumHead(leaderboard.get(0), 1, type));

        // #2 (Slot 12 - Left)
        if (leaderboard.size() > 1)
            inv.setItem(12, createPodiumHead(leaderboard.get(1), 2, type));

        // #3 (Slot 14 - Right)
        if (leaderboard.size() > 2)
            inv.setItem(14, createPodiumHead(leaderboard.get(2), 3, type));

        // The Rest (Row 3: Slots 19-25)
        int[] slots = {19, 20, 21, 22, 23, 24, 25};
        for (int i = 3; i < Math.min(leaderboard.size(), 10); i++) {
            if ((i - 3) < slots.length) {
                inv.setItem(slots[i - 3], createEntryHead(leaderboard.get(i), i + 1, type));
            }
        }

        p.openInventory(inv);
    }

    // ========================
    // ITEM BUILDERS
    // ========================

    private ItemStack createCategoryItem(Material mat, String name, String... desc) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        for (String s : desc) lore.add(ChatColor.translateAlternateColorCodes('&', s));
        lore.add("");
        lore.add("&e&lCLICK TO VIEW");
        lore.add("&8&m------------------");

        meta.setLore(colorLore(lore));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPodiumHead(PlayerData data, int rank, String type) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwner(data.getName());

        String rankTitle = (rank == 1) ? "&6&l#1 KING" : ((rank == 2) ? "&e&l#2 PRINCE" : "&f&l#3 DUKE");
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', rankTitle + " &7- &f" + data.getName()));

        List<String> lore = buildStatsLore(data, type);

        // ADD REWARD LORE FOR #1 RANKS
        if (rank == 1) {
            switch (type) {
                case "kills":
                    lore.addAll(colorLore(Arrays.asList(
                            "Season Reward",
                            "&6&l$20 PayPal"
                    )));
                    break;
                case "streak":
                    lore.addAll(colorLore(Arrays.asList(
                            "Season Reward",
                            "&6&l$20 PayPal"
                    )));
                    break;
            }
        }

        meta.setLore(lore);
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack createEntryHead(PlayerData data, int rank, String type) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwner(data.getName());

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&7#" + rank + " &f" + data.getName()));
        meta.setLore(buildStatsLore(data, type));
        head.setItemMeta(meta);
        return head;
    }

    private List<String> buildStatsLore(PlayerData data, String highlightType) {
        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");

        lore.add(formatLine("Kills", String.valueOf(data.getKills()), highlightType.equals("kills")));
        lore.add(formatLine("K/D Ratio", df.format(data.getKDR()), highlightType.equals("kdr")));
        lore.add(formatLine("Best Streak", String.valueOf(data.getBestStreak()), highlightType.equals("streak")));
        lore.add(formatLine("Target Kills", String.valueOf(data.getTargetKills()), highlightType.equals("target")));

        lore.add("&8&m------------------");
        return colorLore(lore);
    }

    private String formatLine(String label, String value, boolean highlight) {
        if (highlight) return " &6" + label + " &8» &e&l" + value;
        return " &f" + label + " &8» &7" + value;
    }

    private ItemStack createPersonalStats(Player p) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lYOUR STATS"));

        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());

        // Safety check if data is null
        int kills = (data != null) ? data.getKills() : 0;
        int deaths = (data != null) ? data.getDeaths() : 0;
        double kdr = (data != null) ? data.getKDR() : 0.0;
        int streak = (data != null) ? data.getCurrentStreak() : 0;

        meta.setLore(colorLore(Arrays.asList(
                "&8&m------------------",
                " &fKills &8» &e" + kills,
                " &fDeaths &8» &e" + deaths,
                " &fK/D Ratio &8» &e" + df.format(kdr),
                " &fCurrent Streak &8» &e" + streak,
                "&8&m------------------"
        )));

        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = createItem(Material.STAINED_GLASS_PANE, 15, " "); // Black Glass
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, glass);
            }
        }
    }

    private ItemStack createItem(Material mat, int data, String name) {
        ItemStack i = new ItemStack(mat, 1, (short)data);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        i.setItemMeta(m);
        return i;
    }

    private ItemStack createItem(Material mat, String name, String desc) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        m.setLore(colorLore(Arrays.asList(desc)));
        i.setItemMeta(m);
        return i;
    }

    private List<String> colorLore(List<String> in) {
        List<String> out = new ArrayList<>();
        for(String s : in) out.add(ChatColor.translateAlternateColorCodes('&', s));
        return out;
    }
}
