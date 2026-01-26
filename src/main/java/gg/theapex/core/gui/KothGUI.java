package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class KothGUI {

    private final ApexCore plugin;
    public static final String TITLE = ChatColor.DARK_GRAY + "King of the Hill";

    public KothGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        // FILL ALL BORDER FIRST
        fillBorder(inv);

        // BEACON/REDSTONE IN MIDDLE (slot 13)
        boolean isKothActive = plugin.getKothManager().isRunning();
        List<String> arenas = plugin.getKothManager().getArenaNames();

        if (!arenas.isEmpty()) {
            String mainArena = arenas.get(0);  // First arena as main
            inv.setItem(13, createKothIcon(mainArena, isKothActive));  // CENTER
        }

        // SCHEDULE ICON (slot 22 - bottom right)
        inv.setItem(22, createScheduleIcon());

        p.openInventory(inv);
    }

    private ItemStack createKothIcon(String arena, boolean isActive) {
        ItemStack item = new ItemStack(isActive ? Material.BEACON : Material.REDSTONE_BLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lKing of the Hill"));

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        lore.add("&8» " + (isActive ? "&a&lACTIVE" : "&c&lINACTIVE"));

        if (isActive) {
            lore.add("&8» &6500 Clan Points");
            lore.add("&8» &63x KoTH Crate Keys");
            lore.add("&8» &6$5000 Money Reward");
            lore.add("");
            lore.add(" &a&lCLICK TO TELEPORT!");
            lore.add(" &7→ Random spawn point");
        } else {
            lore.add(" &7Next: &f" + plugin.getKothManager().getNextKothFormatted());
        }
        lore.add("&8&m------------------");

        meta.setLore(colorLore(lore));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createScheduleIcon() {
        ItemStack item = new ItemStack(Material.WATCH);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&e&lNext KoTH"));

        String nextTime = plugin.getKothManager().getNextKothFormatted();

        meta.setLore(colorLore(Arrays.asList(
                "&8&m------------------",
                "&8» &7Starts in &6" + nextTime
        )));
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = createItem(Material.STAINED_GLASS_PANE, 15, " "); // Black Glass
        for (int i = 0; i < 27; i++) {
            // PROTECT CENTER (13) + SCHEDULE (22)
            if (i == 13 || i == 22) continue;

            // Fill everything else
            inv.setItem(i, glass);
        }
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore.length > 0) meta.setLore(colorLore(Arrays.asList(lore)));
        item.setItemMeta(meta);
        return item;
    }

    private List<String> colorLore(List<String> input) {
        List<String> output = new ArrayList<>();
        for (String s : input) output.add(ChatColor.translateAlternateColorCodes('&', s));
        return output;
    }
}
