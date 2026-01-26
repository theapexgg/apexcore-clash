package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class CrateManager {

    private final ApexCore plugin;
    private final Map<String, Crate> crates = new HashMap<>();
    private final Map<Location, String> crateLocations = new HashMap<>();

    private File cratesFile;
    private FileConfiguration cratesConfig;

    public CrateManager(ApexCore plugin) {
        this.plugin = plugin;
        createCratesFile();
        loadCrates();
        loadLocations();
    }

    private void createCratesFile() {
        cratesFile = new File(plugin.getDataFolder(), "crates.yml");
        if (!cratesFile.exists()) {
            cratesFile.getParentFile().mkdirs();
            plugin.saveResource("crates.yml", false);
        }
        cratesConfig = YamlConfiguration.loadConfiguration(cratesFile);
    }

    public void loadCrates() {
        crates.clear();
        cratesConfig = YamlConfiguration.loadConfiguration(cratesFile);
        ConfigurationSection section = cratesConfig.getConfigurationSection("crates");

        if (section == null) {
            plugin.getLogger().warning("No 'crates' section found in crates.yml!");
            return;
        }

        for (String id : section.getKeys(false)) {
            String path = "crates." + id;
            String name = color(cratesConfig.getString(path + ".name"));
            int glassColor = cratesConfig.getInt(path + ".preview-glass");

            // Key Item
            String keyName = color(cratesConfig.getString(path + ".key-name"));
            List<String> keyLore = colorList(cratesConfig.getStringList(path + ".key-lore"));
            ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK);
            ItemMeta meta = key.getItemMeta();
            meta.setDisplayName(keyName);
            meta.setLore(keyLore);
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            key.setItemMeta(meta);

            // Rewards
            List<CrateReward> rewards = new ArrayList<>();
            List<Map<?, ?>> list = cratesConfig.getMapList(path + ".rewards");

            for (Map<?, ?> map : list) {
                String rName = color((String) map.get("name"));
                double chance = (map.get("chance") instanceof Number) ? ((Number) map.get("chance")).doubleValue() : 0.0;
                boolean broadcast = map.containsKey("broadcast") && (Boolean) map.get("broadcast");
                List<String> cmds = map.containsKey("commands") ? (List<String>) map.get("commands") : new ArrayList<>();
                List<String> rawItems = map.containsKey("items") ? (List<String>) map.get("items") : new ArrayList<>();

                // AMOUNT SUPPORT
                int globalAmount = map.containsKey("amount") ? ((Number) map.get("amount")).intValue() : 1;

                // PROCESS ITEMS (Fixed logic to prevent Data corruption)
                List<String> processedItems = processItems(rawItems, globalAmount);

                // PREVIEW MATERIAL
                Material previewMat = null;
                if (map.containsKey("preview-material")) {
                    try {
                        previewMat = Material.valueOf(((String) map.get("preview-material")).toUpperCase());
                    } catch (Exception ignored) {}
                }

                CrateReward reward = new CrateReward(rName, previewMat, chance, broadcast, cmds, processedItems, globalAmount);
                rewards.add(reward);
            }

            Crate crate = new Crate(id, name, key, glassColor, rewards);
            crates.put(id, crate);
            plugin.getLogger().info("Loaded Crate: " + id + " (" + rewards.size() + " rewards)");
        }
    }

    // --- ITEM PROCESSOR (FIXED: Prevent appending amount if one exists) ---
    private List<String> processItems(List<String> rawItems, int globalAmount) {
        List<String> processed = new ArrayList<>();
        for (String item : rawItems) {
            if (item.trim().isEmpty()) continue;

            // GOD APPLE FIX (1.8.8)
            if (item.equalsIgnoreCase("ENCHANTED_GOLDEN_APPLE")) {
                processed.add("GOLDEN_APPLE " + globalAmount + " 1"); // Force Data 1
            } else {
                String[] parts = item.split(" ");

                // If it's just "DIAMOND" -> append global amount "DIAMOND 5"
                if (parts.length == 1) {
                    processed.add(item + " " + globalAmount);
                }
                // If it's "ENDER_PEARL 16" -> keep it as is.
                // DO NOT append global amount, or it becomes "ENDER_PEARL 16 1" (Data 1 = Glitch)
                else {
                    processed.add(item);
                }
            }
        }
        return processed;
    }

    // --- Location Logic ---
    public void addLocation(Location loc, String crateId) {
        crateLocations.put(loc, crateId);
        saveLocations();
    }

    public void removeLocation(Location loc) {
        crateLocations.remove(loc);
        saveLocations();
    }

    public Crate getCrateAt(Location loc) {
        String id = crateLocations.get(loc);
        return (id != null) ? crates.get(id) : null;
    }

    private void saveLocations() {
        List<String> list = new ArrayList<>();
        for (Map.Entry<Location, String> entry : crateLocations.entrySet()) {
            Location loc = entry.getKey();
            if (loc.getWorld() == null) continue;
            String s = loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + "," + entry.getValue();
            list.add(s);
        }
        cratesConfig.set("locations", list);
        try { cratesConfig.save(cratesFile); } catch (Exception e) { e.printStackTrace(); }
    }

    private void loadLocations() {
        crateLocations.clear();
        if (!cratesConfig.contains("locations")) return;
        for (String s : cratesConfig.getStringList("locations")) {
            try {
                String[] parts = s.split(",");
                org.bukkit.World w = org.bukkit.Bukkit.getWorld(parts[0]);
                if (w != null) crateLocations.put(new Location(w, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])), parts[4]);
            } catch (Exception ignored) {}
        }
    }

    // --- Key Logic ---
    public Crate getCrate(String id) { return crates.get(id); }

    public Crate getCrateByKey(ItemStack item) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        for (Crate crate : crates.values()) {
            if (item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName())) return crate;
        }
        return null;
    }

    // Check specific crate key in inventory
    public ItemStack getSpecificCrateKey(Crate crate, org.bukkit.inventory.Inventory inv) {
        for (ItemStack item : inv.getContents()) {
            if (item != null &&
                    item.getType() == Material.TRIPWIRE_HOOK &&
                    item.hasItemMeta() &&
                    item.getItemMeta().hasDisplayName() &&
                    item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName())) {
                return item;
            }
        }
        return null;
    }

    // Generic check
    public ItemStack getCrateByKey(org.bukkit.inventory.Inventory inv) {
        for (ItemStack item : inv.getContents()) {
            if (item != null && getCrateByKey(item) != null) {
                return item;
            }
        }
        return null;
    }

    public void giveKey(Player p, String crateId, int amount) {
        Crate crate = getCrate(crateId);
        if (crate == null) { p.sendMessage(ChatColor.RED + "Invalid crate."); return; }
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(amount);
        if (p.getInventory().firstEmpty() != -1) p.getInventory().addItem(key);
        else p.getWorld().dropItemNaturally(p.getLocation(), key);
        p.sendMessage(ChatColor.GREEN + "Received x" + amount + " " + crate.getDisplayName() + " Key!");
    }

    // --- ITEM PARSING (Robust) ---
    public ItemStack parseItem(String str) {
        try {
            String[] args = str.split(" ");
            if (args.length == 0) return new ItemStack(Material.STONE);

            String matName = args[0].toUpperCase();

            // 1. GOD APPLE FIX
            if (matName.equals("ENCHANTED_GOLDEN_APPLE")) {
                int amount = (args.length > 1) ? Integer.parseInt(args[1]) : 1;
                return new ItemStack(Material.GOLDEN_APPLE, amount, (short) 1);
            }

            // 2. Material Parsing
            Material mat = Material.matchMaterial(matName);
            short explicitData = 0;
            boolean hasExplicitData = false;

            // Handle "WOOL:14" format
            if (mat == null && args[0].contains(":")) {
                String[] split = args[0].split(":");
                mat = Material.matchMaterial(split[0]);
                try {
                    explicitData = Short.parseShort(split[1]);
                    hasExplicitData = true;
                } catch (NumberFormatException ignored) {}
            }

            if (mat == null) {
                plugin.getLogger().warning("Invalid material in crate reward: " + str);
                return new ItemStack(Material.STONE); // Fallback
            }

            int amount = (args.length > 1) ? Integer.parseInt(args[1]) : 1;

            // 3. Data Parsing (Argument 2) - ONLY if valid number
            // Standard format: MAT AMOUNT DATA ENCHANTS...
            short data = explicitData;
            int startIndex = 2;

            if (!hasExplicitData && args.length > 2) {
                // Only treat 3rd arg as data if it's purely numeric and NOT "name:" or "lore:"
                if (args[2].matches("\\d+") && !args[2].contains(":")) {
                    data = Short.parseShort(args[2]);
                    startIndex = 3;
                }
            }

            ItemStack item = new ItemStack(mat, amount, data);
            ItemMeta meta = item.getItemMeta();

            // 4. Meta Parsing (Enchants, Name, Lore)
            List<String> loreLines = new ArrayList<>();

            for (int i = startIndex; i < args.length; i++) {
                String arg = args[i];

                if (arg.toLowerCase().startsWith("name:")) {
                    String name = ChatColor.translateAlternateColorCodes('&', arg.substring(5).replace("_", " "));
                    meta.setDisplayName(name);
                }
                else if (arg.toLowerCase().startsWith("lore:")) {
                    String rawLore = arg.substring(5).replace("_", " ");
                    String[] lines = rawLore.split("\\|");
                    for (String line : lines) {
                        loreLines.add(ChatColor.translateAlternateColorCodes('&', line));
                    }
                }
                else if (arg.contains(":")) {
                    // Enchants (sharpness:5)
                    try {
                        String[] ench = arg.split(":");
                        Enchantment e = getEnchantment(ench[0]);
                        if (e != null) {
                            meta.addEnchant(e, Integer.parseInt(ench[1]), true);
                        }
                    } catch (Exception ignored) {}
                }
            }

            if (!loreLines.isEmpty()) {
                meta.setLore(loreLines);
            }

            item.setItemMeta(meta);
            return item;

        } catch (Exception e) {
            plugin.getLogger().severe("Error parsing item: " + str);
            e.printStackTrace();
            return new ItemStack(Material.BEDROCK);
        }
    }

    // --- HELPER: ENCHANT MAPPER ---
    private Enchantment getEnchantment(String name) {
        name = name.toLowerCase();
        switch (name) {
            case "sharpness": return Enchantment.DAMAGE_ALL;
            case "protection": return Enchantment.PROTECTION_ENVIRONMENTAL;
            case "fire_protection": return Enchantment.PROTECTION_FIRE;
            case "feather_falling": return Enchantment.PROTECTION_FALL;
            case "blast_protection": return Enchantment.PROTECTION_EXPLOSIONS;
            case "projectile_protection": return Enchantment.PROTECTION_PROJECTILE;
            case "respiration": return Enchantment.OXYGEN;
            case "aqua_affinity": return Enchantment.WATER_WORKER;
            case "thorns": return Enchantment.THORNS;
            case "unbreaking": return Enchantment.DURABILITY;
            case "efficiency": return Enchantment.DIG_SPEED;
            case "silk_touch": return Enchantment.SILK_TOUCH;
            case "fortune": return Enchantment.LOOT_BONUS_BLOCKS;
            case "power": return Enchantment.ARROW_DAMAGE;
            case "punch": return Enchantment.ARROW_KNOCKBACK;
            case "flame": return Enchantment.ARROW_FIRE;
            case "infinity": return Enchantment.ARROW_INFINITE;
            case "luck_of_the_sea": return Enchantment.LUCK;
            case "lure": return Enchantment.LURE;
            case "depth_strider": return Enchantment.DEPTH_STRIDER;
            case "fire_aspect": return Enchantment.FIRE_ASPECT; // Added missing one
            case "looting": return Enchantment.LOOT_BONUS_MOBS;
            case "knockback": return Enchantment.KNOCKBACK;
            default: return Enchantment.getByName(name.toUpperCase());
        }
    }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
    private List<String> colorList(List<String> list) {
        if (list == null) return new ArrayList<>();
        return list.stream().map(this::color).collect(Collectors.toList());
    }

    public boolean isCrateTitle(String title) {
        for (Crate crate : crates.values()) {
            if (ChatColor.translateAlternateColorCodes('&', "&f&lOPENING &8» &4&l" + crate.getDisplayName()).equals(title)) {
                return true;
            }
        }
        return false;
    }

    public boolean isKey(ItemStack item, Crate crate) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;

        String heldName = item.getItemMeta().getDisplayName();
        String requiredName = crate.getKeyItem().getItemMeta().getDisplayName();

        return heldName.equals(requiredName);
    }
}
