package gg.theapex.core.menus;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pass.BattlePassRewardTable;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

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
        // Auto-open to the player's current progression page
        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        int maxPage = getMaxPage();
        int targetPage = Math.min(maxPage, Math.max(1, ((currentLvl - 1) / 9) + 1));
        openPage(p, targetPage);
    }

    public void openPage(Player p, int page) {
        pageCache.put(p.getUniqueId(), page);

        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        int currentXP = plugin.getPlayerDataManager().getApexXP(p.getUniqueId()); // NEW
        int xpNeeded = plugin.getPlayerDataManager().getXPToNextLevel(currentLvl); // NEW
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
        int claimableCount = countClaimableRewards(p, currentLvl, hasPlus);

        Inventory inv = Bukkit.createInventory(null, 54, color("&8&lAPEX Pass &0» &8Pg " + page));

        // --- BORDERS (Sleek Dark Theme) ---
        ItemStack fill = createItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < 9; i++) inv.setItem(i, fill);
        for (int i = 45; i < 54; i++) inv.setItem(i, fill);

        // --- PLAYER STATS HUB (Slot 4) ---
        inv.setItem(4, getPlayerHeadIcon(p, currentLvl, currentXP, xpNeeded, hasPlus));

        // --- CONTROLS ---
if (page > 1) {
    inv.setItem(45, getSkullBase64("eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTE4NWM5N2RiYjgzNTNkZTY1MjY5OGQyNGI2NDMyN2I3OTNhM2YzMmE5OGJlNjdiNzE5ZmJlZGFiMzVlIn19fQ==", "&e&l« PREVIOUS PAGE"));
}

if (page < getMaxPage()) {
    inv.setItem(53, getSkullBase64("eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzFjMGVkZWRkNzExNWZjMWIyM2Q1MWNlOTY2MzU4YjI3MTk1ZGFmMjZlYmI2ZTQ1YTY2YzM0YzY5YzM0MDkxIn19fQ==", "&e&lNEXT PAGE »"));
}
        // --- CLAIM ALL BUTTON ---
        ItemStack claimAll = createItem(Material.GOLD_BARDING, 0, "&6&l⭐ QUICK CLAIM ⭐",
                "&7Instantly loot all unlocked",
                "&7tiers on both tracks.",
                "",
                "&7Ready rewards: &e" + claimableCount,
                "",
                "&eClick to claim all!");
        addGlint(claimAll);
        inv.setItem(50, claimAll);

        // --- POPULATE TRACKS ---
        int startLvl = (page - 1) * 9 + 1;

        for (int i = 0; i < 9; i++) {
            int level = startLvl + i;
            if (level > BattlePassRewardTable.MAX_LEVEL) break;

            boolean unlocked = currentLvl >= level;

            // 1. FREE TRACK (Row 2: Slots 9-17)
            boolean freeClaimed = plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level);
            inv.setItem(9 + i, getIcon(level, false, unlocked, freeClaimed, true));

            // 2. DYNAMIC SEPARATOR (Row 3: Slots 18-26)
            byte sepColor = (byte) (unlocked ? 5 : 15); // Lime if passed, Black if locked
            String sepName = unlocked ? "&a&l✔ Level " + level + " Reached" : "&8&l🔒 Level " + level + " Locked";
            inv.setItem(18 + i, createItem(Material.STAINED_GLASS_PANE, sepColor, sepName));

            // 3. PREMIUM TRACK (Row 4: Slots 27-35)
            boolean premClaimed = plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level);
            inv.setItem(27 + i, getIcon(level, true, unlocked, premClaimed, hasPlus));
        }

        p.openInventory(inv);
    }

    private ItemStack getIcon(int level, boolean isPremium, boolean unlocked, boolean claimed, boolean hasAccess) {
        String trackName = isPremium ? "&6&lAPEX+ TRACK" : "&7&lFREE TRACK";
        String rewardName = plugin.getApexPassManager().getRewardName(level, isPremium);

        if (!unlocked) {
            // LOCKED STATE (Clean gray dye)
            return createItem(Material.INK_SACK, 8, "&8&l🔒 LEVEL " + level + " LOCKED",
                    "&7Reward: " + rewardName,
                    "",
                    "&7Play KitPvP to earn XP",
                    "&7and unlock this tier!",
                    "",
                    trackName);
        }

        if (claimed) {
            // CLAIMED STATE (Clean lime dye)
            return createItem(Material.INK_SACK, 10, "&a&l✔ CLAIMED",
                    "&7Reward: &8&m" + ChatColor.stripColor(rewardName),
                    "",
                    "&aYou have collected this loot.",
                    "",
                    trackName);
        }

        if (isPremium && !hasAccess) {
            // UNLOCKED BUT REQUIRES PURCHASE
            ItemStack lockedPrem = createItem(Material.BARRIER, 0, "&c&l🔒 APEX+ REQUIRED",
                    "&7Reward: " + rewardName,
                    "",
                    "&7You reached Level " + level + " but",
                    "&7need the Premium Pass to",
                    "&7claim this god-tier loot.",
                    "",
                    "&e&nstore.theapex.gg");
            return lockedPrem;
        }

        // READY TO CLAIM
        Material iconMat = plugin.getApexPassManager().getRewardIcon(level, isPremium);
        ItemStack claimable = createItem(iconMat, 0, (isPremium ? "&6&l⭐ " : "&e&l⭐ ") + rewardName,
                trackName,
                "",
                "&a&l▶ CLICK TO CLAIM ◀",
                "&7Loot will be sent to your inventory!");
        addGlint(claimable);
        return claimable;
    }

    private ItemStack getPlayerHeadIcon(Player p, int level, int xp, int reqXp, boolean hasPlus) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(color("&e&lYour Progression"));

        List<String> lore = new ArrayList<>();
        lore.add(color("&8&m------------------------"));
        lore.add(color("&7Pass Tier: " + (hasPlus ? "&6&lAPEX+" : "&eFree")));
        lore.add(color("&7Current Level: &f" + level));
        lore.add(color("&7Claimable Rewards: &e" + countClaimableRewards(p, level, hasPlus)));
        lore.add("");

        // Build dynamic progress bar e.g., [||||||||||]
        int bars = 20;
        double progress = reqXp == 0 ? 1.0 : (double) xp / reqXp;
        int greenBars = (int) (bars * progress);
        StringBuilder bar = new StringBuilder("&8[");
        for (int i = 0; i < bars; i++) {
            bar.append(i < greenBars ? "&a|" : "&7|");
        }
        bar.append("&8]");

        if (level >= plugin.getPlayerDataManager().getMaxBattlePassLevel()) {
            lore.add(color("&a&lMAX LEVEL REACHED!"));
        } else {
            lore.add(color("&7XP to Level " + (level + 1) + ":"));
            lore.add(color(bar.toString() + " &f" + xp + "&7/&f" + reqXp));
        }

        lore.add(color("&8&m------------------------"));
        if (!hasPlus) {
            lore.add(color("&6&l▶ CLICK TO UPGRADE PASS ◀"));
        }

        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().contains("APEX Pass")) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        int slot = e.getSlot();
        int page = pageCache.getOrDefault(p.getUniqueId(), 1);

        // --- NAVIGATION CONTROLS ---
        if (slot == 4 && !plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) {
            p.closeInventory();
            p.sendMessage(color("&6&lAPEX+ &8» &eUpgrade today at &nstore.theapex.gg"));
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
            return;
        }

        if (slot == 45 && page > 1) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 0.8f);
            openPage(p, page - 1);
            return;
        }

        if (slot == 53 && page < 12) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
            openPage(p, page + 1);
            return;
        }

        if (slot == 50) { // Claim All
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            plugin.getApexPassManager().tryClaimReward(p);
            openPage(p, page);
            return;
        }

        // --- REWARD CLAIMING ---
        boolean isFreeRow = (slot >= 9 && slot <= 17);
        boolean isPremRow = (slot >= 27 && slot <= 35);

        if (!isFreeRow && !isPremRow) return;

        int index = slot % 9;
        int level = ((page - 1) * 9) + 1 + index;

        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());

        if (level > currentLvl) {
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return; // Soft fail, no spam in chat
        }

        if (isPremRow) {
            if (!plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) {
                p.sendMessage(color("&c&l[!] &7You must purchase the &6APEX+ Pass&7 to claim this."));
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                p.closeInventory();
                return;
            }
            if (plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level)) return;
            plugin.getApexPassManager().claimSingleReward(p, level, true);
        } else {
            if (plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level)) return;
            plugin.getApexPassManager().claimSingleReward(p, level, false);
        }

        // Success Update
        openPage(p, page);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        String title = e.getView().getTitle();
        if (title == null || !title.contains("APEX Pass")) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    // --- UTILS ---
    private int getMaxPage() {
        return (BattlePassRewardTable.MAX_LEVEL + 8) / 9;
    }

    private int countClaimableRewards(Player player, int level, boolean hasPlus) {
        int claimable = 0;
        for (int i = 1; i <= level; i++) {
            if (!plugin.getPlayerDataManager().hasClaimedPassReward(player.getUniqueId(), i)) {
                claimable++;
            }
            if (hasPlus && !plugin.getPlayerDataManager().hasClaimedPremiumReward(player.getUniqueId(), i)) {
                claimable++;
            }
        }
        return claimable;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (lore != null && lore.length > 0) {
                List<String> finalLore = new ArrayList<>();
                for (String l : lore) finalLore.add(color(l));
                meta.setLore(finalLore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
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

    // Fallback if Base64 custom heads aren't configured in your core, it uses a standard skull
    private ItemStack getSkullBase64(String base64, String name) {
        // For a true enterprise server, implement GameProfile Base64 skull reflection here.
        // As a placeholder for this snippet, returning a standard player head.
        return createItem(Material.SKULL_ITEM, 3, name);
    }
}
