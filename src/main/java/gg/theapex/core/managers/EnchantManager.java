package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager {

    private final ApexCore plugin;
    private final Random random = new Random();

    // --- TRAP DATA ---
    private final Map<UUID, Long> trapCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> trapImmunity = new ConcurrentHashMap<>();
    private final Map<UUID, List<BlockState>> activeTraps = new ConcurrentHashMap<>();

    // --- TABLE LOCATIONS ---
    private final Map<String, List<Location>> tableLocations = new HashMap<>();
    private File tableFile;
    private FileConfiguration tableConfig;

    // --- GUI STRINGS ---
    public static final String TITLE_ENCHANTER = ChatColor.DARK_PURPLE + "Enchantments";
    public static final String TITLE_TINKERER = ChatColor.RED + "Tinkerer";
    public static final String TITLE_HELP = ChatColor.BLUE + "Enchant Guide";

    public EnchantManager(ApexCore plugin) {
        this.plugin = plugin;
        loadTables();

        // Cleanup Task (2 mins)
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                trapCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
                trapImmunity.entrySet().removeIf(e -> e.getValue() <= now);
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    // =========================================================================
    // 1. TABLE MANAGEMENT (RESTORED)
    // =========================================================================

    public void setTableLocation(Location loc, String tier) {
        List<Location> locs = tableLocations.getOrDefault(tier, new ArrayList<>());

        // Prevent duplicates
        if (!locs.contains(loc)) {
            locs.add(loc);
            tableLocations.put(tier, locs);
            saveTables();
        }
    }

    public boolean isTableLocation(Location loc, String tier) {
        if (!tableLocations.containsKey(tier)) return false;
        for (Location stored : tableLocations.get(tier)) {
            if (stored.getWorld().equals(loc.getWorld()) &&
                    stored.getBlockX() == loc.getBlockX() &&
                    stored.getBlockY() == loc.getBlockY() &&
                    stored.getBlockZ() == loc.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    private void saveTables() {
        try {
            for (String tier : tableLocations.keySet()) {
                List<String> serialized = new ArrayList<>();
                for (Location loc : tableLocations.get(tier)) {
                    serialized.add(loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ());
                }
                tableConfig.set("tables." + tier, serialized);
            }
            tableConfig.save(tableFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void loadTables() {
        tableFile = new File(plugin.getDataFolder(), "tables.yml");
        if (!tableFile.exists()) {
            try {
                tableFile.getParentFile().mkdirs();
                tableFile.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        tableConfig = YamlConfiguration.loadConfiguration(tableFile);

        if (tableConfig.contains("tables")) {
            for (String tier : tableConfig.getConfigurationSection("tables").getKeys(false)) {
                List<String> raw = tableConfig.getStringList("tables." + tier);
                List<Location> parsed = new ArrayList<>();
                for (String s : raw) {
                    try {
                        String[] parts = s.split(",");
                        Location loc = new Location(
                                Bukkit.getWorld(parts[0]),
                                Double.parseDouble(parts[1]),
                                Double.parseDouble(parts[2]),
                                Double.parseDouble(parts[3])
                        );
                        parsed.add(loc);
                    } catch (Exception ignored) {}
                }
                tableLocations.put(tier, parsed);
            }
        }
    }

    // =========================================================================
    // 2. TRAPPED LOGIC
    // =========================================================================

    public void activateTrap(Player attacker, Player victim, int level) {
        UUID attId = attacker.getUniqueId();
        UUID vicId = victim.getUniqueId();
        long now = System.currentTimeMillis();

        // 1. CHECKS & COOLDOWNS
        if (trapCooldowns.containsKey(attId) && trapCooldowns.get(attId) > now) return;
        if (trapImmunity.containsKey(vicId) && trapImmunity.get(vicId) > now) return;
        if (activeTraps.containsKey(vicId)) return;

        // Safety: Prevent trapping players mid-fall (prevents fence clipping/suffocation)
        if (victim.getFallDistance() > 2.0) return;

        // 2. PROBABILITY (Buffed)
        // Old: 0.5%, 1.0%, 1.5%
        // New: 1.5%, 3.0%, 4.5%
        double chance = 0.015 * level;
        if (ThreadLocalRandom.current().nextDouble() > chance) return;

        Location center = victim.getLocation().getBlock().getLocation();

        // Safety: Don't trap if the center itself is inside a wall
        if (center.getBlock().getType().isSolid()) return;

        List<BlockState> trapBlocks = new ArrayList<>();
        boolean validSpot = true;

        // 3. ATOMIC CONSTRUCTION LOOP
        // Using a label 'scan' ensures we break ALL loops immediately on failure
        scan:
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    Location loc = center.clone().add(x, y, z);
                    Block block = loc.getBlock();

                    // Center Column (Feet/Head) - Must be Air or Breakable
                    if (x == 0 && z == 0 && (y == 0 || y == 1)) {
                        if (!canBuild(block) && block.getType() != Material.AIR) {
                            validSpot = false;
                            break scan;
                        }
                        continue;
                    }

                    // Walls/Floor/Roof
                    if (canBuild(block)) {
                        trapBlocks.add(block.getState()); // Capture state BEFORE change

                        if (y == -1 || y == 2) {
                            block.setType(Material.OBSIDIAN);
                        } else {
                            // Using NETHER_FENCE is often safer for PvP visibility,
                            // but sticking to FENCE for your 1.8 "Cage" look.
                            block.setType(Material.FENCE);
                        }
                    } else {
                        validSpot = false;
                        break scan;
                    }
                }
            }
        }

        // 4. EXECUTION OR ROLLBACK
        if (validSpot) {
            // Teleport to absolute center 0.5/0.5 to prevent fence phasing
            Location tp = center.clone().add(0.5, 0.1, 0.5);
            tp.setYaw(victim.getLocation().getYaw());
            tp.setPitch(victim.getLocation().getPitch());
            victim.teleport(tp);

            // Feedback
            victim.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "TRAPPED! " + ChatColor.GRAY + "You are stuck in " + attacker.getName() + "'s cage!");
            attacker.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "TRAPPED! " + ChatColor.GRAY + "You have trapped " + victim.getName());

            attacker.playSound(attacker.getLocation(), Sound.ANVIL_USE, 1f, 0.5f);
            victim.playSound(victim.getLocation(), Sound.IRONGOLEM_HIT, 1f, 0.5f);

            // Cooldowns
            trapCooldowns.put(attId, now + 30000); // 30s Cooldown
            trapImmunity.put(vicId, now + 15000);  // 15s Immunity
            activeTraps.put(vicId, trapBlocks);

            // Revert Task
            new BukkitRunnable() {
                @Override
                public void run() {
                    revertTrap(vicId);
                }
            }.runTaskLater(plugin, (4 + level) * 20L);

        } else {
            // ROLLBACK: Critical for server integrity.
            // If the loop failed at block #15, we must revert blocks #1-14 immediately.
            for (BlockState state : trapBlocks) {
                state.update(true, false); // false = no physics, prevents lag updates
            }
        }
    }

    public void revertTrap(UUID victimId) {
        List<BlockState> blocks = activeTraps.remove(victimId);
        if (blocks != null) {
            for (BlockState state : blocks) {
                state.update(true, false);
            }
        }
    }

    private boolean canBuild(Block b) {
        Material t = b.getType();
        return t == Material.AIR || t == Material.LONG_GRASS || t == Material.YELLOW_FLOWER ||
                t == Material.RED_ROSE || t == Material.DEAD_BUSH;
    }

    // =========================================================================
    // 3. BOOK GENERATION & UTILS
    // =========================================================================

    public ItemStack getCustomBook(int tier) {
        ApexEnchant enchant = getRandomEnchant(tier);
        if (enchant == null) return getVanillaBook(tier);

        int level = getWeightedLevel(enchant.getMaxLevel());
        return createCustomBook(enchant, level);
    }

    public void buyBookDirectly(Player p, int tier, int xpCost) {
        if (p.getLevel() < xpCost) {
            p.sendMessage(ChatColor.RED + "You need " + xpCost + " XP Levels!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatColor.RED + "Inventory Full!");
            return;
        }
        p.setLevel(p.getLevel() - xpCost);
        p.getInventory().addItem(getCustomBook(tier));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
    }

    // ... [Include openHelpGUI, openTinkerer, openEnchanter from previous step here if needed] ...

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

    private ItemStack createCustomBook(ApexEnchant enchant, int level) {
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
        int roll = random.nextInt(100);
        if (max == 2) return (roll < 70) ? 1 : 2;
        if (roll < 60) return 1;
        if (roll < 90) return 2;
        return 3;
    }

    private ItemStack getVanillaBook(int tier) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
        Enchantment[] pool = {Enchantment.DAMAGE_ALL, Enchantment.PROTECTION_ENVIRONMENTAL, Enchantment.DURABILITY};
        Enchantment sel = pool[random.nextInt(pool.length)];
        int level = tier + random.nextInt(2);
        if (level > sel.getMaxLevel()) level = sel.getMaxLevel();
        meta.addStoredEnchant(sel, level, true);
        book.setItemMeta(meta);
        return book;
    }

    public void openHelpGUI(Player p) {
        // [Existing code from previous answer]
        int size = 54;
        Inventory inv = Bukkit.createInventory(null, size, TITLE_HELP);
        for (ApexEnchant ae : ApexEnchant.values()) {
            String color = ae.getRarity().getColor();
            List<String> lore = new ArrayList<>();
            lore.add("&7" + ae.getRarity().getDisplayName());
            lore.add("");
            for (String line : ae.getDescriptionLines()) lore.add("&f" + line);
            lore.add("");
            lore.add("&7Max Level: &f" + ae.getMaxLevel());
            lore.add("&7Applicable: &f" + ae.getType().toString());
            ItemStack icon = createItem(Material.ENCHANTED_BOOK, 0, color + "&l" + ae.getDisplayName(), lore.toArray(new String[0]));
            inv.addItem(icon);
        }
        ItemStack back = createItem(Material.ARROW, 0, "&cGo Back");
        inv.setItem(size - 9, back);
        p.openInventory(inv);
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        if (lore != null && lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }
}
