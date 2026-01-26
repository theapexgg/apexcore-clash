package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.managers.ClanManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public class ClanTopGUI {

    private static final DecimalFormat df = new DecimalFormat("0.00");

    public ClanTopGUI(ApexCore plugin) {
    }

    public static void open(Player p, ApexCore plugin) {
        if (plugin.getClanManager() == null) return;

        // Size 45 for a spacious, modern look
        Inventory inv = Bukkit.createInventory(null, 45, ClanManager.TOP_TITLE);

        // 1. Get Top 5 Clans
        List<Clan> topClans = new ArrayList<>();
        if (plugin.getClanManager().getAllClans() != null) {
            topClans = plugin.getClanManager().getAllClans().stream()
                    .sorted(Comparator.comparingDouble(Clan::getPoints).reversed())
                    .limit(5)
                    .collect(Collectors.toList());
        }

        // 2. Background Filler
        ItemStack filler = createGlass(Material.STAINED_GLASS_PANE, 7, " "); // Gray
        ItemStack border = createGlass(Material.STAINED_GLASS_PANE, 15, " "); // Black

        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        // Borders
        int[] borderSlots = {0,1,2,3,4,5,6,7,8, 36,37,38,39,40,41,42,43,44};
        for (int i : borderSlots) inv.setItem(i, border);

        // 3. Set The Podium Slots (Centered Triangle)
        // #2 (12), #1 (13), #3 (14) - Classic Podium
        // #4 (21), #5 (23) - Lower Tier

        if (!topClans.isEmpty()) setClanSlot(inv, 13, topClans.get(0), 1);  // #1 Top Center
        if (topClans.size() > 1) setClanSlot(inv, 12, topClans.get(1), 2); // #2 Left
        if (topClans.size() > 2) setClanSlot(inv, 14, topClans.get(2), 3); // #3 Right
        if (topClans.size() > 3) setClanSlot(inv, 21, topClans.get(3), 4); // #4 Bottom Left
        if (topClans.size() > 4) setClanSlot(inv, 23, topClans.get(4), 5); // #5 Bottom Right

        // 4. "Season Info" Book (Bottom Center - Slot 40)
        ItemStack infoBook = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = infoBook.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "§lSEASON INFORMATION");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "Competition Details");
        lore.add("");
        lore.add(ChatColor.GRAY + "Compete against other clans");
        lore.add(ChatColor.GRAY + "to win real money rewards.");
        lore.add("");
        lore.add(ChatColor.WHITE + "§lSCORING");
        lore.add(ChatColor.GRAY + " ▪ Kill: " + ChatColor.GREEN + "+5 Points");
        lore.add(ChatColor.GRAY + " ▪ Death: " + ChatColor.RED + "-5 Points");
        lore.add(ChatColor.GRAY + " ▪ KOTH Cap: " + ChatColor.GREEN + "+50 Points");
        lore.add("");
        lore.add(ChatColor.YELLOW + "Season ends in 14 days.");
        meta.setLore(lore);
        infoBook.setItemMeta(meta);

        inv.setItem(40, infoBook);

        p.openInventory(inv);
    }

    private static void setClanSlot(Inventory inv, int slot, Clan clan, int rank) {
        String rankPrefix;
        String colorCode;
        String payout;

        switch (rank) {
            case 1:
                rankPrefix = "&6&l#1 "; colorCode = "&6";
                payout = "&6&l$300 PayPal"; break;
            case 2:
                rankPrefix = "&e&l#2 "; colorCode = "&e";
                payout = "&e&l$150 PayPal"; break;
            case 3:
                rankPrefix = "&f&l#3 "; colorCode = "&f";
                payout = "&f&l$75 PayPal"; break;
            default:
                rankPrefix = "&7#" + rank + " "; colorCode = "&7";
                payout = "&7Store Credit";
        }

        String leaderName = "Unknown";
        if (clan.getLeader() != null) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(clan.getLeader());
            if (op != null && op.getName() != null) leaderName = op.getName();
        }

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "Rank " + rank);
        lore.add("");
        lore.add("&f&lCLAN STATISTICS");
        lore.add(" &7▪ Leader: &f" + leaderName);
        lore.add(" &7▪ Members: &f" + clan.getMembers().size());
        lore.add(" &7▪ KDR: &f" + df.format(clan.getKDR()));
        lore.add("");
        lore.add("&f&lPERFORMANCE");
        lore.add(" &7▪ Points: &e" + df.format(clan.getPoints()));
        lore.add(" &7▪ Kills: &a" + clan.getKills());
        lore.add(" &7▪ Deaths: &c" + clan.getDeaths());
        lore.add("");
        lore.add("&6&lPRIZE POOL");
        lore.add(" &7▪ " + payout);
        lore.add("");

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(leaderName);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', rankPrefix + colorCode + clan.getName().toUpperCase()));
        meta.setLore(colorLore(lore));
        skull.setItemMeta(meta);

        inv.setItem(slot, skull);
    }

    private static ItemStack createGlass(Material mat, int data, String name) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    public static List<String> colorLore(List<String> input) {
        List<String> output = new ArrayList<>();
        for (String s : input) output.add(ChatColor.translateAlternateColorCodes('&', s));
        return output;
    }
}
