package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.utils.TitleUtils;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class GrindingMobManager implements Listener {

    private final ApexCore plugin;
    private BukkitTask spawnTask;
    private boolean active = false;

    // --- CONFIGURATION ---
    private static final String METAKEY = "ApexSilvermite";
    private static final int MAX_MOBS = 40;
    private static final int MIN_MOBS = 20;
    private static final long SPAWN_RATE = 40L;

    // --- ECONOMY (Silvermite) ---
    private static final double MIN_SILVERMITE = 1.0;
    private static final double MAX_SILVERMITE = 4.0;
    private static final int CLAN_POINTS = 1;

    // --- LOOT CHANCES ---
    private static final double CHANCE_KEY_EVENT = 0.30;
    private static final double CHANCE_KEY_KILL = 0.95;
    private static final double CHANCE_NETHERSTAR = 49.50; // High chance? Adjust if needed
    private static final double CHANCE_GAPPLE = 0.50;
    private static final double CHANCE_BANKNOTE = 1.05;
    private static final double CHANCE_SUPPLY_SIGNAL = 1.25;
    private static final double CHANCE_COMBAT_WEB = 0.75;

    private static final int BANKNOTE_MIN = 19;
    private static final int BANKNOTE_MAX = 69;

    // --- STATE ---
    private Location fallbackCorner1;
    private Location fallbackCorner2;
    private final Set<UUID> activeMobs = new HashSet<>();

    public GrindingMobManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void startGrinding(Location c1, Location c2) {
        if (active) return;
        this.fallbackCorner1 = c1;
        this.fallbackCorner2 = c2;
        this.active = true;
        this.activeMobs.clear();
        killExistingMobs();
        startSpawningTask();
        plugin.getLogger().info("Silvermite Grinder started (End World - silvermite_spawn).");
    }

    public void stopGrinding() {
        if (!active) return;
        active = false;
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
        }
        killExistingMobs();
        activeMobs.clear();
        plugin.getLogger().info("Silvermite Grinder stopped.");
    }

    // ✅ OPTIMIZATION: Scan Loaded Chunks instead of overlapping getNearbyEntities calls
    private void killExistingMobs() {
        if (fallbackCorner1 == null) return;
        World w = fallbackCorner1.getWorld();

        int minX = Math.min(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int maxX = Math.max(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int minZ = Math.min(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());
        int maxZ = Math.max(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());

        int count = 0;

        for (Chunk chunk : w.getLoadedChunks()) {
            // Fast bounds check
            int cx = chunk.getX() << 4;
            int cz = chunk.getZ() << 4;
            if (cx + 15 < minX || cx > maxX || cz + 15 < minZ || cz > maxZ) continue;

            for (Entity e : chunk.getEntities()) {
                if (isValidSilvermite(e)) {
                    e.remove();
                    count++;
                }
            }
        }

        if (count > 0) plugin.getLogger().info("Cleaned " + count + " stale Silvermites.");
    }

    private boolean isValidSilvermite(Entity e) {
        return e instanceof Silverfish && e.hasMetadata(METAKEY);
    }

    private void startSpawningTask() {
        spawnTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) { cancel(); return; }

                cleanupDeadMobs();
                List<Location> spawns = getSafeSpawnLocations();
                if (spawns.isEmpty()) return;

                int current = activeMobs.size();
                int toSpawn = 0;

                if (current < MIN_MOBS) {
                    toSpawn = Math.min(5, MIN_MOBS - current);
                } else if (current < MAX_MOBS) {
                    if (ThreadLocalRandom.current().nextInt(100) < 30) {
                        toSpawn = 1;
                    }
                }

                for (int i = 0; i < toSpawn; i++) {
                    spawnSilvermite(spawns.get(ThreadLocalRandom.current().nextInt(spawns.size())));
                }
            }
        }.runTaskTimer(plugin, 20L, SPAWN_RATE);
    }

    private List<Location> getSafeSpawnLocations() {
        List<Location> spawns = new ArrayList<>();
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");

        World endWorld = Bukkit.getWorld("world_the_end");
        if (endWorld == null && fallbackCorner1 != null) endWorld = fallbackCorner1.getWorld();

        if (wg != null && endWorld != null) {
            for (Player p : endWorld.getPlayers()) {
                if (isInSilvermiteRegion(p.getLocation())) {
                    for (int i = 0; i < 4; i++) {
                        Location candidate = findSafeSpawnNear(p.getLocation(), 12);
                        if (candidate != null && isInSilvermiteRegion(candidate)) {
                            spawns.add(candidate);
                        }
                    }
                }
            }
        }

        if (spawns.isEmpty()) {
            spawns.addAll(fallbackSpawns(3));
        }
        return spawns;
    }

    private boolean isInSilvermiteRegion(Location loc) {
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return false;
        RegionManager rm = wg.getRegionManager(loc.getWorld());
        if (rm == null) return false;
        ApplicableRegionSet set = rm.getApplicableRegions(loc);
        for (ProtectedRegion region : set) {
            if (region.getId().toLowerCase().contains("silvermite_spawn")) return true;
        }
        return false;
    }

    private List<Location> fallbackSpawns(int count) {
        List<Location> spawns = new ArrayList<>();
        if (fallbackCorner1 == null) return spawns;
        for (int i = 0; i < count; i++) {
            Location loc = findSafeSpawnInBounds();
            if (loc != null) spawns.add(loc);
        }
        return spawns;
    }

    private Location findSafeSpawnNear(Location center, int radius) {
        World w = center.getWorld();
        for (int i = 0; i < 10; i++) {
            double dx = ThreadLocalRandom.current().nextDouble(-radius, radius);
            double dz = ThreadLocalRandom.current().nextDouble(-radius, radius);
            int x = (int) (center.getX() + dx);
            int z = (int) (center.getZ() + dz);
            int y = Math.max(w.getHighestBlockYAt(x, z) + 1, 0);

            if (y < 0) continue;
            Location loc = new Location(w, x + 0.5, y, z + 0.5);
            if (isSafeSpawnSpot(loc)) return loc;
        }
        return null;
    }

    private Location findSafeSpawnInBounds() {
        if (fallbackCorner1 == null) return null;
        World w = fallbackCorner1.getWorld();
        int minX = Math.min(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int maxX = Math.max(fallbackCorner1.getBlockX(), fallbackCorner2.getBlockX());
        int minZ = Math.min(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());
        int maxZ = Math.max(fallbackCorner1.getBlockZ(), fallbackCorner2.getBlockZ());

        for (int i = 0; i < 20; i++) {
            int x = ThreadLocalRandom.current().nextInt(minX, maxX + 1);
            int z = ThreadLocalRandom.current().nextInt(minZ, maxZ + 1);
            int y = Math.max(w.getHighestBlockYAt(x, z) + 1, 0);
            if (y < 0) continue;
            Location loc = new Location(w, x + 0.5, y, z + 0.5);
            if (isSafeSpawnSpot(loc)) return loc;
        }
        return null;
    }

    private boolean isSafeSpawnSpot(Location loc) {
        if (!loc.getChunk().isLoaded()) return false;
        Block feet = loc.getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        Block below = feet.getRelative(BlockFace.DOWN);
        return below.getType().isSolid() && feet.getType() == Material.AIR && head.getType() == Material.AIR
                && !below.getType().toString().contains("LEAVES");
    }

    private void spawnSilvermite(Location loc) {
        Silverfish mite = (Silverfish) loc.getWorld().spawnEntity(loc, EntityType.SILVERFISH);
        mite.setMaxHealth(20.0);
        mite.setHealth(20.0);
        mite.setCustomName(ChatColor.GRAY + "Silverfish");
        mite.setCustomNameVisible(true);
        mite.setCanPickupItems(false);
        mite.setRemoveWhenFarAway(false);
        mite.setMetadata(METAKEY, new FixedMetadataValue(plugin, true));

        // Clear equipment chances
        if (mite.getEquipment() != null) {
            mite.getEquipment().setItemInHandDropChance(0f);
            mite.getEquipment().setHelmetDropChance(0f);
            mite.getEquipment().setChestplateDropChance(0f);
            mite.getEquipment().setLeggingsDropChance(0f);
            mite.getEquipment().setBootsDropChance(0f);
        }

        mite.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 0, false, false));

        // 1.8 Hitbox/Behavior tweak: Ensure they track players
        mite.setTarget(findNearestPlayer(loc));

        activeMobs.add(mite.getUniqueId());
    }

    private Player findNearestPlayer(Location loc) {
        double closestDist = Double.MAX_VALUE;
        Player closest = null;
        for (Player p : loc.getWorld().getPlayers()) {
            double dist = p.getLocation().distanceSquared(loc);
            if (dist < 20 * 20 && dist < closestDist) {
                closestDist = dist;
                closest = p;
            }
        }
        return closest;
    }

    private void cleanupDeadMobs() {
        activeMobs.removeIf(uuid -> {
            for (World w : Bukkit.getWorlds()) {
                for (Entity e : w.getEntities()) {
                    if (e.getUniqueId().equals(uuid)) return false;
                }
            }
            return true;
        });
    }

    // ✅ FIX: Force Damage Logic
    // This allows Silvermites to damage players even in "mob-damage: deny" regions
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        // Only care if attacker is our Silvermite
        if (!(event.getDamager() instanceof Silverfish)) return;
        if (!event.getDamager().hasMetadata(METAKEY)) return;

        // If it was cancelled by WorldGuard or Spawn protection, UN-CANCEL it
        if (event.isCancelled()) {
            event.setCancelled(false);
            // Optional: Hardcode damage if flags reduce it to 0
            if (event.getDamage() == 0) event.setDamage(2.0);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!active) return;
        if (!activeMobs.contains(e.getEntity().getUniqueId())) return;

        activeMobs.remove(e.getEntity().getUniqueId());
        e.setDroppedExp(0);
        e.getDrops().clear();

        Player killer = e.getEntity().getKiller();
        if (killer == null) return;

        handleGuaranteedRewards(killer);
        handleSpecialDrops(killer);
    }

    private void handleSpecialDrops(Player killer) {
        double roll = ThreadLocalRandom.current().nextDouble(100.0);
        double cumulative = 0.0;

        // ... (Keep your original loot table logic here) ...
        // Re-paste the loot table from your original file or keeping it brief for this snippet
        // Example:
        cumulative += CHANCE_KEY_EVENT;
        if (roll <= cumulative) {
            plugin.getCrateManager().giveKey(killer, "event", 1);
            notifyDrop(killer, ChatColor.AQUA + "" + ChatColor.BOLD + "Event Key", Sound.LEVEL_UP);
            return;
        }

        // Kill Key
        cumulative += CHANCE_KEY_KILL;
        if (roll <= cumulative) {
            plugin.getCrateManager().giveKey(killer, "kill", 1);
            notifyDrop(killer, ChatColor.YELLOW + "Kill Key", Sound.CHICKEN_EGG_POP);
            return;
        }

        // Nether Star
        cumulative += CHANCE_NETHERSTAR;
        if (roll <= cumulative) {
            ItemStack star = new ItemStack(Material.NETHER_STAR);
            ItemMeta meta = star.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Nether Star");
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "You can sell this valuable star",
                    ChatColor.GRAY + "at the " + ChatColor.YELLOW + "Star Merchant" + ChatColor.GRAY + "!"
            ));
            star.setItemMeta(meta);
            killer.getInventory().addItem(star);
            notifyDrop(killer, ChatColor.GOLD + "Nether Star", Sound.ITEM_PICKUP);
            return;
        }

        // Golden Apple
        cumulative += CHANCE_GAPPLE;
        if (roll <= cumulative) {
            killer.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE));
            notifyDrop(killer, ChatColor.GOLD + "Golden Apple", Sound.ITEM_PICKUP);
            return;
        }

        // Supply Signal
        cumulative += CHANCE_SUPPLY_SIGNAL;
        if (roll <= cumulative) {
            killer.getInventory().addItem(plugin.getItemManager().getSupplySignal());
            notifyDrop(killer, ChatColor.YELLOW + "Supply Signal", Sound.ITEM_PICKUP);
            return;
        }

        // Combat Web
        cumulative += CHANCE_COMBAT_WEB;
        if (roll <= cumulative) {
            killer.getInventory().addItem(plugin.getItemManager().getCombatWeb(1));
            notifyDrop(killer, ChatColor.GRAY + "Combat Web x1", Sound.ITEM_PICKUP);
            return;
        }

        // Banknote
        cumulative += CHANCE_BANKNOTE;
        if (roll <= cumulative) {
            int value = BANKNOTE_MIN + ThreadLocalRandom.current().nextInt(BANKNOTE_MAX - BANKNOTE_MIN + 1);
            killer.getInventory().addItem(plugin.getItemManager().createBankNote(value));
            notifyDrop(killer, ChatColor.GREEN + "" + value + " Banknote", Sound.ITEM_PICKUP);
            return;
        }
        // ... continue other drops ...
    }

    private void handleGuaranteedRewards(Player killer) {
        double amount = MIN_SILVERMITE + ThreadLocalRandom.current().nextDouble(MAX_SILVERMITE - MIN_SILVERMITE);
        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(killer, amount);
        }
        if (plugin.getClanManager() != null) {
            Clan clan = plugin.getClanManager().getClanByPlayer(killer);
            if (clan != null) clan.addPoints(CLAN_POINTS);
        }
    }

    private void notifyDrop(Player p, String dropName, Sound sound) {
        String message = ChatColor.GRAY + "You found " + ChatColor.YELLOW + dropName;
        TitleUtils.sendActionBar(p, message);
        p.playSound(p.getLocation(), sound, 1f, 1.2f);
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        if (!active) return;
        for (Entity ent : e.getChunk().getEntities()) {
            if (isValidSilvermite(ent)) {
                activeMobs.remove(ent.getUniqueId());
                ent.remove();
            }
        }
    }
}
