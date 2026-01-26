package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public class ShopManager {

    private final ApexCore plugin;

    // Stores raw items. Display items are generated per-player on open.
    private final Map<Integer, ShopItem> pageOneItems = new HashMap<>();
    private final Map<Integer, ShopItem> pageTwoItems = new HashMap<>();

    private long nextRotationTime;
    private final ItemStack borderBlack;
    private final ItemStack borderGray;
    private final ItemStack btnNext;
    private final ItemStack btnPrev;

    public static final String TITLE_PAGE_1 = ChatColor.DARK_GRAY + "Item Shop (1/2)";
    public static final String TITLE_PAGE_2 = ChatColor.DARK_RED + "Black Market (2/2)";

    // Border Slots
    private static final int[] BORDER_SLOTS = {
            0, 1, 2, 3, 4, 5, 6, 7, 8,
            9, 17, 18, 26, 27, 35, 36, 44,
            45, 46, 47, 48, 49, 50, 51, 52, 53
    };

    public ShopManager(ApexCore plugin) {
        this.plugin = plugin;
        this.borderBlack = createGlass((short) 15);
        this.borderGray = createGlass((short) 7);
        this.btnNext = createNavButton(true);
        this.btnPrev = createNavButton(false);

        loadPageOne();
        rotateBlackMarket();
    }

    public void openShop(Player p, int page) {
        // Rotation Check
        if (System.currentTimeMillis() > nextRotationTime) {
            rotateBlackMarket();
            if (page == 2) {
                p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.5f);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&l(!) &7The Black Market has new stock!"));
            }
        }

        String title = (page == 1) ? TITLE_PAGE_1 : TITLE_PAGE_2;
        Inventory inv = Bukkit.createInventory(null, 54, title);

        // Borders
        for (int i = 0; i < 54; i++) inv.setItem(i, borderGray);
        for (int slot : BORDER_SLOTS) inv.setItem(slot, borderBlack);

        // Items
        Map<Integer, ShopItem> items = (page == 1) ? pageOneItems : pageTwoItems;
        int discountPercent = getDiscountPercent(p); // Get player's rank discount

        for (Map.Entry<Integer, ShopItem> entry : items.entrySet()) {
            // Generate unique display item for this player
            inv.setItem(entry.getKey(), entry.getValue().getDisplayStack(discountPercent));
        }

        // Navigation Buttons
        if (page == 1) inv.setItem(53, btnNext);
        else inv.setItem(45, btnPrev);

        p.openInventory(inv);
    }

    // --- DISCOUNT LOGIC ---

    public int getDiscountPercent(Player p) {
        if (p.hasPermission("apex.rank.apex")) return 10;
        if (p.hasPermission("apex.rank.serpent")) return 6;
        if (p.hasPermission("apex.rank.vanguard")) return 3;
        return 0;
    }

    public double getDiscountedPrice(Player p, double originalPrice) {
        int percent = getDiscountPercent(p);
        return originalPrice * (1.0 - (percent / 100.0));
    }

    public void rotateBlackMarket() {
        pageTwoItems.clear();

        // --- ROW 1: STAPLES ---
        addItem(pageTwoItems, 11, createCombinedBook(
                Enchantment.PROTECTION_ENVIRONMENTAL, 4,
                Enchantment.DURABILITY, 3,
                "&eProt IV + Unb III Book"
        ), 3000);
        addItem(pageTwoItems, 12, createEnchantedBook(Enchantment.ARROW_INFINITE, 1, "&cInfinite I Book"), 275);
        addItem(pageTwoItems, 13, createEnchantedBook(Enchantment.DAMAGE_ALL, 5, "&cSharpness V Book"), 750);
        addItem(pageTwoItems, 14, createEnchantedBook(Enchantment.ARROW_KNOCKBACK, 2, "&cPunch 2 Book"), 3500);
        addItem(pageTwoItems, 15, createEnchantedBook(Enchantment.DEPTH_STRIDER, 3, "&bDepth Strider III"), 2300);

        // --- ROW 2: RANDOM ROTATION (Custom Enchants) ---
        List<ApexEnchant> pool = new ArrayList<>(Arrays.asList(ApexEnchant.values()));
        Collections.shuffle(pool);

        int[] slots = {20, 21, 22, 23, 24};
        for (int i = 0; i < slots.length && i < pool.size(); i++) {
            ApexEnchant ench = pool.get(i);
            int level = ench.getMaxLevel();
            addItem(pageTwoItems, slots[i], createCustomEnchantBook(ench, level), calculatePrice(ench, level));
        }

        // --- ROW 4: GAMBLING ---
        addItem(pageTwoItems, 39, createMysteryBook("Common"), 300);
        addItem(pageTwoItems, 40, createMysteryBook("Rare"), 600);
        addItem(pageTwoItems, 41, createMysteryBook("Legendary"), 900);

        this.nextRotationTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3);
    }

    private double calculatePrice(ApexEnchant enchant, int level) {
        switch (enchant.getTier()) {
            case 3:
                return 2500.0 * level;
            case 2:
                return 700.0 * level;
            default:
                return 350.0 * level;
        }
    }

    private void loadPageOne() {
        pageOneItems.clear();

        // Row 1
        addItem(pageOneItems, 11, createStackableItem(Material.GOLDEN_APPLE, 1, 0), 10);
        addItem(pageOneItems, 12, createSplashPotion(PotionType.INSTANT_HEAL, 2, "&cInstant Health II"), 40);
        addItem(pageOneItems, 13, createStackableItem(Material.ENDER_PEARL, 16, 0), 320);
        addItem(pageOneItems, 14, createStackableItem(Material.ENDER_PEARL, 1, 0), 20);
        addItem(pageOneItems, 15, createItem(Material.FISHING_ROD, 1, 0, "&6Fishing Rod"), 15);

        // Row 2
        addItem(pageOneItems, 20, createCleanItem(Material.SUGAR, 1, 0, "&b&lSpeed III &7(Bard)"), 50);
        addItem(pageOneItems, 21, createSplashPotion(PotionType.SLOWNESS, 1, "&7Slowness Potion"), 200);
        addItem(pageOneItems, 22, createPotion(PotionType.FIRE_RESISTANCE, 1, true, "&6Fire Resistance (8:00)"), 20);
        addItem(pageOneItems, 23, createPotion(PotionType.SPEED, 2, false, "&bSpeed II Potion"), 5);
        addItem(pageOneItems, 24, createStackableItem(Material.ARROW, 32, 0), 5);

        // Row 3
        addItem(pageOneItems, 29, createCleanItem(Material.BLAZE_POWDER, 1, 0, "&c&lStrength II &7(Bard)"), 70);
        addItem(pageOneItems, 30, createCleanItem(Material.EXP_BOTTLE, 64, 0, "&a64x Experience Bottle"), 250);
        addItem(pageOneItems, 31, createPotion(PotionType.STRENGTH, 1, true, "&cStrength I (8:00)"), 750);
        addItem(pageOneItems, 32, createCleanItem(Material.FEATHER, 1, 0, "&e&lJump Boost V &7(Bard)"), 25);
        addItem(pageOneItems, 33, createStackableItem(Material.GOLDEN_APPLE, 1, 1), 500);

        // Row 4
        addItem(pageOneItems, 38, createItem(Material.DIAMOND_HELMET, 1, 0, "&bDiamond Helmet"), 160);
        addItem(pageOneItems, 39, createItem(Material.DIAMOND_CHESTPLATE, 1, 0, "&bDiamond Chestplate"), 220);
        addItem(pageOneItems, 40, createItem(Material.DIAMOND_LEGGINGS, 1, 0, "&bDiamond Leggings"), 210);
        addItem(pageOneItems, 41, createItem(Material.DIAMOND_BOOTS, 1, 0, "&bDiamond Boots"), 180);
        addItem(pageOneItems, 42, createItem(Material.DIAMOND_SWORD, 1, 0, "&bDiamond Sword"), 75);
    }

    // --- Helpers ---

    private ItemStack createStackableItem(Material mat, int amount, int data) {
        return new ItemStack(mat, amount, (short) data);
    }

    private void addItem(Map<Integer, ShopItem> map, int slot, ItemStack item, double price) {
        map.put(slot, new ShopItem(item, price));
    }

    private ItemStack createGlass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createNavButton(boolean next) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(next ? ChatColor.GREEN + "Next Page →" : ChatColor.RED + "← Previous Page");
        meta.setLore(Arrays.asList(ChatColor.GRAY + (next ? "View the Black Market" : "Back to Main Shop")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createCleanItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createSplashPotion(PotionType type, int level, String name) {
        Potion pot = new Potion(type, level);
        pot.setSplash(true);
        ItemStack item = pot.toItemStack(1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createPotion(PotionType type, int level, boolean extended, String name) {
        Potion pot = new Potion(type, level);
        pot.setSplash(false);
        if (extended) pot.setHasExtendedDuration(true);
        ItemStack item = pot.toItemStack(1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createEnchantedBook(Enchantment ench, int level, String name) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) item.getItemMeta();
        meta.addStoredEnchant(ench, level, true);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createCombinedBook(Enchantment ench1, int level1, Enchantment ench2, int level2, String name) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        meta.addStoredEnchant(ench1, level1, true);
        meta.addStoredEnchant(ench2, level2, true);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GREEN + "$5700");
        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private String toRoman(int level) {
        if (level == 1) return "I";
        if (level == 2) return "II";
        if (level == 3) return "III";
        if (level == 4) return "IV";
        if (level == 5) return "V";
        return String.valueOf(level);
    }

    private ItemStack createCustomEnchantBook(ApexEnchant enchant, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        int tier = enchant.getRarityTier();
        String color = (tier == 1 ? "&a" : (tier == 2 ? "&b" : "&6"));
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + enchant.getDisplayName(level) + " Book"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
        for (String line : enchant.getDescriptionLines()) lore.add(ChatColor.GOLD + line);
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag 'n Drop to Apply!");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private ItemStack createMysteryBook(String tier) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lMystery Book &7(" + tier + ")"));
        meta.setLore(Arrays.asList(ChatColor.GRAY + "Contains a random custom enchant", ChatColor.YELLOW + "Tier: " + tier));
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack resolveMysteryBook(String tier) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        ApexEnchant[] all = ApexEnchant.values();
        List<ApexEnchant> possible = new ArrayList<>();
        int targetTier = tier.equalsIgnoreCase("Legendary") ? 3 : (tier.equalsIgnoreCase("Rare") ? 2 : 1);
        for (ApexEnchant ae : all) { if (ae.getTier() == targetTier) possible.add(ae); }
        if (possible.isEmpty()) possible.add(ApexEnchant.BLEED);
        ApexEnchant picked = possible.get(r.nextInt(possible.size()));
        return createCustomEnchantBook(picked, r.nextInt(picked.getMaxLevel()) + 1);
    }

    public ShopItem getItem(int page, int slot) {
        return (page == 1) ? pageOneItems.get(slot) : pageTwoItems.get(slot);
    }

    public ShopItem getItem(int slot) { return getItem(1, slot); }

    // --- Inner Class ---
    public class ShopItem {
        private final ItemStack realItem;
        private final double basePrice;

        public ShopItem(ItemStack item, double price) {
            this.realItem = item;
            this.basePrice = price;
        }

        public ItemStack getDisplayStack(int discountPercent) {
            ItemStack display = realItem.clone();
            ItemMeta meta = display.getItemMeta();
            List<String> lore = (meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();

            lore.add(" ");

            if (discountPercent > 0) {
                double finalPrice = basePrice * (1.0 - (discountPercent / 100.0));
                lore.add("§7Price: §m$" + (int)basePrice + "§r §a$" + (int)finalPrice);
                lore.add("§7Discount: §e" + discountPercent + "% OFF");
                lore.add("§8(Rank Perk)");
            } else {
                lore.add("§7Cost: §a$" + (int) basePrice);
            }

            lore.add(" ");
            lore.add("§6Click to Purchase");

            meta.setLore(lore);
            display.setItemMeta(meta);
            return display;
        }

        public ItemStack getRealItem() { return realItem.clone(); }
        public double getPrice() { return basePrice; }
    }
}
