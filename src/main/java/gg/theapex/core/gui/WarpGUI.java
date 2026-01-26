package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.WarpManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class WarpGUI implements Listener {

    private final ApexCore plugin;
    public static final String TITLE = ChatColor.GOLD.toString() + ChatColor.BOLD + "WARP MENU";

    private final WarpManager warpManager;

    public WarpGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.warpManager = plugin.getWarpManager();
    }

    public void openWarpMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        ItemStack blackPane = createGlassItem(Material.STAINED_GLASS_PANE, (short) 15, " ");
        ItemStack grayPane = createGlassItem(Material.STAINED_GLASS_PANE, (short) 7, " ");

        // Background Fill
        for (int i = 0; i < 27; i++) {
            // Skip Warp Slots (11-15) and Info (22)
            if ((i >= 11 && i <= 15) || i == 22) continue;

            if (isBorder(i)) {
                inv.setItem(i, blackPane);
            } else {
                inv.setItem(i, grayPane);
            }
        }

        // Info Item (Bottom Center)
        inv.setItem(22, createInfoItem());

        // Populate Warps (Center Row: 11-15)
        List<String> warps = new ArrayList<>(warpManager.getWarpNames());
        int[] warpSlots = {11, 12, 13, 14, 15}; // Max 5 visible warps

        for (int i = 0; i < Math.min(warps.size(), warpSlots.length); i++) {
            String warpName = warps.get(i);
            if (warpManager.getWarp(warpName) != null) {
                inv.setItem(warpSlots[i], createArchonWarpIcon(warpName));
            }
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    // --- Item Builders ---

    private ItemStack createInfoItem() {
        ItemStack item = new ItemStack(Material.TORCH);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "§lINFO");
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.GRAY + "You will be teleported directly into the arena!");
        lore.add(ChatColor.GRAY + "PvP is enabled!");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createArchonWarpIcon(String name) {
        ItemStack item = new ItemStack(Material.ENDER_PEARL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "§l" + name.toUpperCase());
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(ChatColor.WHITE + "§lClick to teleport");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isBorder(int slot) {
        return slot < 9 || slot >= 18 || slot % 9 == 0 || slot % 9 == 8;
    }

    private ItemStack createGlassItem(Material mat, short data, String name) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    // --- Event Handling ---

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p = (Player) event.getWhoClicked();

        if (event.getView() == null || !TITLE.equals(event.getView().getTitle())) return;

        event.setCancelled(true);

        if (event.getClickedInventory() == null) return;
        ItemStack current = event.getCurrentItem();
        if (current == null || current.getType() == Material.AIR) return;

        int slot = event.getRawSlot();

        // Check if clicked slot is a Warp Slot (11-15)
        if (slot >= 11 && slot <= 15) {
            if (!current.hasItemMeta() || !current.getItemMeta().hasDisplayName()) return;

            String displayName = ChatColor.stripColor(current.getItemMeta().getDisplayName());
            String warpName = displayName.toLowerCase();

            if (warpManager.hasWarp(warpName)) {
                p.closeInventory();

                // --- DELEGATE TO MANAGER ---
                // This ensures consistency with /warp <name> and cleans up this class
                warpManager.teleportWithWarmup(p, warpManager.getWarp(warpName), warpName);
            } else {
                p.sendMessage(ChatColor.RED + "Error: Warp not found.");
            }
        }
    }
}
