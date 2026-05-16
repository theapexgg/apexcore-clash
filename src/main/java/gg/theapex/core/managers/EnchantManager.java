package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager {

    private final ApexCore plugin;

    // --- TABLE LOCATIONS ---
    private final List<Location> mainTables = new CopyOnWriteArrayList<>();
    private File tableFile;
    private FileConfiguration tableConfig;

    // --- CACHED GUIS ---
    public static final String TITLE_HELP = ChatColor.translateAlternateColorCodes('&', "&8&lApex Enchantments");
    public static final String TITLE_ENCHANTER = ChatColor.translateAlternateColorCodes('&', "&8&lEnchanter");

    private Inventory cachedHelpMenu;
    private Inventory cachedEnchanterMenu;

    public EnchantManager(ApexCore plugin) {
        this.plugin = plugin;
        buildCachedHelpMenu();
        buildCachedEnchanterMenu();
    }

    // =========================================================================
    // 1. MAIN TABLE MANAGEMENT (ASYNC IO SAFE)
    // =========================================================================

    public boolean isTableLocation(Location loc) {
        for (Location stored : mainTables) {
            if (stored.getWorld().equals(loc.getWorld()) &&
                    stored.getBlockX() == loc.getBlockX() &&
                    stored.getBlockY() == loc.getBlockY() &&
                    stored.getBlockZ() == loc.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    private void saveTablesAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                YamlConfiguration asyncConfig = new YamlConfiguration();
                List<String> serialized = new ArrayList<>(mainTables.size());
                for (Location loc : mainTables) {
                    serialized.add(loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ());
                }
                asyncConfig.set("main_tables", serialized);
                asyncConfig.save(tableFile);
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to async save table locations!");
                e.printStackTrace();
            }
        });
    }

    // =========================================================================
    // 2. BOOK GENERATION & LOGIC
    // =========================================================================

    public void buyBookDirectly(Player p, int tier, double cashCost) {
        if (plugin.getEconomyManager() == null || !plugin.getEconomyManager().has(p, cashCost)) {
            p.sendMessage(ChatColor.RED + "You need $" + (int) cashCost + " to purchase this book!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatColor.RED + "Your inventory is full!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(p, cashCost);
        p.getInventory().addItem(getCustomBook(tier));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
    }

    public ItemStack getCustomBook(int tier) {
        ApexEnchant enchant = getRandomEnchant(tier);
        if (enchant == null) return getVanillaBook(tier);

        int level = getWeightedLevel(enchant.getMaxLevel());
        return createSecureBook(enchant, level);
    }

    private ApexEnchant getRandomEnchant(int tier) {
        List<ApexEnchant> candidates = new ArrayList<>();
        int totalWeight = 0;
        for (ApexEnchant e : ApexEnchant.values()) {
            if (e.getRarityTier() == tier) {
                candidates.add(e);
                totalWeight += Math.max(1, e.getWeight());
            }
        }
        if (candidates.isEmpty()) return null;

        int rnd = ThreadLocalRandom.current().nextInt(totalWeight);
        int current = 0;
        for (ApexEnchant e : candidates) {
            current += Math.max(1, e.getWeight());
            if (rnd < current) return e;
        }
        return candidates.get(candidates.size() - 1);
    }

    public ItemStack createSecureBook(ApexEnchant enchant, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        String color = enchant.getRarity().getColor();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + enchant.getDisplayName(level)));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        for (String line : enchant.getDescriptionLines()) lore.add(ChatColor.GOLD + line);
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag & Drop to Apply!");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");

        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private int getWeightedLevel(int max) {
        if (max <= 1) return 1;
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (max == 2) return (roll < 70) ? 1 : 2;
        if (roll < 60) return 1;
        if (roll < 90) return 2;
        return 3;
    }

    private ItemStack getVanillaBook(int tier) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        Enchantment[] pool = {Enchantment.DAMAGE_ALL, Enchantment.PROTECTION_ENVIRONMENTAL, Enchantment.DURABILITY};
        Enchantment sel = pool[ThreadLocalRandom.current().nextInt(pool.length)];

        int level = tier + ThreadLocalRandom.current().nextInt(2);
        if (level > sel.getMaxLevel()) level = sel.getMaxLevel();
        if (level < 1) level = 1;

        meta.addStoredEnchant(sel, level, true);
        book.setItemMeta(meta);
        return book;
    }

    // =========================================================================
    // 3. GUI BUILDERS & MANAGERS
    // =========================================================================

    private void buildCachedEnchanterMenu() {
        cachedEnchanterMenu = Bukkit.createInventory(null, 27, TITLE_ENCHANTER);
        ItemStack border = createItem(Material.STAINED_GLASS_PANE, 15, " ");

        for (int i = 0; i < 27; i++) {
            if (i < 9 || i > 17 || i % 9 == 0 || i % 9 == 8) {
                cachedEnchanterMenu.setItem(i, border);
            }
        }

        // Tier Items
        ItemStack common = createItem(Material.BOOK, 0, "&a&lCommon Book", "&7Cost: &a$1,200", "", "&eClick to purchase!");
        ItemStack rare = createItem(Material.BOOK, 0, "&e&lRare Book", "&7Cost: &e$3,500", "", "&eClick to purchase!");
        ItemStack leg = createItem(Material.BOOK, 0, "&6&lLegendary Book", "&7Cost: &6$10,000", "", "&eClick to purchase!");

        cachedEnchanterMenu.setItem(11, common);
        cachedEnchanterMenu.setItem(13, rare);
        cachedEnchanterMenu.setItem(15, leg);
    }

    private void buildCachedHelpMenu() {
        cachedHelpMenu = Bukkit.createInventory(null, 54, TITLE_HELP);
        ItemStack border = createItem(Material.STAINED_GLASS_PANE, 15, " ");

        for (int i = 0; i < 54; i++) {
            if (i < 9 || i > 44 || i % 9 == 0 || i % 9 == 8) {
                cachedHelpMenu.setItem(i, border);
            }
        }

        int[] centerSlots = {10,11,12,13,14,15,16, 19,20,21,22,23,24,25, 28,29,30,31,32,33,34};
        int slotIndex = 0;

        for (ApexEnchant ae : ApexEnchant.values()) {
            if (slotIndex >= centerSlots.length) break;

            String color = ae.getRarity().getColor();
            List<String> lore = new ArrayList<>();
            lore.add("&7" + ae.getRarity().getDisplayName());
            lore.add("");
            for (String line : ae.getDescriptionLines()) lore.add("&f" + line);
            lore.add("");
            lore.add("&7Max Level: &f" + ae.getMaxLevel());
            lore.add("&7Applicable: &f" + ae.getTypeDisplayName());

            ItemStack icon = createItem(Material.ENCHANTED_BOOK, 0, color + "&l" + ae.getDisplayName(), lore.toArray(new String[0]));
            cachedHelpMenu.setItem(centerSlots[slotIndex++], icon);
        }

        ItemStack back = createItem(Material.ARROW, 0, "&cGo Back");
        cachedHelpMenu.setItem(49, back);
    }

    public void openEnchanterGUI(Player p) {
        p.openInventory(cachedEnchanterMenu);
    }

    public void openHelpGUI(Player p) {
        p.openInventory(cachedHelpMenu);
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore != null && lore.length > 0) {
            List<String> l = new ArrayList<>(lore.length);
            for (String s : lore) l.add(ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }
}
