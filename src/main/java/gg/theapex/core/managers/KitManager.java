package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class KitManager {

    private final ApexCore plugin;
    private final Map<String, Kit> kitMap = new HashMap<>();
    private final List<Kit> allKits = new ArrayList<>();
    private final Map<String, ItemStack> itemCache = new HashMap<>();

    public static final String KIT_GUI_TITLE = ChatColor.DARK_GRAY + "Select Loadout";
    public static final String PREVIEW_GUI_TITLE = ChatColor.DARK_GRAY + "Preview: ";

    // ===============================
    // DYNAMIC LAYOUT CONFIG
    // ===============================
    // Level kits (Vertical Left Column)
    private static final int[] LEVEL_KIT_SLOTS = {10, 19, 28, 37};

    // Horizontal Rows for Donors (Shifted to right side)
    private static final int[] VANGUARD_SLOTS = {21, 30};
    private static final int[] SERPENT_SLOTS = {22, 31};
    private static final int[] APEX_SLOTS = {23, 32};

    // Special Slots
    private static final int BARD_SLOT = 25;
    private static final int BARDPLUS_SLOT = 34;
    private static final int INFO_SLOT = 4;

    String msgPrefix = ChatColor.YELLOW + "" + ChatColor.BOLD + "LOADOUT " + ChatColor.DARK_GRAY + "» ";

    public KitManager(ApexCore plugin) {
        this.plugin = plugin;
        cacheCommonItems();
        registerKits();
    }

    // ===============================
    // ITEM CACHE (Performance)
    // ===============================
    private void cacheCommonItems() {
        // Swords
        itemCache.put("iron_sword", new ItemStack(Material.IRON_SWORD));
        itemCache.put("iron_sword_sharp1", buildWeapon(Material.IRON_SWORD, 1, 0, 0));
        itemCache.put("iron_sword_sharp2", buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        itemCache.put("diamond_sword_sharp1", buildWeapon(Material.DIAMOND_SWORD, 1, 0, 0));
        itemCache.put("diamond_sword_sharp2", buildWeapon(Material.DIAMOND_SWORD, 2, 0, 0));
        itemCache.put("diamond_sword_sharp3", buildWeapon(Material.DIAMOND_SWORD, 3, 0, 0));
        itemCache.put("diamond_sword_sharp4", buildWeapon(Material.DIAMOND_SWORD, 4, 0, 0));

        // Armor (progressive)
        itemCache.put("iron_helmet_prot1", buildArmor(Material.IRON_HELMET, 1, 0));
        itemCache.put("iron_chestplate", new ItemStack(Material.IRON_CHESTPLATE));
        itemCache.put("iron_chestplate_prot1", buildArmor(Material.IRON_CHESTPLATE, 1, 0));
        itemCache.put("iron_chestplate_prot2", buildArmor(Material.IRON_CHESTPLATE, 2, 0));
        itemCache.put("iron_chestplate_prot3", buildArmor(Material.IRON_CHESTPLATE, 3, 0));
        itemCache.put("iron_leggings", new ItemStack(Material.IRON_LEGGINGS));
        itemCache.put("iron_leggings_prot1", buildArmor(Material.IRON_LEGGINGS, 1, 0));
        itemCache.put("iron_leggings_prot2", buildArmor(Material.IRON_LEGGINGS, 2, 0));
        itemCache.put("iron_boots_prot1", buildArmor(Material.IRON_BOOTS, 1, 0));
        itemCache.put("iron_boots_prot2", buildArmor(Material.IRON_BOOTS, 2, 0));
        itemCache.put("iron_helmet_prot2", buildArmor(Material.IRON_HELMET, 2, 0));

        // Diamond donor armor
        itemCache.put("diamond_helmet_prot2", buildArmor(Material.DIAMOND_HELMET, 2, 0));
        itemCache.put("diamond_chestplate_prot2", buildArmor(Material.DIAMOND_CHESTPLATE, 2, 0));
        itemCache.put("diamond_leggings_prot2", buildArmor(Material.DIAMOND_LEGGINGS, 2, 0));
        itemCache.put("diamond_boots_prot2", buildArmor(Material.DIAMOND_BOOTS, 2, 0));
        itemCache.put("diamond_helmet_prot3", buildArmor(Material.DIAMOND_HELMET, 3, 0));
        itemCache.put("diamond_chestplate_prot3", buildArmor(Material.DIAMOND_CHESTPLATE, 3, 0));
        itemCache.put("diamond_leggings_prot3", buildArmor(Material.DIAMOND_LEGGINGS, 3, 0));
        itemCache.put("diamond_boots_prot3", buildArmor(Material.DIAMOND_BOOTS, 3, 0));
        itemCache.put("diamond_helmet_prot4", buildArmor(Material.DIAMOND_HELMET, 4, 0));
        itemCache.put("diamond_chestplate_prot4", buildArmor(Material.DIAMOND_CHESTPLATE, 4, 0));
        itemCache.put("diamond_leggings_prot4", buildArmor(Material.DIAMOND_LEGGINGS, 4, 0));
        itemCache.put("diamond_boots_prot4", buildArmor(Material.DIAMOND_BOOTS, 4, 0));

        // Archer (Serpent)
        itemCache.put("chain_helmet", new ItemStack(Material.CHAINMAIL_HELMET));
        itemCache.put("chain_chest_prot2", buildArmor(Material.CHAINMAIL_CHESTPLATE, 2, 0));
        itemCache.put("bow", new ItemStack(Material.BOW));
        itemCache.put("bow_power1", buildBow(1, 0, 0));
        itemCache.put("bow_power2", buildBow(2, 0, 0));
        itemCache.put("bow_power3_punch1", buildBow(3, 1, 1));
        itemCache.put("bow_power4_punch2", buildBow(4, 2, 3));
        itemCache.put("bow_power5_punch2", buildBow(5, 2, 1));

        // Supplies
        itemCache.put("gapples_2", new ItemStack(Material.GOLDEN_APPLE, 2));
        itemCache.put("gapples_5", new ItemStack(Material.GOLDEN_APPLE, 5));
        itemCache.put("gapples_6", new ItemStack(Material.GOLDEN_APPLE, 6));
        itemCache.put("gapples_7", new ItemStack(Material.GOLDEN_APPLE, 7));
        itemCache.put("gapples_8", new ItemStack(Material.GOLDEN_APPLE, 8));
        itemCache.put("gapples_9", new ItemStack(Material.GOLDEN_APPLE, 9));
        itemCache.put("gapples_10", new ItemStack(Material.GOLDEN_APPLE, 10));
        itemCache.put("gapples_12", new ItemStack(Material.GOLDEN_APPLE, 12));
        itemCache.put("gapples_15", new ItemStack(Material.GOLDEN_APPLE, 15));
        itemCache.put("gapples_16", new ItemStack(Material.GOLDEN_APPLE, 16));
        itemCache.put("steak_32", new ItemStack(Material.COOKED_BEEF, 32));
        itemCache.put("arrows_32", new ItemStack(Material.ARROW, 32));
        itemCache.put("arrows_40", new ItemStack(Material.ARROW, 40));
        itemCache.put("arrows_48", new ItemStack(Material.ARROW, 48));
        itemCache.put("arrows_64", new ItemStack(Material.ARROW, 64));
        itemCache.put("webs_16", new ItemStack(Material.WEB, 16));
    }

    // ===============================
    // KIT REGISTRATION
    // ===============================
    private void registerKits() {
        // Level Kits
        registerKit(new Kit.KitBuilder().id("default").display(ChatColor.GRAY + "Default").desc("Level 0").icon(Material.WOOD_SWORD).cooldown(10).preview(true).give(this::equipDefaultKit).build());
        registerKit(new Kit.KitBuilder().id("bronze").display(ChatColor.YELLOW + "Bronze").desc("Level 25").icon(Material.WOOD_SWORD).cooldown(140).preview(true).give(this::equipBronzeKit).build());
        registerKit(new Kit.KitBuilder().id("silver").display(ChatColor.GRAY + "Silver").desc("Level 50").icon(Material.IRON_SWORD).cooldown(140).preview(true).give(this::equipSilverKit).build());
        registerKit(new Kit.KitBuilder().id("gold").display(ChatColor.GOLD + "Gold").desc("Level 75").icon(Material.GOLD_SWORD).cooldown(140).preview(true).give(this::equipGoldKit).build());
        registerKit(new Kit.KitBuilder().id("platinum").display(ChatColor.AQUA + "Platinum").desc("Level 100").icon(Material.DIAMOND_SWORD).cooldown(140).preview(true).give(this::equipPlatinumKit).build());

        // Vanguard
        registerKit(new Kit.KitBuilder().id("vanguard_24_7").display(ChatColor.LIGHT_PURPLE + "Vanguard 24/7").desc("Default Loadout").icon(Material.DIAMOND_HELMET).permission("apex.rank.vanguard").cooldown(10).preview(false).give(this::equipVanguard247).build());
        registerKit(new Kit.KitBuilder().id("vanguard_daily").display(ChatColor.LIGHT_PURPLE + "Vanguard Daily").desc("Daily kit for Vanguard").icon(Material.DIAMOND_HELMET).permission("apex.rank.vanguard").cooldown(86400).preview(false).give(this::equipVanguardDaily).build());
        registerKit(new Kit.KitBuilder().id("vanguard_weekly").display(ChatColor.LIGHT_PURPLE + "Vanguard Weekly").desc("Weekly kit for Vanguard").icon(Material.DIAMOND_SWORD).permission("apex.rank.vanguard").cooldown(604800).preview(false).give(this::equipVanguardWeekly).build());

        // Serpent
        registerKit(new Kit.KitBuilder().id("serpent_24_7").display(ChatColor.GREEN + "Serpent 24/7").desc("Default Loadout").icon(Material.BOW).permission("apex.rank.serpent").cooldown(10).preview(false).give(this::equipSerpent247).build());
        registerKit(new Kit.KitBuilder().id("serpent_daily").display(ChatColor.GREEN + "Serpent Daily").desc("Daily kit for Serpent").icon(Material.DIAMOND_HELMET).permission("apex.rank.serpent").cooldown(86400).preview(false).give(this::equipSerpentDaily).build());
        registerKit(new Kit.KitBuilder().id("serpent_weekly").display(ChatColor.GREEN + "Serpent Weekly").desc("Weekly kit for Serpent").icon(Material.DIAMOND_SWORD).permission("apex.rank.serpent").cooldown(604800).preview(false).give(this::equipSerpentWeekly).build());

        // Apex
        registerKit(new Kit.KitBuilder().id("apex_24_7").display(ChatColor.RED + "APEX 24/7").desc("Default Loadout").icon(Material.DIAMOND_CHESTPLATE).permission("apex.rank.apex").cooldown(10).preview(false).give(this::equipApex247).build());
        registerKit(new Kit.KitBuilder().id("apex_daily").display(ChatColor.RED + "APEX Daily").desc("Daily kit for APEX").icon(Material.DIAMOND_HELMET).permission("apex.rank.apex").cooldown(86400).preview(false).give(this::equipApexDaily).build());
        registerKit(new Kit.KitBuilder().id("apex_weekly").display(ChatColor.RED + "APEX Weekly").desc("Weekly kit for APEX").icon(Material.DIAMOND_SWORD).permission("apex.rank.apex").cooldown(604800).preview(false).give(this::equipApexWeekly).build());

        // Bard
        registerKit(new Kit.KitBuilder().id("bard").display(ChatColor.GOLD + "Bard").desc("Bard Class Set").icon(Material.BLAZE_ROD).permission("apex.class.bard").cooldown(43200).preview(true).give(this::equipBardKit).build());
        registerKit(new Kit.KitBuilder().id("bardplus").display(ChatColor.GOLD + "Bard+").desc("Bard Class Set").icon(Material.BLAZE_POWDER).permission("apex.class.bard+").cooldown(43200).preview(true).give(this::equipBardPlusKit).build());
    }

    private void registerKit(Kit kit) {
        kitMap.put(kit.getId(), kit);
        allKits.add(kit);
    }

    public Kit getKit(String id) {
        return kitMap.get(id.toLowerCase());
    }
    // ===============================
    // AUTO-EQUIP
    // ===============================
// ================================
// AUTO-EQUIP (DUPE-PROOF)
// ================================
    private final Map<UUID, Long> kitCooldowns = new ConcurrentHashMap<>();

    public void equipPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        // ✅ CRITICAL: Debounce dupe calls (death screen + respawn)
        Long lastEquip = kitCooldowns.get(uuid);
        if (lastEquip != null && now - lastEquip < 2500) {
            plugin.getLogger().info("Skipped dupe kit equip for " + player.getName() + " (last: " + (now - lastEquip) + "ms ago)");
            return;
        }
        kitCooldowns.put(uuid, now);

        PlayerData data = plugin.getPlayerDataManager().getData(uuid);

        // ✅ ALWAYS CLEAR FIRST (1.8 desync prevention)
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        player.setItemOnCursor(null);

        if (player.hasPermission("apex.rank.apex")) {
            getKit("apex_24_7").apply(player);
            player.sendMessage(msgPrefix + ChatColor.GRAY + "APEX 24/7 Auto-Equipped!");
            return;
        }
        if (player.hasPermission("apex.rank.serpent")) {
            getKit("serpent_24_7").apply(player);
            player.sendMessage(msgPrefix + ChatColor.GRAY + "Serpent 24/7 Auto-Equipped!");
            return;
        }
        if (player.hasPermission("apex.rank.vanguard")) {
            getKit("vanguard_24_7").apply(player);
            player.sendMessage(msgPrefix + ChatColor.GRAY + "Vanguard 24/7 Auto-Equipped!");
            return;
        }

        Kit kit = getKit("default");
        if (data != null) {
            int level = data.getLevel();
            if (level >= 100) kit = getKit("platinum");
            else if (level >= 75) kit = getKit("gold");
            else if (level >= 50) kit = getKit("silver");
            else if (level >= 25) kit = getKit("bronze");
        }
        if (kit != null) {
            kit.apply(player);
            // ✅ Polish: Subtle feedback sound
            player.playSound(player.getLocation(), Sound.ITEM_PICKUP, 0.3f, 2.0f);
        }
    }

    // ===============================
    // SMART MENU LOGIC
    // ===============================
    public void openKitGUI(Player player) {
        Map<Integer, String> slotToKitId = new HashMap<>();
        Inventory gui = Bukkit.createInventory(new KitGUIHolder(slotToKitId), 54, KIT_GUI_TITLE);

        fillPremiumBackground(gui);

        // 1. ALWAYS show Level Kits
        placeLevelKits(gui, player, slotToKitId);

        // 2. TIERED REVEAL SYSTEM
        boolean isVanguard = player.hasPermission("apex.rank.vanguard");
        boolean isSerpent = player.hasPermission("apex.rank.serpent");
        boolean isApex = player.hasPermission("apex.rank.apex");

// VANGUARD ROW (Teaser for free players, owned for Vanguard)
        placeDonorRow(gui, player, "vanguard", VANGUARD_SLOTS, slotToKitId, ChatColor.LIGHT_PURPLE);

// SERPENT ROW (ALWAYS SHOW - Locked or Owned)
        placeDonorRow(gui, player, "serpent", SERPENT_SLOTS, slotToKitId, ChatColor.GREEN);

// APEX ROW (ALWAYS SHOW - Locked or Owned)
        placeDonorRow(gui, player, "apex", APEX_SLOTS, slotToKitId, ChatColor.RED);

        // Bard Class
        Kit bard = getKit("bard");
        if (bard != null) {
            gui.setItem(BARD_SLOT, createSmartKitItem(bard, player));
            slotToKitId.put(BARD_SLOT, "bard");
        }

        // Bard Class
        Kit bardplus = getKit("bardplus");
        if (bardplus != null) {
            gui.setItem(BARDPLUS_SLOT, createSmartKitItem(bardplus, player));
            slotToKitId.put(BARDPLUS_SLOT, "bardplus");
        }

        gui.setItem(INFO_SLOT, createInfoItem(player));

        player.openInventory(gui);
    }

    private void placeDonorRow(Inventory gui, Player player, String rank, int[] slots,
                               Map<Integer, String> slotToKitId, ChatColor color) {
        String[] types = {"daily", "weekly"};
        for (int i = 0; i < types.length; i++) {
            if (i >= slots.length) break;
            String kitId = rank + "_" + types[i];
            Kit kit = getKit(kitId);
            if (kit == null) continue;

            int slot = slots[i];
            gui.setItem(slot, createSmartKitItem(kit, player));
            slotToKitId.put(slot, kitId);
        }
    }

    // ===============================
    // SMART ITEM VISUALS
    // ===============================
    private ItemStack createSmartKitItem(Kit kit, Player player) {
        boolean hasPerm = kit.getPermission() == null || player.hasPermission(kit.getPermission());
        boolean onCooldown = hasPerm && isKitOnCooldown(player, kit.getId());
        boolean levelReqMet = !isLevelKit(kit.getId()) || canUseLevelKit(player, kit.getId());
        boolean isLocked = !hasPerm || !levelReqMet;

        ItemStack item = new ItemStack(kit.getIcon());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        List<String> lore = new ArrayList<>();

        if (isLocked) {
            meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "" + ChatColor.stripColor(kit.getDisplayName()));
            String[] descLines = kit.getDescription().split("\\|");
            for (String line : descLines) lore.add(ChatColor.DARK_GRAY + line);

            lore.add("");
            lore.add(ChatColor.RED + "✖ " + ChatColor.BOLD + "LOCKED");
            if (!hasPerm) {
                String rankName = kit.getId().split("_")[0].toUpperCase();
                if (rankName.equals("DEFAULT") || rankName.equals("BARD")) rankName = "APEX";
                lore.add(ChatColor.GRAY + "Requires " + ChatColor.GOLD + rankName + ChatColor.GRAY);
                lore.add(ChatColor.AQUA + "store.theapex.gg");
            } else {
                lore.add(ChatColor.GRAY + "Level Requirement Not Met");
            }
            lore.add("");

        } else {
            meta.setDisplayName(kit.getDisplayName());
            String[] descLines = kit.getDescription().split("\\|");
            for (String line : descLines) lore.add(ChatColor.GRAY + line);

            lore.add("");
            if (onCooldown) {
                long left = getCooldownSecondsLeft(player, kit.getId());
                lore.add(ChatColor.RED + "Cooldown: " + ChatColor.WHITE + formatTimeLeft(left));
                lore.add(ChatColor.GRAY + "Wait for cooldown to expire.");
            } else {
                lore.add(ChatColor.GREEN + "✔ " + ChatColor.BOLD + "CLICK TO EQUIP");
            }
        }

        meta.setLore(colorLore(lore));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
        item.setItemMeta(meta);
        return item;
    }

    private void placeLevelKits(Inventory gui, Player player, Map<Integer, String> slotToKitId) {
        String[] levelKits = {"bronze", "silver", "gold", "platinum"};
        int[] levelsRequired = {25, 50, 75, 100};

        for (int i = 0; i < levelKits.length; i++) {
            String kitId = levelKits[i];
            Kit kit = getKit(kitId);
            if (kit == null) continue;
            int slot = LEVEL_KIT_SLOTS[i];
            gui.setItem(slot, createSmartKitItem(kit, player));
            slotToKitId.put(slot, kitId);
        }
    }

    // ===============================
    // CORE UTILS & CLICK HANDLING
    // ===============================
    public void handleKitClick(Player player, ItemStack clickedItem, int slot, ClickType clickType, InventoryHolder holder) {
        if (!(holder instanceof KitGUIHolder)) return;

        KitGUIHolder kitHolder = (KitGUIHolder) holder;
        String kitId = kitHolder.getKitId(slot);
        if (kitId == null) return;

        Kit kit = getKit(kitId.toLowerCase());
        if (kit == null) return;

        // 1. PREVIEW (Right Click - ALWAYS ALLOWED)
        if (clickType.isRightClick() && kit.hasPreview()) {
            openPreviewGUI(player, kit);
            playSoundSafe(player, Sound.CLICK);
            return;
        }

        // 2. EQUIP (Left Click - MUST VALIDATE)
        attemptClaimKit(player, kit);
    }

    private void attemptClaimKit(Player player, Kit kit) {
        if (kit.getPermission() != null && !player.hasPermission(kit.getPermission())) {
            player.sendMessage(ChatColor.RED + "✖ You need " + ChatColor.BOLD + kit.getId().split("_")[0].toUpperCase() + ChatColor.RED + " rank for this!");
            player.sendMessage(ChatColor.GRAY + "Store: " + ChatColor.AQUA + "store.theapex.gg");
            playSoundSafe(player, Sound.VILLAGER_NO);
            return;
        }

        if (isLevelKit(kit.getId()) && !canUseLevelKit(player, kit.getId())) {
            player.sendMessage(ChatColor.RED + "✖ Level too low! Keep grinding.");
            playSoundSafe(player, Sound.VILLAGER_NO);
            return;
        }

        if (isKitOnCooldown(player, kit.getId())) {
            long left = getCooldownSecondsLeft(player, kit.getId());
            player.sendMessage(ChatColor.RED + "Kit is on cooldown for " + ChatColor.BOLD + formatTimeLeft(left));
            playSoundSafe(player, Sound.NOTE_BASS);
            return;
        }

        kit.apply(player);
        setKitCooldown(player, kit.getId(), kit);
        player.sendMessage(msgPrefix + ChatColor.GRAY + "Equipped " + ChatColor.WHITE + kit.getDisplayName());
        playSoundSafe(player, Sound.ORB_PICKUP);
        player.closeInventory();
    }

    // ===============================
    // PREVIEW SYSTEM
    // ===============================
    public void openPreviewGUI(Player player, Kit kit) {
        Inventory inv = Bukkit.createInventory(new PreviewGUIHolder(), 54, PREVIEW_GUI_TITLE + ChatColor.stripColor(kit.getDisplayName()));
        fillPremiumBackground(inv);
        fillPreviewInventory(inv, kit);

        player.openInventory(inv);
        playSoundSafe(player, Sound.CHEST_OPEN);
    }

    private void fillPreviewInventory(Inventory inv, Kit kit) {
        String id = kit.getId();
        // LEVEL KITS
        if (id.equals("bronze")) {
            inv.setItem(13, buildArmor(Material.IRON_HELMET, 1, 0));
            inv.setItem(22, new ItemStack(Material.IRON_CHESTPLATE));
            inv.setItem(31, new ItemStack(Material.IRON_LEGGINGS));
            inv.setItem(40, buildArmor(Material.IRON_BOOTS, 1, 0));
            inv.setItem(21, buildWeapon(Material.IRON_SWORD, 1, 0, 0));
            inv.setItem(23, new ItemStack(Material.BOW));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 6));
        } else if (id.equals("silver")) {
            inv.setItem(13, buildArmor(Material.IRON_HELMET, 1, 0));
            inv.setItem(22, buildArmor(Material.IRON_CHESTPLATE, 1, 0));
            inv.setItem(31, new ItemStack(Material.IRON_LEGGINGS));
            inv.setItem(40, buildArmor(Material.IRON_BOOTS, 1, 0));
            inv.setItem(21, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 7));
        } else if (id.equals("gold")) {
            inv.setItem(13, buildArmor(Material.IRON_HELMET, 2, 0));
            inv.setItem(22, buildArmor(Material.IRON_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.IRON_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.IRON_BOOTS, 2, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 1, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 8));
        } else if (id.equals("platinum")) {
            inv.setItem(13, buildArmor(Material.IRON_HELMET, 2, 0));
            inv.setItem(22, buildArmor(Material.IRON_CHESTPLATE, 3, 0));
            inv.setItem(31, buildArmor(Material.IRON_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.IRON_BOOTS, 2, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 2, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 9));
        }
        // VANGUARD KITS
        else if (id.equals("vanguard_24_7")) {
            inv.setItem(13, buildArmor(Material.IRON_HELMET, 2, 0));
            inv.setItem(22, buildArmor(Material.IRON_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.IRON_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.IRON_BOOTS, 2, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 2, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 8));
        } else if (id.equals("vanguard_daily")) {
            inv.setItem(13, buildArmor(Material.DIAMOND_HELMET, 3, 0));
            inv.setItem(22, buildArmor(Material.DIAMOND_CHESTPLATE, 3, 0));
            inv.setItem(31, buildArmor(Material.DIAMOND_LEGGINGS, 3, 0));
            inv.setItem(40, buildArmor(Material.DIAMOND_BOOTS, 3, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 3, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 12));
        } else if (id.equals("vanguard_weekly")) {
            inv.setItem(13, buildArmor(Material.DIAMOND_HELMET, 3, 3));
            inv.setItem(22, buildArmor(Material.DIAMOND_CHESTPLATE, 3, 3));
            inv.setItem(31, buildArmor(Material.DIAMOND_LEGGINGS, 3, 3));
            inv.setItem(40, buildArmor(Material.DIAMOND_BOOTS, 3, 3));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 3, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 12));
            inv.setItem(33, createStrengthPotion());
        }
        // SERPENT KITS
        else if (id.equals("serpent_24_7")) {
            inv.setItem(13, new ItemStack(Material.CHAINMAIL_HELMET));
            inv.setItem(22, buildArmor(Material.CHAINMAIL_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.CHAINMAIL_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.CHAINMAIL_BOOTS, 2, 0));
            inv.setItem(21, buildBow(2, 0, 0));
            inv.setItem(23, new ItemStack(Material.ARROW, 64));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 10));
        } else if (id.equals("serpent_daily")) {
            inv.setItem(13, new ItemStack(Material.CHAINMAIL_HELMET));
            inv.setItem(22, buildArmor(Material.CHAINMAIL_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.CHAINMAIL_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.CHAINMAIL_BOOTS, 2, 0));
            inv.setItem(21, buildBow(3, 1, 1));
            inv.setItem(23, new ItemStack(Material.ARROW, 32));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 15));
            inv.setItem(33, createSpeedPotion(2));
        } else if (id.equals("serpent_weekly")) {
            inv.setItem(13, new ItemStack(Material.CHAINMAIL_HELMET));
            inv.setItem(22, buildArmor(Material.CHAINMAIL_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.CHAINMAIL_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.CHAINMAIL_BOOTS, 2, 0));
            inv.setItem(21, buildBow(4, 2, 3));
            inv.setItem(23, new ItemStack(Material.ARROW, 48));
            inv.setItem(28, new ItemStack(Material.WEB, 16));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 15));
        }
        // APEX KITS
        else if (id.equals("apex_24_7")) {
            inv.setItem(13, buildArmor(Material.DIAMOND_HELMET, 2, 0));
            inv.setItem(22, buildArmor(Material.DIAMOND_CHESTPLATE, 2, 0));
            inv.setItem(31, buildArmor(Material.DIAMOND_LEGGINGS, 2, 0));
            inv.setItem(40, buildArmor(Material.DIAMOND_BOOTS, 2, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 3, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 16));
        } else if (id.equals("apex_daily")) {
            inv.setItem(13, buildArmor(Material.DIAMOND_HELMET, 4, 0));
            inv.setItem(22, buildArmor(Material.DIAMOND_CHESTPLATE, 4, 0));
            inv.setItem(31, buildArmor(Material.DIAMOND_LEGGINGS, 4, 0));
            inv.setItem(40, buildArmor(Material.DIAMOND_BOOTS, 4, 0));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 4, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 16));
        } else if (id.equals("apex_weekly")) {
            inv.setItem(13, buildArmor(Material.DIAMOND_HELMET, 4, 4));
            inv.setItem(22, buildArmor(Material.DIAMOND_CHESTPLATE, 4, 4));
            inv.setItem(31, buildArmor(Material.DIAMOND_LEGGINGS, 4, 4));
            inv.setItem(40, buildArmor(Material.DIAMOND_BOOTS, 4, 4));
            inv.setItem(21, buildWeapon(Material.DIAMOND_SWORD, 4, 0, 0));
            inv.setItem(23, buildBow(5, 2, 1));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 16));
            inv.setItem(33, createStrengthPotion());
        }
        // BARD
        else if (id.equals("bard")) {
            inv.setItem(13, buildBardArmor(Material.IRON_HELMET));
            inv.setItem(22, buildBardArmor(Material.IRON_CHESTPLATE));
            inv.setItem(31, buildBardArmor(Material.IRON_LEGGINGS));
            inv.setItem(40, buildBardArmor(Material.IRON_BOOTS));
            inv.setItem(21, buildWeapon(Material.IRON_SWORD, 3, 0, 0));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 8));
        }
        else if (id.equals("bardplus")) {
            inv.setItem(13, buildBardPlusArmor(Material.IRON_HELMET));
            inv.setItem(22, buildBardPlusArmor(Material.IRON_CHESTPLATE));
            inv.setItem(31, buildBardPlusArmor(Material.IRON_LEGGINGS));
            inv.setItem(40, buildBardPlusArmor(Material.IRON_BOOTS));
            inv.setItem(21, buildWeapon(Material.IRON_SWORD, 4, 0, 3));
            inv.setItem(29, new ItemStack(Material.GOLDEN_APPLE, 12));
        }
        inv.setItem(37, new ItemStack(Material.COOKED_BEEF, 32));
    }

    // ===============================
    // HELPERS & BUILDERS
    // ===============================
    private ItemStack buildBardArmor(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, 3, true);
            meta.addEnchant(Enchantment.DURABILITY, 3, true);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.YELLOW + "Bard Class Set");
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildBardPlusArmor(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, 5, true);
            meta.addEnchant(Enchantment.DURABILITY, 5, true);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.YELLOW + "Bard Class Set");
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isLevelKit(String kitId) {
        return Arrays.asList("bronze", "silver", "gold", "platinum").contains(kitId);
    }

    private boolean canUseLevelKit(Player player, String kitId) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) return false;
        int level = data.getLevel();
        Map<String, Integer> requirements = new HashMap<>();
        requirements.put("bronze", 25);
        requirements.put("silver", 50);
        requirements.put("gold", 75);
        requirements.put("platinum", 100);
        Integer required = requirements.get(kitId);
        return required != null && level >= required;
    }

    private boolean isKitOnCooldown(Player player, String kitId) {
        Kit kit = getKit(kitId);
        if (kit == null || kit.getCooldownSeconds() == 0) return false;
        long end = plugin.getPlayerDataManager().getKitCooldown(player.getUniqueId(), kitId);
        return System.currentTimeMillis() < end;
    }

    private void setKitCooldown(Player player, String kitId, Kit kit) {
        if (kit.getCooldownSeconds() == 0) return;
        long expiry = System.currentTimeMillis() + (kit.getCooldownSeconds() * 1000L);
        plugin.getPlayerDataManager().setKitCooldown(player.getUniqueId(), kitId, expiry);
    }

    private long getCooldownSecondsLeft(Player player, String kitId) {
        long end = plugin.getPlayerDataManager().getKitCooldown(player.getUniqueId(), kitId);
        if (end == 0) return 0;
        return Math.max(0, (end - System.currentTimeMillis()) / 1000L);
    }

    private String formatTimeLeft(long seconds) {
        if (seconds == 0) return "0s";
        long days = seconds / 86400; seconds %= 86400;
        long hours = seconds / 3600; seconds %= 3600;
        long minutes = seconds / 60; seconds %= 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (days == 0 && hours == 0 && minutes == 0) sb.append(seconds).append("s");
        else if (seconds > 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private void fillPremiumBackground(Inventory inv) {
        ItemStack black = createGlass((short) 15);
        ItemStack gray = createGlass((short) 7);
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null || inv.getItem(i).getType() == Material.AIR) {
                if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, black);
                else inv.setItem(i, gray);
            }
        }
    }

    private ItemStack createGlass(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private List<String> colorLore(List<String> input) {
        List<String> colored = new ArrayList<>();
        for (String line : input) colored.add(ChatColor.translateAlternateColorCodes('&', line));
        return colored;
    }

    private void playSoundSafe(Player player, Sound sound) {
        try { player.playSound(player.getLocation(), sound, 1f, 1f); } catch (Exception ignored) {}
    }

    private ItemStack buildArmor(Material mat, int prot, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (prot > 0) meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, prot, true);
            if (dura > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildWeapon(Material mat, int sharp, int fire, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (sharp > 0) meta.addEnchant(Enchantment.DAMAGE_ALL, sharp, true);
            if (fire > 0) meta.addEnchant(Enchantment.FIRE_ASPECT, fire, true);
            if (dura > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildBow(int power, int punch, int dura) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (power > 0) meta.addEnchant(Enchantment.ARROW_DAMAGE, power, true);
            if (punch > 0) meta.addEnchant(Enchantment.ARROW_KNOCKBACK, punch, true);
            meta.addEnchant(Enchantment.ARROW_INFINITE, 1, true);
            if (dura > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createStrengthPotion() {
        Potion potion = new Potion(PotionType.STRENGTH, 1);
        return potion.toItemStack(1);
    }

    private ItemStack createSpeedPotion(int level) {
        Potion potion = new Potion(PotionType.SPEED);
        potion.setLevel(level >= 2 ? 2 : 1);
        potion.setHasExtendedDuration(false);
        return potion.toItemStack(1);
    }

    private ItemStack createRegenPotion(int level) {
        Potion potion = new Potion(PotionType.REGEN);
        if (level >= 2) potion.setLevel(2);
        return potion.toItemStack(1);
    }

    // ==========================================
    // FIXED ITEM GIVING LOGIC (NO DUPLICATES)
    // ==========================================

    /**
     * PRIMARY: Handles ItemStack with armor auto-equip logic
     */
    private void safeGiveOrEquip(Player p, ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) return;

        String type = item.getType().name();
        PlayerInventory inv = p.getInventory();

        // 1. Check/Equip Helmet
        if (type.endsWith("_HELMET") || type.endsWith("_SKULL") || type.endsWith("_HELM")) {
            if (inv.getHelmet() == null || inv.getHelmet().getType() == Material.AIR) {
                inv.setHelmet(item);
                return;
            }
        }
        // 2. Check/Equip Chestplate
        else if (type.endsWith("_CHESTPLATE")) {
            if (inv.getChestplate() == null || inv.getChestplate().getType() == Material.AIR) {
                inv.setChestplate(item);
                return;
            }
        }
        // 3. Check/Equip Leggings
        else if (type.endsWith("_LEGGINGS")) {
            if (inv.getLeggings() == null || inv.getLeggings().getType() == Material.AIR) {
                inv.setLeggings(item);
                return;
            }
        }
        // 4. Check/Equip Boots
        else if (type.endsWith("_BOOTS")) {
            if (inv.getBoots() == null || inv.getBoots().getType() == Material.AIR) {
                inv.setBoots(item);
                return;
            }
        }

        // Fallback: Add to inventory
        HashMap<Integer, ItemStack> leftOver = inv.addItem(item);
        if (!leftOver.isEmpty()) {
            for (ItemStack drop : leftOver.values()) {
                if (drop != null) p.getWorld().dropItemNaturally(p.getLocation(), drop);
            }
            p.sendMessage(ChatColor.RED + "Inventory full! Some items dropped.");
        }
    }

    /**
     * Overload 1: Material + Amount
     * Example: safeGiveOrEquip(p, Material.GOLDEN_APPLE, 5);
     */
    private void safeGiveOrEquip(Player p, Material mat, int amount) {
        if (mat == null || mat == Material.AIR || amount <= 0) return;
        safeGiveOrEquip(p, new ItemStack(mat, amount));
    }

    /**
     * Overload 2: Material only
     * Example: safeGiveOrEquip(p, Material.IRON_SWORD);
     */
    private void safeGiveOrEquip(Player p, Material mat) {
        if (mat == null || mat == Material.AIR) return;
        safeGiveOrEquip(p, new ItemStack(mat));
    }

    /**
     * Overload 3: ItemStack + Amount
     * Example: safeGiveOrEquip(p, createSpeedPotion(2), 3);
     */
    private void safeGiveOrEquip(Player p, ItemStack item, int amount) {
        if (item == null || item.getType() == Material.AIR || amount <= 0) return;
        ItemStack toGive = item.clone();
        toGive.setAmount(amount);
        safeGiveOrEquip(p, toGive);
    }







    private void equipDefaultKit(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 0, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 0, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 0, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 0, 0));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 0, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipBronzeKit(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipSilverKit(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipGoldKit(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 1, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipPlatinumKit(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 1, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 1, 0));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 0));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 9));
        safeGiveOrEquip(p, createSpeedPotion(2), 1);
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipVanguard247(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipVanguardDaily(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipVanguardWeekly(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_CHESTPLATE, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_LEGGINGS, 1, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.DIAMOND_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipSerpent247(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipSerpentDaily(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 3, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 3, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 1, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipSerpentWeekly(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.DIAMOND_SWORD, 3, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipApex247(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 2, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 2, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 2, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipApexDaily(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.IRON_HELMET, 3, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_CHESTPLATE, 3, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_LEGGINGS, 3, 1));
        safeGiveOrEquip(p, buildArmor(Material.IRON_BOOTS, 3, 1));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 3, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipApexWeekly(Player p) {
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_HELMET, 4, 3));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_HELMET, 4, 3));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_HELMET, 4, 3));
        safeGiveOrEquip(p, buildArmor(Material.DIAMOND_BOOTS, 4, 3));
        safeGiveOrEquip(p, buildWeapon(Material.DIAMOND_SWORD, 4, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.BOW));
        safeGiveOrEquip(p, new ItemStack(Material.FISHING_ROD));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 5));
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
        safeGiveOrEquip(p, new ItemStack(Material.ARROW, 32));
    }
    private void equipBardKit(Player p) {
        safeGiveOrEquip(p, buildBardArmor(Material.IRON_HELMET));
        safeGiveOrEquip(p, buildBardArmor(Material.IRON_CHESTPLATE));
        safeGiveOrEquip(p, buildBardArmor(Material.IRON_LEGGINGS));
        safeGiveOrEquip(p, buildBardArmor(Material.IRON_BOOTS));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 3, 0, 0));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 8));
        safeGiveOrEquip(p, createSpeedPotion(2), 1);
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
    }
    private void equipBardPlusKit(Player p) {
        safeGiveOrEquip(p, buildBardPlusArmor(Material.IRON_HELMET));
        safeGiveOrEquip(p, buildBardPlusArmor(Material.IRON_CHESTPLATE));
        safeGiveOrEquip(p, buildBardPlusArmor(Material.IRON_LEGGINGS));
        safeGiveOrEquip(p, buildBardPlusArmor(Material.IRON_BOOTS));
        safeGiveOrEquip(p, buildWeapon(Material.IRON_SWORD, 5, 0, 3));
        safeGiveOrEquip(p, new ItemStack(Material.GOLDEN_APPLE, 12));
        safeGiveOrEquip(p, createSpeedPotion(2), 2);
        safeGiveOrEquip(p, new ItemStack(Material.COOKED_BEEF, 32));
    }

    private ItemStack createInfoItem(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        int level = data != null ? data.getLevel() : 0;
        long xp = data != null ? data.getXp() : 0;
        ItemStack item = new ItemStack(Material.EXP_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("" + ChatColor.LIGHT_PURPLE + ChatColor.BOLD + "Your Progress");
            meta.setLore(colorLore(Arrays.asList(ChatColor.GOLD + "Level: " + level, ChatColor.GRAY + "Current XP: " + xp)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createCloseButton() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "CLOSE");
            item.setItemMeta(meta);
        }
        return item;
    }

    // ===============================
    // INNER CLASSES
    // ===============================
    public static class KitGUIHolder implements InventoryHolder {
        private final Map<Integer, String> slotToKitId;
        public KitGUIHolder(Map<Integer, String> slotToKitId) { this.slotToKitId = slotToKitId; }
        public String getKitId(int rawSlot) { return slotToKitId != null ? slotToKitId.get(rawSlot) : null; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PreviewGUIHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class Kit {
        private final String id, displayName, description, permission;
        private final long cooldownSeconds;
        private final Material icon;
        private final boolean preview;
        private final Consumer<Player> action;

        public Kit(KitBuilder builder) {
            this.id = builder.id;
            this.displayName = builder.displayName;
            this.description = builder.description;
            this.permission = builder.permission;
            this.cooldownSeconds = builder.cooldownSeconds;
            this.icon = builder.icon;
            this.preview = builder.preview;
            this.action = builder.action;
        }

        public void apply(Player p) { if (action != null) action.accept(p); }
        public String getId() { return id; }
        public String getDisplayName() { return displayName; }
        public String getDescription() { return description; }
        public String getPermission() { return permission; }
        public long getCooldownSeconds() { return cooldownSeconds; }
        public Material getIcon() { return icon; }
        public boolean hasPreview() { return preview; }

        public static class KitBuilder {
            private String id, displayName, description, permission;
            private long cooldownSeconds;
            private Material icon = Material.CHEST;
            private boolean preview;
            private Consumer<Player> action;
            public KitBuilder id(String id) { this.id = id; return this; }
            public KitBuilder display(String display) { this.displayName = display; return this; }
            public KitBuilder desc(String desc) { this.description = desc; return this; }
            public KitBuilder permission(String perm) { this.permission = perm; return this; }
            public KitBuilder cooldown(long seconds) { this.cooldownSeconds = seconds; return this; }
            public KitBuilder icon(Material icon) { this.icon = icon; return this; }
            public KitBuilder preview(boolean preview) { this.preview = preview; return this; }
            public KitBuilder give(Consumer<Player> action) { this.action = action; return this; }
            public Kit build() { return new Kit(this); }
        }
    }
}
