package gg.theapex.core.menus;

import gg.theapex.core.ApexCore;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ApexPassMenu implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Integer> pageCache = new HashMap<>();

    public ApexPassMenu(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        openPage(p, 1);
    }

    public void openPage(Player p, int page) {
        pageCache.put(p.getUniqueId(), page);
        // Title includes level for quick reference
        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(null, 54, "Apex Pass (" + currentLvl + "/100) - Pg " + page);

        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());

        // --- BORDERS (Darker Theme) ---
        ItemStack gray = createGlass(7);
        ItemStack black = createGlass(15);

        // Fill Top/Bottom Rows
        for (int i = 0; i < 9; i++) inv.setItem(i, black);
        for (int i = 45; i < 54; i++) inv.setItem(i, black);

        // --- CONTROLS ---
        inv.setItem(49, createItem(Material.BARRIER, 0, "&c&lCLOSE MENU"));
        if (page > 1) inv.setItem(45, createItem(Material.ARROW, 0, "&e&l<- PREVIOUS"));
        if (page < 12) inv.setItem(53, createItem(Material.ARROW, 0, "&e&lNEXT ->"));

        // --- INFO / BUY BUTTON (Slot 4) ---
        if (!hasPlus) {
            ItemStack buyItem = createItem(Material.GOLD_INGOT, 0, "&6&lBUY APEX+ PASS",
                    "&7Unlock the &6Premium Track&7!",
                    "&7Get 2x rewards every level.",
                    "",
                    "&eClick to purchase store link.");
            addGlint(buyItem);
            inv.setItem(4, buyItem);
        } else {
            ItemStack activeItem = createItem(Material.FIREBALL, 0, "&a&lPASS ACTIVE",
                    "&7Premium rewards unlocked.",
                    "&7Enjoy your loot!");
            addGlint(activeItem);
            inv.setItem(4, activeItem);
        }

        // --- CLAIM ALL BUTTON (Slot 50) ---
        inv.setItem(50, createItem(Material.HOPPER, 0, "&e&lCLAIM ALL UNLOCKED",
                "&7Auto-claim all available rewards.",
                "",
                "&a&lRight-click to claim everything!"));

        // --- POPULATE TRACKS ---
        int startLvl = (page - 1) * 9 + 1;

        for (int i = 0; i < 9; i++) {
            int level = startLvl + i;
            if (level > 100) break;

            boolean unlocked = currentLvl >= level;

            // 1. FREE TRACK (Row 2: Slots 9-17)
            boolean freeClaimed = plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level);
            inv.setItem(9 + i, getIcon(level, false, unlocked, freeClaimed, true));

            // 2. SEPARATOR (Row 3: Slots 18-26)
            // Visual progress bar effect: Green = Unlocked, Red = Locked
            byte colorData = (byte) (unlocked ? 5 : 14);
            inv.setItem(18 + i, createItem(Material.STAINED_GLASS_PANE, colorData,
                    (unlocked ? "&a" : "&c") + "Level " + level));

            // 3. PREMIUM TRACK (Row 4: Slots 27-35)
            boolean premClaimed = plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level);
            inv.setItem(27 + i, getIcon(level, true, unlocked, premClaimed, hasPlus));
        }

        p.openInventory(inv);
    }

    private ItemStack getIcon(int level, boolean isPremium, boolean unlocked, boolean claimed, boolean hasAccess) {
        if (!unlocked) {
            // LOCKED STATE
            return createItem(Material.STAINED_GLASS_PANE, 7, "&8&lLOCKED",
                    "&7Reach Level " + level + " to unlock.",
                    "",
                    "&7Progress: " + (isPremium ? "&6PREMIUM" : "&eFREE") + " Track");
        }

        // Fetch actual reward name/icon from Manager
        String rewardName = plugin.getApexPassManager().getRewardName(level, isPremium);
        Material iconMat = plugin.getApexPassManager().getRewardIcon(level, isPremium);

        if (claimed) {
            // CLAIMED STATE
            return createItem(Material.MINECART, 0, "&a&l✔ CLAIMED",
                    "&7" + rewardName,
                    "",
                    "&aYou have collected this reward.");
        }

        // UNLOCKED BUT UNCLAIMED
        if (isPremium && !hasAccess) {
            // PREMIUM LOCKED
            ItemStack lockedPrem = createItem(Material.STAINED_CLAY, 1, "&6&lPREMIUM LOCKED",
                    "&7" + rewardName,
                    "",
                    "&c&lREQUIRES APEX+",
                    "&eClick store link above to purchase!");
            addGlint(lockedPrem);
            return lockedPrem;
        }

        // READY TO CLAIM (PREMIUM LOOK!)
        ItemStack claimable = createItem(iconMat, 0, (isPremium ? "&6&l" : "&e&l") + rewardName,
                (isPremium ? "&7&lPREMIUM REWARD" : "&7FREE REWARD"),
                "",
                "&a&lCLICK TO CLAIM!",
                "&7&o" + (isPremium ? "God-tier loot awaits..." : "Nice starter gear!"));
        addGlint(claimable);
        return claimable;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().startsWith("Apex Pass")) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        int slot = e.getSlot();
        int page = pageCache.getOrDefault(p.getUniqueId(), 1);

        // --- CONTROLS ---
        if (slot == 49) { // Close
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 0.5f);
            p.closeInventory();
            return;
        }

        if (slot == 4) { // Store Link
            p.closeInventory();
            p.sendMessage(ChatColor.GOLD + "Purchase Apex+ Pass: " + ChatColor.YELLOW + "store.theapex.gg");
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.2f);
            return;
        }

        if (slot == 45 && page > 1) { // Previous
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
            openPage(p, page - 1);
            return;
        }

        if (slot == 53 && page < 12) { // Next
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
            openPage(p, page + 1);
            return;
        }

        if (slot == 50) { // Claim All
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            plugin.getApexPassManager().tryClaimReward(p);
            openPage(p, page); // Refresh
            return;
        }

        // --- REWARD CLAIMING ---
        // Free: 9-17 | Premium: 27-35
        boolean isFreeRow = (slot >= 9 && slot <= 17);
        boolean isPremRow = (slot >= 27 && slot <= 35);

        if (!isFreeRow && !isPremRow) return;

        int index = slot % 9;
        int level = ((page - 1) * 9) + 1 + index;

        // Validation
        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        if (level > currentLvl) {
            p.sendMessage(ChatColor.RED + "You haven't reached Level " + level + " yet!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        // Claim Logic
        if (isPremRow) {
            if (!plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) {
                p.sendMessage(ChatColor.RED + "This reward requires Apex+ Pass!");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level)) {
                p.sendMessage(ChatColor.GRAY + "Premium reward already claimed.");
                return;
            }
            plugin.getApexPassManager().claimSingleReward(p, level, true);
        } else {
            if (plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level)) {
                p.sendMessage(ChatColor.GRAY + "Free reward already claimed.");
                return;
            }
            plugin.getApexPassManager().claimSingleReward(p, level, false);
        }

        // Refresh Page + Success FX
        openPage(p, page);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
    }

    // --- UTILS ---
    private ItemStack createGlass(int durability) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) durability);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));

            if (lore != null && lore.length > 0) {
                List<String> finalLore = new ArrayList<>();
                for (String l : lore) {
                    finalLore.add(ChatColor.translateAlternateColorCodes('&', l));
                }
                meta.setLore(finalLore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private void addGlint(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
    }
}
