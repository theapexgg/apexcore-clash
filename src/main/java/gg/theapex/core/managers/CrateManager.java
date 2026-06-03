package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.crates.CrateCosmeticType;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.gui.AdminItemGUI;
import gg.theapex.core.gui.CrateAdminGUI;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import gg.theapex.core.pets.PetManager;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.sets.SetBonus;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.*;

public class CrateManager {

    // ── Unique tag prefixed on every hologram stand's name ───────────────────
    // Invisible to players (§0§r renders as empty), but lets us identify OUR stands.
    private static final String HOLOGRAM_TAG = "§0§r";

    private final ApexCore plugin;
    private final Map<String, Crate>              crates          = new HashMap<>();
    private final Map<Location, String>           crateLocations  = new HashMap<>();
    private final Map<CrateCosmeticType, String>  loadedCosmetics = new HashMap<>();
    private CrateCosmeticType defaultCosmetic;

    private final Set<UUID>                            activeOpeners  = new HashSet<>();
    private final Map<Location, List<ArmorStand>>      crateHolograms = new HashMap<>();

    private File              cratesFile;
    private FileConfiguration cratesConfig;

    public CrateManager(ApexCore plugin) {
        this.plugin = plugin;
        createCratesFile();
        killOrphanedHolograms(); // nuke world-saved stands BEFORE spawning new ones
        loadCosmetics();
        loadCrates();
        loadLocations();
        registerListeners();
    }

    // ── File setup ────────────────────────────────────────────────────────────

    private void createCratesFile() {
        cratesFile = new File(plugin.getDataFolder(), "crates.yml");
        if (!cratesFile.exists()) {
            cratesFile.getParentFile().mkdirs();
            plugin.saveResource("crates.yml", false);
        }
        cratesConfig = YamlConfiguration.loadConfiguration(cratesFile);
    }

    public void saveConfig() {
        try {
            cratesConfig.save(cratesFile);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ── Cosmetics ─────────────────────────────────────────────────────────────

    public void loadCosmetics() {
        String defaultName = cratesConfig.getString("default-cosmetic", "gui");
        CrateCosmeticType def = CrateCosmeticType.byName(defaultName);
        if (def == null) {
            plugin.getLogger().warning("default-cosmetic value '" + defaultName + "' is invalid in crates.yml! Using 'gui'.");
            def = CrateCosmeticType.IN_GAME_UI;
        }
        this.defaultCosmetic = def;

        ConfigurationSection section = cratesConfig.getConfigurationSection("cosmetics");
        if (section == null) {
            plugin.getLogger().warning("No 'cosmetics' section found in crates.yml!");
            return;
        }

        loadedCosmetics.clear();
        for (String name : section.getKeys(false)) {
            CrateCosmeticType type = CrateCosmeticType.byName(name);
            if (type == null) continue;
            String permission = section.getString(name + ".permission");
            if (permission == null) continue;
            loadedCosmetics.put(type, permission);
        }

        plugin.getLogger().info("Loaded " + Math.max(loadedCosmetics.size(), 1) + " Crate Cosmetics");
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    private boolean listenersRegistered = false;

    public void registerListeners() {
        if (listenersRegistered) return;
        listenersRegistered = true;
        plugin.getServer().getPluginManager().registerEvents(new CrateAdminGUI(plugin), plugin);
    }

    // ── Crate loading ─────────────────────────────────────────────────────────

    public void loadCrates() {
        crates.clear();
        ConfigurationSection section = cratesConfig.getConfigurationSection("crates");
        if (section == null) {
            plugin.getLogger().warning("No 'crates' section found in crates.yml!");
            return;
        }

        for (String id : section.getKeys(false)) {
            String path = "crates." + id;

            String name       = color(cratesConfig.getString(path + ".name"));
            int glassColor    = cratesConfig.getInt(path + ".preview-glass");
            boolean hologramEnabled = cratesConfig.getBoolean(path + ".hologram-enabled", true);

            String cosmeticStr = cratesConfig.getString(path + ".cosmetic");
            CrateCosmeticType crateCosmetic = defaultCosmetic;
            if (cosmeticStr != null) {
                CrateCosmeticType parsed = CrateCosmeticType.byName(cosmeticStr);
                if (parsed != null) crateCosmetic = parsed;
            }

            List<String> hologramLines = colorList(cratesConfig.getStringList(path + ".hologram"));
            if (hologramLines.isEmpty()) {
                hologramLines.add(color("&b&l" + name.toUpperCase() + " CRATE"));
                hologramLines.add(color("&7(Right-Click to open)"));
            }

            String keyName      = color(cratesConfig.getString(path + ".key-name"));
            List<String> keyLore = colorList(cratesConfig.getStringList(path + ".key-lore"));
            ItemStack keyItem   = new ItemStack(Material.TRIPWIRE_HOOK);
            ItemMeta keyMeta    = keyItem.getItemMeta();
            keyMeta.setDisplayName(keyName);
            keyMeta.setLore(keyLore);
            keyMeta.addEnchant(Enchantment.DURABILITY, 1, true);
            keyMeta.addItemFlags(
                    ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                    ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_POTION_EFFECTS,
                    ItemFlag.HIDE_DESTROYS, ItemFlag.HIDE_PLACED_ON);
            keyItem.setItemMeta(keyMeta);

            List<CrateReward> rewards = new ArrayList<>();
            for (Map<?, ?> map : cratesConfig.getMapList(path + ".rewards")) {
                String rName    = color((String) map.get("name"));
                double chance   = map.get("chance") instanceof Number ? ((Number) map.get("chance")).doubleValue() : 0.0;
                boolean broadcast = map.containsKey("broadcast") && (Boolean) map.get("broadcast");
                List<String> cmds     = map.containsKey("commands") ? (List<String>) map.get("commands") : new ArrayList<>();
                List<String> rawItems = map.containsKey("items")    ? (List<String>) map.get("items")    : new ArrayList<>();
                int globalAmount      = map.containsKey("amount")   ? ((Number) map.get("amount")).intValue() : 1;
                List<String> processedItems = processItems(rawItems, globalAmount);

                Material previewMat = null;
                ItemStack richPreview = null;
                if (map.containsKey("preview-material")) {
                    String rawPreview = String.valueOf(map.get("preview-material")).trim();
                    PreviewParseResult parsed = parsePreviewMaterial(rawPreview);
                    if (parsed != null) {
                        previewMat = parsed.material;
                        if (parsed.data != 0) {
                            richPreview = new ItemStack(parsed.material, 1, parsed.data);
                        }
                    } else {
                        plugin.getLogger().warning("[Crates] Unknown preview-material '" + rawPreview
                                + "' in reward '" + rName + "' — falling back to item/command icon.");
                    }
                }

                CrateReward reward = new CrateReward(rName, previewMat, chance, broadcast, cmds, processedItems, globalAmount);
                if (richPreview != null) reward.setPreviewItem(richPreview);
                trySetPetPreview(reward);
                trySetSetPreview(reward);
                trySetGiveItemPreview(reward);
                rewards.add(reward);
            }

            crates.put(id, new Crate(id, name, keyItem, glassColor, rewards, hologramLines, hologramEnabled, crateCosmetic));
        }

        validateCrateTables();
    }

    /**
     * If any command in the reward is "pet give %player% <type> <level>" (or a legacy
     * "REPLACE_COMMAND_<type>_PET" placeholder), set a real PetManager-generated skull
     * as the preview item so the preview GUI shows the actual pet.
     */
    private void trySetPetPreview(CrateReward reward) {
        PetManager petManager = plugin.getPetManager();
        if (petManager == null) return;
        for (String cmd : reward.getCommands()) {
            String trimmed = cmd.trim();
            String lower = trimmed.toLowerCase();

            // ── Direct: "pet give %player%|<name> <type> <level>" ──
            if (lower.startsWith("pet give ")) {
                String[] parts = lower.split("\\s+");
                if (parts.length >= 4) {
                    String typeStr = parts[3];
                    int level = parts.length >= 5 ? parseIntSafe(parts[4], 1) : 1;
                    try {
                        PetType type = PetType.valueOf(typeStr.toUpperCase());
                        reward.setPreviewItem(petManager.createPetItem(type, level));
                        return;
                    } catch (IllegalArgumentException ignored) {}
                }
            }

            // ── Legacy placeholders: REPLACE_COMMAND_LION_PET / STRENGTH_PET / ...
            // (CrateOpenGUI.resolveCrateCommand expands these to "pet give <name> <type> 3")
            if (trimmed.toUpperCase().startsWith("REPLACE_COMMAND_")) {
                String token = trimmed.substring("REPLACE_COMMAND_".length()).trim().toUpperCase();
                int sp = token.indexOf(' ');
                if (sp > 0) token = token.substring(0, sp);
                PetType type = petTypeFromPlaceholder(token);
                if (type != null) {
                    reward.setPreviewItem(petManager.createPetItem(type, 3));
                    return;
                }
            }
        }
    }

    /**
     * If any command is "giveitem set_<setId>_random", creates a real set piece (varied slot
     * per set) so the preview GUI shows correct lore and distinct icons.
     */
    private void trySetSetPreview(CrateReward reward) {
        if (reward.getPreviewItem() != null) return;
        ItemManager itemManager = plugin.getItemManager();
        AdminItemGUI adminGui = plugin.getAdminItemGUI();
        if (itemManager == null) return;
        for (String cmd : reward.getCommands()) {
            String lower = cmd.trim().toLowerCase();
            if (!lower.startsWith("giveitem set_") || !lower.contains("_random")) continue;
            int start = "giveitem set_".length();
            int end = lower.indexOf("_random");
            if (end <= start) continue;
            String setId = lower.substring(start, end).toUpperCase();
            try {
                SetBonus set = SetBonus.valueOf(setId);
                Material slot = previewArmorSlotForSet(set);
                ItemStack piece = adminGui != null
                        ? adminGui.createSetPiecePublic(set, slot)
                        : itemManager.createSetPiece(set, slot);
                if (piece != null) {
                    reward.setPreviewItem(piece);
                }
                return;
            } catch (IllegalArgumentException ignored) {}
        }
    }

    /** Distinct armor slot per set so preview rows are not all chestplates. */
    private static Material previewArmorSlotForSet(SetBonus set) {
        switch (set) {
            case BLACKBEARD: return Material.DIAMOND_HELMET;
            case BARBOSSA: return Material.DIAMOND_CHESTPLATE;
            case DAVY_JONES: return Material.DIAMOND_LEGGINGS;
            case ARMANDO: return Material.DIAMOND_BOOTS;
            case AETHER: return Material.DIAMOND_HELMET;
            case OBLIVION: return Material.DIAMOND_LEGGINGS;
            case IMMORTAL: return Material.DIAMOND_CHESTPLATE;
            default: return Material.DIAMOND_CHESTPLATE;
        }
    }

    /**
     * Resolves giveitem commands to the real item stack for preview / 3D crate cosmetics.
     */
    private void trySetGiveItemPreview(CrateReward reward) {
        if (reward.getPreviewItem() != null) return;
        String itemId = pickGiveItemPreviewId(reward.getCommands());
        if (itemId == null) return;
        ItemStack preview = finishGiveItemPreviewStack(itemId, resolveGiveItemStack(itemId));
        if (preview != null) {
            reward.setPreviewItem(preview);
        }
    }

    /** Prefer weapons for multi-command jackpots; skip set_random (handled above). */
    private static String pickGiveItemPreviewId(List<String> commands) {
        if (commands == null || commands.isEmpty()) return null;
        String setPieceFallback = null;
        for (String cmd : commands) {
            String lower = cmd.trim().toLowerCase();
            if (!lower.startsWith("giveitem ")) continue;
            String[] parts = lower.split("\\s+");
            if (parts.length < 2) continue;
            String id = parts[1];
            if (id.contains("_random")) continue;
            if (id.contains("sword") || id.contains("axe") || id.contains("bow") || id.contains("rod")) {
                return id;
            }
            if (id.startsWith("set_")) {
                setPieceFallback = id;
            } else if (setPieceFallback == null) {
                setPieceFallback = id;
            }
        }
        return setPieceFallback;
    }

    private ItemStack resolveGiveItemStack(String itemId) {
        if (itemId == null || itemId.isEmpty()) return null;
        String id = itemId.toLowerCase();
        AdminItemGUI adminGui = plugin.getAdminItemGUI();
        if (adminGui != null) {
            ItemStack fromGui = adminGui.createItemFromId(id);
            if (fromGui != null) return fromGui.clone();
        }
        ItemManager items = plugin.getItemManager();
        if (items == null) return null;
        switch (id) {
            case "apex_god_bow":
                return plugin.getKitManager().createApexGodBow();
            case "p5u5_sword": {
                ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
                sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
                sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
                return sword;
            }
            case "p5u5_axe":
                return createP5U5AxePreview();
            case "p5u5_helmet":
                return items.createP5U5Armor(Material.DIAMOND_HELMET);
            case "p5u5_chestplate":
                return items.createP5U5Armor(Material.DIAMOND_CHESTPLATE);
            case "p5u5_leggings":
                return items.createP5U5Armor(Material.DIAMOND_LEGGINGS);
            case "p5u5_boots":
                return items.createP5U5Armor(Material.DIAMOND_BOOTS);
            case "corsairscleave":
                return items.createCorsairsCleave();
            case "warlordsfury":
                return items.createWarlordsFury();
            case "damagesword":
                return items.createDamageSword(5);
            case "damagesword_10":
                return items.createDamageSword(10);
            case "blackbeardsword":
                return items.createBlackbeardSword();
            case "immortalsword":
                return items.createImmortalSword();
            case "armandossword":
                return items.createArmandosSword();
            case "apex_god_sword":
                return items.createApexGodSword();
            case "apex_armandossword":
                return items.createArmandosSword();
            case "apex_blackbeardsword":
                return items.createBlackbeardSword();
            case "apex_immortalsword":
                return items.createImmortalSword();
            case "apex_damagesword_10":
                return items.applyPremiumWeaponCustomEnchants(items.createDamageSword(10));
            case "apex_corsairscleave":
                return items.createCorsairsCleave();
            case "apex_warlordsfury":
                return items.createWarlordsFury();
            case "jump_boost_splash":
                return items.createJumpBoostSplash(1);
            case "pot_instant_health_splash":
            case "instant_health_splash":
                return items.createInstantHealthSplash(1);
            case "book_common":
                return items.getMysteryBook("Common");
            case "book_rare":
                return items.getMysteryBook("Rare");
            case "book_legendary":
                return items.getMysteryBook("Legendary");
            case "vault_unlocker":
                return items.createPrivateVaultUnlocker();
            case "mobcoin_booster":
                return items.createMobcoinBooster();
            case "money_pouch_small":
                return plugin.getMoneyPouchManager() != null
                        ? plugin.getMoneyPouchManager().createPouch("small") : null;
            case "money_pouch_medium":
                return plugin.getMoneyPouchManager() != null
                        ? plugin.getMoneyPouchManager().createPouch("medium") : null;
            case "money_pouch_large":
                return plugin.getMoneyPouchManager() != null
                        ? plugin.getMoneyPouchManager().createPouch("large") : null;
            case "damageaxe":
                return items.createDamageAxe(5);
            case "damageaxe_10":
                return items.createDamageAxe(10);
            case "apex_damageaxe_10":
                return items.applyPremiumWeaponCustomEnchants(items.createDamageAxe(10));
            case "redeemwarrior":
                return items.createRankNametag("Warrior");
            case "redeemvanguard":
                return items.createRankNametag("Vanguard");
            case "redeemserpent":
                return items.createRankNametag("Serpent");
            case "redeemapex":
                return items.createRankNametag("APEX");
            default:
                break;
        }
        if (id.startsWith("set_")) {
            return resolveSetGiveItemPreview(id, adminGui, items);
        }
        return null;
    }

    private ItemStack createP5U5AxePreview() {
        ItemStack axe = new ItemStack(Material.DIAMOND_AXE);
        axe.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        axe.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        return axe;
    }

    private ItemStack finishGiveItemPreviewStack(String itemId, ItemStack stack) {
        if (stack == null) return null;
        ItemManager items = plugin.getItemManager();
        if (items != null && items.isPremiumCrateWeaponId(itemId)) {
            stack = items.applyPremiumWeaponCustomEnchants(stack);
        }
        stripAdminGuiLore(stack);
        return stack;
    }

    private ItemStack resolveSetGiveItemPreview(String id, AdminItemGUI adminGui, ItemManager items) {
        String remainder = id.substring(4);
        SetBonus matchedSet = null;
        String materialPart = null;
        for (SetBonus set : SetBonus.values()) {
            String enumKey = set.name().toLowerCase();
            if (remainder.startsWith(enumKey + "_")) {
                matchedSet = set;
                materialPart = remainder.substring(enumKey.length() + 1).toUpperCase();
                break;
            }
        }
        if (matchedSet == null || materialPart == null) return null;
        Material mat = Material.matchMaterial(materialPart);
        if (mat == null) {
            mat = Material.matchMaterial("DIAMOND_" + materialPart);
        }
        if (mat == null) return null;
        if (adminGui != null) {
            return adminGui.createSetPiecePublic(matchedSet, mat);
        }
        return items.createSetPiece(matchedSet, mat);
    }

    private static void stripAdminGuiLore(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) return;
        List<String> cleaned = new ArrayList<>();
        for (String line : meta.getLore()) {
            String plain = ChatColor.stripColor(line);
            if (plain != null && plain.toLowerCase().contains("left-click to receive item")) continue;
            if (plain != null && plain.toLowerCase().startsWith("id: ")) continue;
            cleaned.add(line);
        }
        meta.setLore(cleaned);
        item.setItemMeta(meta);
    }

    private static PetType petTypeFromPlaceholder(String token) {
        switch (token) {
            case "LION_PET":
            case "STRENGTH_PET":
                return PetType.LION;
            case "RHINO_PET":
            case "ABSORPTION_PET":
                return PetType.RHINO;
            case "CHEETAH_PET":
            case "SPEED_PET":
                return PetType.CHEETAH;
            case "CAGE_PET":
                return PetType.CAGE;
            default:
                return null;
        }
    }

    private static int parseIntSafe(String s, int fallback) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }

    /**
     * Parses a preview-material string into a {@link Material} (+ optional sub-data) for use
     * in the crate preview GUI. Supports the following shapes, matching the formats already
     * used across crates.yml:
     *   - "DIAMOND_SWORD"                  → material only
     *   - "POTION 1 8270"                  → "<MATERIAL> [amount] <data>" (1.8 potion variants)
     *   - "POTION:8270"                    → "<MATERIAL>:<data>"
     *   - "383:91"                         → "<numeric-id>:<data>" (1.8 mob heads etc.)
     * Returns {@code null} when the input cannot be resolved to a real Material.
     */
    private PreviewParseResult parsePreviewMaterial(String raw) {
        if (raw == null) return null;
        String input = raw.trim();
        if (input.isEmpty()) return null;

        String[] parts = input.split("\\s+");
        String head = parts[0];

        Material material = null;
        short data = 0;

        if (head.contains(":")) {
            String[] split = head.split(":", 2);
            material = resolveMaterial(split[0]);
            data = parseShortSafe(split[1], (short) 0);
        } else {
            material = resolveMaterial(head);
        }

        if (material == null) return null;

        // "<MATERIAL> <amount> <data>"  →  data is the third token (1.8 item style)
        if (parts.length >= 3) {
            data = parseShortSafe(parts[2], data);
        } else if (parts.length == 2) {
            // "<MATERIAL> <data>" — only when token clearly looks like sub-data
            data = parseShortSafe(parts[1], data);
        }

        return new PreviewParseResult(material, data);
    }

    @SuppressWarnings("deprecation")
    private Material resolveMaterial(String token) {
        if (token == null) return null;
        String upper = token.toUpperCase();
        // 1.8 compatibility aliases used by modern-style config names.
        if (upper.equals("SPLASH_POTION")) upper = "POTION";
        Material mat = Material.matchMaterial(upper);
        if (mat != null) return mat;
        // Numeric ID support (legacy 1.8 IDs like "383" for MONSTER_EGG).
        try {
            int id = Integer.parseInt(token);
            return Material.getMaterial(id);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static short parseShortSafe(String s, short fallback) {
        try { return Short.parseShort(s); } catch (NumberFormatException e) { return fallback; }
    }

    private static final class PreviewParseResult {
        final Material material;
        final short data;
        PreviewParseResult(Material material, short data) { this.material = material; this.data = data; }
    }

    /**
     * Runtime sanity checks for reward configuration quality.
     * Logs warnings for malformed tables without crashing live usage.
     */
    private void validateCrateTables() {
        for (Crate crate : crates.values()) {
            double total = 0.0D;
            int badChanceCount = 0;
            for (CrateReward reward : crate.getRewards()) {
                if (reward.getChance() <= 0.0D) {
                    badChanceCount++;
                } else {
                    total += reward.getChance();
                }
            }

            if (badChanceCount > 0) {
                plugin.getLogger().warning("[Crates] " + crate.getId() + " has " + badChanceCount + " reward(s) with non-positive chance.");
            }
            // Some crate tables are intentionally under 100 to reserve "no roll" space
            // or are hand-tuned and not normalized. Warn only on clearly bad totals.
            if (total < 80.0D || total > 120.0D) {
                plugin.getLogger().warning("[Crates] " + crate.getId() + " total chance is " + String.format("%.2f", total)
                        + " (expected around 100.0 for clean balancing).");
            }
        }
    }

    private List<String> processItems(List<String> rawItems, int globalAmount) {
        List<String> processed = new ArrayList<>();
        for (String item : rawItems) {
            if (item.trim().isEmpty()) continue;
            if (item.equalsIgnoreCase("ENCHANTED_GOLDEN_APPLE")) {
                processed.add("GOLDEN_APPLE " + globalAmount + " 1");
            } else {
                String[] parts = item.split(" ");
                processed.add(parts.length == 1 ? item + " " + globalAmount : item);
            }
        }
        return processed;
    }

    // ── Unified reload ────────────────────────────────────────────────────────
    // ALL internal reload paths must go through here — never call
    // loadCrates() + loadLocations() separately from public methods.

    public void reload() {
        loadCosmetics();
        loadCrates();
        loadLocations(); // despawns old holograms + respawns fresh ones
    }

    // ── Locations ─────────────────────────────────────────────────────────────

    private Location normalizeLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public void addLocation(Location loc, String crateId) {
        crateLocations.put(normalizeLocation(loc), crateId);
        saveLocations();
        spawnHologram(loc, getCrate(crateId));
    }

    public void removeLocation(Location loc) {
        crateLocations.remove(normalizeLocation(loc));
        saveLocations();
        despawnHologram(loc);
    }

    public Crate getCrateAt(Location loc) {
        String id = crateLocations.get(normalizeLocation(loc));
        return id != null ? crates.get(id) : null;
    }

    private void saveLocations() {
        List<String> list = new ArrayList<>();
        for (Map.Entry<Location, String> entry : crateLocations.entrySet()) {
            Location loc = entry.getKey();
            if (loc.getWorld() == null) continue;
            list.add(loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + "," + entry.getValue());
        }
        cratesConfig.set("locations", list);
        saveConfig();
    }

    private void loadLocations() {
        despawnAllHolograms();
        crateLocations.clear();
        if (!cratesConfig.contains("locations")) return;

        for (String s : cratesConfig.getStringList("locations")) {
            try {
                String[] parts = s.split(",");
                org.bukkit.World w = org.bukkit.Bukkit.getWorld(parts[0]);
                if (w == null) continue;
                Location loc = new Location(w, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                crateLocations.put(loc, parts[4]);
                spawnHologram(loc, getCrate(parts[4]));
            } catch (Exception ignored) {}
        }
    }

    // ── Holograms ─────────────────────────────────────────────────────────────

    public void spawnHologram(Location loc, Crate crate) {
        despawnHologram(loc); // always clean before spawning

        if (crate == null || !crate.isHologramEnabled()
                || crate.getHologram() == null || crate.getHologram().isEmpty()) return;

        List<ArmorStand> stands = new ArrayList<>();
        double yOffset = 1.2 + (crate.getHologram().size() * 0.25);
        Location spawnLoc = loc.clone().add(0.5, yOffset, 0.5);

        for (String line : crate.getHologram()) {
            ArmorStand stand = spawnLoc.getWorld().spawn(spawnLoc, ArmorStand.class);
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setRemoveWhenFarAway(false);
            // ── HOLOGRAM_TAG prefix: invisible to players, used for precise cleanup ──
            stand.setCustomName(HOLOGRAM_TAG + ChatColor.translateAlternateColorCodes('&', line));
            stand.setCustomNameVisible(true);
            stands.add(stand);
            spawnLoc.subtract(0, 0.25, 0);
        }

        crateHolograms.put(normalizeLocation(loc), stands);
    }

    public void despawnHologram(Location loc) {
        List<ArmorStand> stands = crateHolograms.remove(normalizeLocation(loc));
        if (stands == null) return;
        for (ArmorStand stand : stands) {
            if (stand != null && stand.isValid()) stand.remove();
        }
    }

    public void despawnAllHolograms() {
        for (List<ArmorStand> stands : crateHolograms.values()) {
            for (ArmorStand stand : stands) {
                if (stand != null && stand.isValid()) stand.remove();
            }
        }
        crateHolograms.clear();
    }

    /**
     * Removes world-persisted hologram stands left over from previous server sessions.
     * Only removes stands tagged with HOLOGRAM_TAG — never touches other plugins' entities.
     */
    private void killOrphanedHolograms() {
        for (org.bukkit.World world : plugin.getServer().getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (stand.isCustomNameVisible()
                        && stand.getCustomName() != null
                        && stand.getCustomName().startsWith(HOLOGRAM_TAG)) {
                    stand.remove();
                }
            }
        }
    }

    // ── Admin operations ──────────────────────────────────────────────────────

    public void giveKey(Player p, String crateId, int amount) {
        Crate crate = getCrate(crateId);
        if (crate == null) { p.sendMessage(ChatColor.RED + "Invalid crate."); return; }
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(amount);
        if (p.getInventory().firstEmpty() != -1) p.getInventory().addItem(key);
        else p.getWorld().dropItemNaturally(p.getLocation(), key);
        p.sendMessage(ChatColor.GREEN + "Received x" + amount + " " + crate.getDisplayName() + " Key!");
    }

    public void toggleHologram(String crateId) {
        boolean current = cratesConfig.getBoolean("crates." + crateId + ".hologram-enabled", true);
        cratesConfig.set("crates." + crateId + ".hologram-enabled", !current);
        saveConfig();
        reload(); // ✅ single path — never double-spawn
    }

    public void cycleCosmetic(String crateId) {
        Crate crate = getCrate(crateId);
        if (crate == null) return;
        CrateCosmeticType[] types = CrateCosmeticType.values();
        int currentIndex = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == crate.getCosmeticType()) { currentIndex = i; break; }
        }
        cratesConfig.set("crates." + crateId + ".cosmetic", types[(currentIndex + 1) % types.length].getName());
        saveConfig();
        reload(); // ✅ consistent with toggleHologram
    }

    public void updateRewardChance(String crateId, int index, double change) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> reward = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        double chance = reward.containsKey("chance") ? ((Number) reward.get("chance")).doubleValue() : 0.0;
        chance = Math.max(0.0, Math.round((chance + change) * 100.0) / 100.0);
        reward.put("chance", chance);
        list.set(index, reward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates(); // rewards-only change — no need to reload holograms
    }

    public void addCrateReward(String crateId, ItemStack item) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        Map<String, Object> newReward = new LinkedHashMap<>();
        String itemName = item.hasItemMeta() && item.getItemMeta().hasDisplayName()
                ? item.getItemMeta().getDisplayName() : item.getType().name();
        newReward.put("name", itemName.replace("§", "&"));
        newReward.put("chance", 10.0);
        newReward.put("broadcast", false);
        newReward.put("items", Collections.singletonList(itemToString(item)));
        list.add(newReward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    public void removeCrateReward(String crateId, int index) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        list.remove(index);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    // ── Item serialization ────────────────────────────────────────────────────

    public String itemToString(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return "";
        StringBuilder sb = new StringBuilder();

        if (item.getType() == Material.GOLDEN_APPLE && item.getDurability() == 1) {
            sb.append("ENCHANTED_GOLDEN_APPLE");
        } else {
            sb.append(item.getType().name());
            if (item.getDurability() != 0) sb.append(":").append(item.getDurability());
        }

        sb.append(" ").append(item.getAmount());

        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta.hasDisplayName())
                sb.append(" name:").append(meta.getDisplayName().replace("§", "&").replace(" ", "_"));
            if (meta.hasLore()) {
                sb.append(" lore:");
                List<String> lore = meta.getLore();
                for (int i = 0; i < lore.size(); i++) {
                    sb.append(lore.get(i).replace("§", "&").replace(" ", "_"));
                    if (i < lore.size() - 1) sb.append("|");
                }
            }
            if (meta.hasEnchants()) {
                for (Map.Entry<Enchantment, Integer> entry : meta.getEnchants().entrySet())
                    sb.append(" ").append(entry.getKey().getName()).append(":").append(entry.getValue());
            }
        }
        return sb.toString();
    }

    public ItemStack parseItem(String str) {
        try {
            if (str == null || str.trim().isEmpty()) return null;
            String[] args = str.split(" ");
            if (args.length == 0) return null;

            String matName = args[0].toUpperCase();
            if (matName.equals("ENCHANTED_GOLDEN_APPLE")) {
                int amt = args.length > 1 ? Integer.parseInt(args[1]) : 1;
                return StackableItemUtil.createEnchantedGoldenApple(amt);
            }

            Material mat = Material.matchMaterial(matName);
            short explicitData = 0;
            boolean hasExplicitData = false;

            if (mat == null && args[0].contains(":")) {
                String[] split = args[0].split(":");
                mat = Material.matchMaterial(split[0]);
                try { explicitData = Short.parseShort(split[1]); hasExplicitData = true; }
                catch (NumberFormatException ignored) {}
            }

            if (mat == null) {
                plugin.getLogger().warning("[Crates] Unknown material in parseItem: '" + args[0] + "' (raw: '" + str + "')");
                return null;
            }

            int amount  = args.length > 1 ? Integer.parseInt(args[1]) : 1;
            short data  = explicitData;
            int startIndex = 2;

            if (!hasExplicitData && args.length > 2 && args[2].matches("\\d+") && !args[2].contains(":")) {
                data = Short.parseShort(args[2]);
                startIndex = 3;
            }

            if (mat == Material.POTION) {
                amount = 1;
            }

            ItemStack item  = new ItemStack(mat, amount, data);
            ItemMeta meta   = item.getItemMeta();
            List<String> loreLines = new ArrayList<>();

            for (int i = startIndex; i < args.length; i++) {
                String arg = args[i];
                if (arg.toLowerCase().startsWith("name:")) {
                    meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', arg.substring(5).replace("_", " ")));
                } else if (arg.toLowerCase().startsWith("lore:")) {
                    for (String line : arg.substring(5).replace("_", " ").split("\\|"))
                        loreLines.add(ChatColor.translateAlternateColorCodes('&', line));
                } else if (arg.contains(":")) {
                    try {
                        String[] ench = arg.split(":");
                        Enchantment e = getEnchantment(ench[0]);
                        if (e != null) meta.addEnchant(e, Integer.parseInt(ench[1]), true);
                    } catch (Exception ignored) {}
                }
            }

            if (!loreLines.isEmpty()) meta.setLore(loreLines);
            item.setItemMeta(meta);
            return StackableItemUtil.normalize(item);

        } catch (Exception e) {
            plugin.getLogger().warning("[Crates] parseItem failed for '" + str + "': " + e.getMessage());
            return null;
        }
    }

    private Enchantment getEnchantment(String name) {
        name = name.toLowerCase();
        switch (name) {
            case "sharpness":             return Enchantment.DAMAGE_ALL;
            case "protection":            return Enchantment.PROTECTION_ENVIRONMENTAL;
            case "fire_protection":       return Enchantment.PROTECTION_FIRE;
            case "feather_falling":       return Enchantment.PROTECTION_FALL;
            case "blast_protection":      return Enchantment.PROTECTION_EXPLOSIONS;
            case "projectile_protection": return Enchantment.PROTECTION_PROJECTILE;
            case "respiration":           return Enchantment.OXYGEN;
            case "aqua_affinity":         return Enchantment.WATER_WORKER;
            case "thorns":                return Enchantment.THORNS;
            case "unbreaking":            return Enchantment.DURABILITY;
            case "efficiency":            return Enchantment.DIG_SPEED;
            case "silk_touch":            return Enchantment.SILK_TOUCH;
            case "fortune":               return Enchantment.LOOT_BONUS_BLOCKS;
            case "power":                 return Enchantment.ARROW_DAMAGE;
            case "punch":                 return Enchantment.ARROW_KNOCKBACK;
            case "flame":                 return Enchantment.ARROW_FIRE;
            case "infinity":              return Enchantment.ARROW_INFINITE;
            case "luck_of_the_sea":       return Enchantment.LUCK;
            case "lure":                  return Enchantment.LURE;
            case "depth_strider":         return Enchantment.DEPTH_STRIDER;
            case "fire_aspect":           return Enchantment.FIRE_ASPECT;
            case "looting":               return Enchantment.LOOT_BONUS_MOBS;
            case "knockback":             return Enchantment.KNOCKBACK;
            default:                      return Enchantment.getByName(name.toUpperCase());
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private List<String> colorList(List<String> list) {
        if (list == null) return new ArrayList<>();
        List<String> colored = new ArrayList<>();
        for (String s : list) colored.add(color(s));
        return colored;
    }

    public boolean isCrateTitle(String title) {
        for (Crate crate : crates.values()) {
            if ((CrateOpenGUI.TITLE_PREFIX + crate.getDisplayName()).equals(title)) return true;
        }
        return false;
    }

    public boolean isKey(ItemStack item, Crate crate) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName());
    }

    public boolean isOpening(Player player) { return activeOpeners.contains(player.getUniqueId()); }
    public void addOpener(Player player)    { activeOpeners.add(player.getUniqueId()); }
    public void removeOpener(Player player) { activeOpeners.remove(player.getUniqueId()); }

    // ── Open / Preview ────────────────────────────────────────────────────────

    public void open(Player player, Crate crate, ItemStack key) {
        if (player == null || crate == null) return;
        final boolean skipAnimation = player.isSneaking();

        // Let preview close finish before starting a roll (fixes F6/ESC → open race on 1.8).
        if (isPreviewOpen(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> open(player, crate, key), 1L);
            return;
        }

        if (isOpening(player)) {
            if (CrateOpenGUI.hasActiveSession(player)) {
                if (skipAnimation) {
                    CrateOpenGUI.abortStaleSession(player, true);
                } else {
                    player.sendMessage(ChatColor.RED + "Please wait until your current crate animation finishes!");
                    return;
                }
            }
            removeOpener(player);
            CrateOpenGUI.abortStaleSession(player, false);
        }

        ItemStack held = player.getItemInHand();
        if (!isKey(held, crate)) {
            player.sendMessage(ChatColor.RED + "You must hold a "
                    + crate.getDisplayName() + ChatColor.RED + " Key to open this!");
            return;
        }

        final int keySlot = player.getInventory().getHeldItemSlot();
        CrateCosmeticType handler = crate.getCosmeticType() != null
                ? crate.getCosmeticType()
                : (defaultCosmetic != null ? defaultCosmetic : CrateCosmeticType.IN_GAME_UI);

        addOpener(player);

        boolean started;
        if (skipAnimation) {
            CrateOpenGUI.giveInstantReward(player, crate);
            started = true;
        } else if (handler == CrateCosmeticType.IN_GAME_UI) {
            started = CrateOpenGUI.begin(player, crate);
        } else {
            handler.open(player, crate, null);
            started = isOpening(player);
        }

        if (!started) {
            removeOpener(player);
            player.sendMessage(ChatColor.RED + "Could not start crate animation. Your key was not used.");
            return;
        }

        CrateOpenGUI.consumeKey(player, keySlot);
    }

    public boolean isPreviewOpen(Player player) {
        if (player == null || !player.isOnline()) return false;
        Inventory top = player.getOpenInventory().getTopInventory();
        return CratePreviewGUI.isPreviewInventory(top);
    }

    public void awardCrateOpenXp(Player player) {
        if (player == null) return;
        int progressionXp = plugin.getConfig().getInt("progression-xp.crate-open", 10);
        plugin.getPlayerDataManager().addProgressionXp(player, progressionXp);
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.OPEN_CRATES, 1);
        }
    }

    /**
     * Call once after PetManager has been initialised to back-fill pet skull previews
     * for any crate rewards whose command pattern was already parsed at load time.
     */
    public void refreshPetPreviews() {
        for (Crate crate : crates.values()) {
            for (CrateReward reward : crate.getRewards()) {
                if (reward.getPreviewItem() == null) {
                    trySetPetPreview(reward);
                    trySetSetPreview(reward);
                }
            }
        }
    }

    public void preview(Player player, Crate crate) {
        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory() != null
                && player.getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING)
            return;
        CratePreviewGUI.open(player, crate);
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    public Crate getCrate(String id)               { return crates.get(id); }
    public Collection<Crate> getCrates()           { return crates.values(); }
    public Map<CrateCosmeticType, String> getLoadedCosmetics() { return loadedCosmetics; }
    public CrateCosmeticType getDefaultCosmetic()  { return defaultCosmetic; }
    public Map<Location, String> getCrateLocations() { return crateLocations; }

    public Crate getCrateByKey(ItemStack item) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK
                || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        for (Crate crate : crates.values()) {
            if (item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName()))
                return crate;
        }
        return null;
    }
}
