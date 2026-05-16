package gg.theapex.core.envoy;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class ApexEnvoy implements Listener, CommandExecutor {

    private final ApexCore plugin;
    private WorldGuardPlugin worldGuard;
    private final Random random = new Random();

    private final Set<String> activeChestKeys = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, Location> activeChestLocations = new ConcurrentHashMap<>();
    private final List<String> activeHolograms = new ArrayList<>();
    /** Rotating item line per envoy hologram id — cancelled when the crate/holo is removed. */
    private final Map<String, BukkitTask> envoyHoloSpinners = new ConcurrentHashMap<>();
    private final List<FallingBlock> activeFallingDrops = Collections.synchronizedList(new ArrayList<>());
    private final List<BukkitTask> scheduledTasks = new ArrayList<>();
    private final List<BukkitTask> particleTasks = new ArrayList<>();

    // Punch cooldown per player
    private final Map<UUID, Long> punchCooldown = new ConcurrentHashMap<>();

    private final AtomicBoolean envoyRunning = new AtomicBoolean(false);
    private long lastEnvoyStartMs = 0L;
    private long envoyEndTimeMs = 0L;

    /** Next expected interval-based supply drop (wall clock), or 0 when using clock-time list mode. */
    private volatile long nextEnvoyIntervalEpochMs = 0L;

    private static final long MIN_GAP_MS       = 60_000L;
    private static final long ENVOY_DURATION_MS = 5 * 60 * 1_000L;
    private static final long PUNCH_COOLDOWN_MS = 400L;
    private static final String REGION_NAME    = "arena_envoy";

    /** Top hologram line (index 0): cycles for supply-drop preview. */
    private static final Material[] ENVOY_HOLO_ICONS = {
            Material.PAPER,
            Material.GOLDEN_APPLE,
            Material.DIAMOND,
            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS,
            Material.EXP_BOTTLE
    };
    private static final int ENVOY_HOLO_ITEM_LINE = 0;

    private int totalChestsSpawned = 0;
    private int chestsLooted       = 0;

    // ActionBar ticker task
    private BukkitTask actionBarTask;

    public ApexEnvoy(ApexCore plugin) {
        this.plugin = plugin;
        setupWorldGuard();
        if (plugin.getConfig().getBoolean("envoy.enabled", true)) {
            scheduleEnvoyEvents();
        }
        plugin.getLogger().info("[ApexEnvoy] Initialized.");
    }

    public void shutdown() {
        cancelAllScheduledTasks();
        cancelAllParticleTasks();
        stopActionBarTask();
        stopEnvoy();
    }

    // =========================================================================
    // LOCATION KEYS
    // =========================================================================

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }


    private boolean isActiveChest(Location loc) {
        return activeChestKeys.contains(locKey(loc));
    }

    private void registerChest(Location loc) {
        String key = locKey(loc);
        activeChestKeys.add(key);
        activeChestLocations.put(key, loc);
    }

    private void unregisterChest(Location loc) {
        String key = locKey(loc);
        activeChestKeys.remove(key);
        activeChestLocations.remove(key);
    }

    // =========================================================================
    // SETUP & SCHEDULING
    // =========================================================================

    private void setupWorldGuard() {
        Plugin wgPlugin = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wgPlugin instanceof WorldGuardPlugin) worldGuard = (WorldGuardPlugin) wgPlugin;
        else plugin.getLogger().warning("[ENVOY] WorldGuard not found!");
    }

    private void cancelAllScheduledTasks() {
        for (BukkitTask t : new ArrayList<>(scheduledTasks)) { try { t.cancel(); } catch (Exception ignored) {} }
        scheduledTasks.clear();
    }

    private void cancelAllParticleTasks() {
        for (BukkitTask t : new ArrayList<>(particleTasks)) { try { t.cancel(); } catch (Exception ignored) {} }
        particleTasks.clear();
    }

    private void stopActionBarTask() {
        if (actionBarTask != null) { actionBarTask.cancel(); actionBarTask = null; }
    }

    private void scheduleEnvoyEvents() {
        cancelAllScheduledTasks();
        List<String> times = plugin.getConfig().getStringList("envoy.times");
        boolean startOnBoot = plugin.getConfig().getBoolean("envoy.start-on-boot", false);

        if (times != null && !times.isEmpty()) {
            nextEnvoyIntervalEpochMs = 0L;
            for (final String timeStr : times) {
                long targetTicks = plugin.timeStringToTicks(timeStr);
                long delay = plugin.getTicksUntilTime(targetTicks);
                BukkitTask t = new BukkitRunnable() {
                    @Override public void run() { startEnvoyEventGuarded("time:" + timeStr); }
                }.runTaskTimer(plugin, delay, 24000L);
                scheduledTasks.add(t);
            }
            return;
        }

        long intervalTicks = plugin.getConfig().getLong("envoy.interval", 40L) * 60L * 20L;
        long initialDelay  = startOnBoot ? 0L : intervalTicks;
        nextEnvoyIntervalEpochMs = System.currentTimeMillis() + initialDelay * 50L;
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                nextEnvoyIntervalEpochMs = System.currentTimeMillis() + intervalTicks * 50L;
                startEnvoyEventGuarded("interval");
            }
        }.runTaskTimer(plugin, initialDelay, intervalTicks));
    }

    /**
     * Seconds until the next supply drop starts (not active), using the same rules as scheduling:
     * clock times from {@code envoy.times} or interval mode from {@code envoy.interval}.
     */
    public long getSecondsUntilNextSupplyDropStart() {
        if (!plugin.getConfig().getBoolean("envoy.enabled", true)) return Long.MAX_VALUE;
        if (envoyRunning.get()) return 0L;

        List<String> times = plugin.getConfig().getStringList("envoy.times");
        if (times != null && !times.isEmpty()) {
            long minTicks = Long.MAX_VALUE;
            for (String timeStr : times) {
                try {
                    long targetTicks = plugin.timeStringToTicks(timeStr);
                    long until = plugin.getTicksUntilTime(targetTicks);
                    minTicks = Math.min(minTicks, until);
                } catch (Exception ignored) { }
            }
            return minTicks == Long.MAX_VALUE ? Long.MAX_VALUE : minTicks / 20L;
        }

        if (nextEnvoyIntervalEpochMs <= 0L) return Long.MAX_VALUE;
        return Math.max(0L, (nextEnvoyIntervalEpochMs - System.currentTimeMillis()) / 1000L);
    }

    // =========================================================================
    // ACTION BAR — live status broadcast
    // =========================================================================

    /** True while a supply drop event is active (for other systems, e.g. combat action bar merge). */
    public boolean isEnvoyActive() {
        return envoyRunning.get();
    }

    /**
     * Compact envoy line using {@code &} codes — appended to combat tag bar so both update in one packet
     * (avoids flicker between envoy tick and combat tick).
     */
    public String getEnvoyMergeSuffixRaw() {
        if (!envoyRunning.get()) return null;
        long remaining = Math.max(0, envoyEndTimeMs - System.currentTimeMillis());
        long mins = remaining / 60_000L;
        long secs = (remaining % 60_000L) / 1_000L;
        int cratesLeft = totalChestsSpawned - chestsLooted;
        return ApexTheme.envoyCombatSuffixRaw(cratesLeft, mins, secs);
    }

    private String buildEnvoyActionBarColored() {
        long remaining = Math.max(0, envoyEndTimeMs - System.currentTimeMillis());
        long mins = remaining / 60_000L;
        long secs = (remaining % 60_000L) / 1_000L;
        int cratesLeft = totalChestsSpawned - chestsLooted;
        return ApexTheme.barSupplyTicker(cratesLeft, mins, secs);
    }

    /**
     * Broadcasts a live envoy status bar every second.
     * Players in combat tag get the envoy line merged into their bar by {@link CombatManager} every 2 ticks,
     * so we skip them here to avoid flicker/overlap.
     */
    private void startActionBarBroadcast() {
        stopActionBarTask();
        actionBarTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!envoyRunning.get()) {
                    stopActionBarTask();
                    // Send a final cleared bar to non-combat players only.
                    // Combat players own their bar via CombatManager ticker.
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) continue;
                        TitleUtils.sendActionBar(p, "");
                    }
                    cancel();
                    return;
                }

                String bar = buildEnvoyActionBarColored();

                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
                        continue;
                    }
                    TitleUtils.sendActionBar(p, bar);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L); // every second
    }

    /**
     * Sends a one-off ActionBar message to all players (e.g. someone looted a crate).
     * The live broadcast will naturally resume on the next tick.
     */
    private void broadcastActionBarNotice(String message) {
        String formatted = cc(message);
        for (Player p : Bukkit.getOnlinePlayers()) {
            // Combat-tagged players already receive envoy context merged into
            // combat bar by CombatManager; writing envoy notices directly here
            // reintroduces the exact flicker/overwrite race we want to avoid.
            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) continue;
            TitleUtils.sendActionBar(p, formatted);
        }
    }

    // =========================================================================
    // EVENT FLOW
    // =========================================================================

    private void startEnvoyEventGuarded(String source) {
        long now = System.currentTimeMillis();
        if (!envoyRunning.compareAndSet(false, true)) return;
        if (now - lastEnvoyStartMs < MIN_GAP_MS) { envoyRunning.set(false); return; }
        lastEnvoyStartMs = now;
        envoyEndTimeMs   = now + ENVOY_DURATION_MS;

        try {
            startEnvoyEvent();
        } catch (Exception e) {
            envoyRunning.set(false);
            plugin.getLogger().severe("[ENVOY] Failed to start: " + e.getMessage());
        }
    }

    public void startEnvoyEvent() {
        cleanupChests();
        totalChestsSpawned = 0;
        chestsLooted       = 0;

        World world = Bukkit.getWorlds().get(0);
        if (worldGuard == null) { plugin.getLogger().warning("[ENVOY] WorldGuard null!"); envoyRunning.set(false); return; }

        RegionManager rm = worldGuard.getRegionManager(world);
        ProtectedRegion region = rm.getRegion(REGION_NAME);
        if (region == null) { plugin.getLogger().warning("[ENVOY] Region not found!"); envoyRunning.set(false); return; }

        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();

        int chestCount = plugin.getConfig().getInt("envoy.chest-count", 0);
        if (chestCount <= 0) {
            int cMin = plugin.getConfig().getInt("envoy.chest-count-min", 7);
            int cMax = plugin.getConfig().getInt("envoy.chest-count-max", 12);
            if (cMax < cMin) cMax = cMin;
            chestCount = cMin + random.nextInt(cMax - cMin + 1);
        }

        List<Location> candidates = new ArrayList<>();
        for (int x = min.getBlockX(); x <= max.getBlockX(); x += 2) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z += 2) {
                for (int y = Math.min(255, max.getBlockY()); y >= Math.max(1, min.getBlockY()); y--) {
                    Block candidate = world.getBlockAt(x, y, z);
                    Block below     = world.getBlockAt(x, y - 1, z);
                    if (candidate.getType() == Material.AIR
                            && below.getType() != Material.AIR
                            && below.getType() != Material.WATER
                            && below.getType() != Material.STATIONARY_WATER
                            && below.getType() != Material.LEAVES
                            && below.getType() != Material.LEAVES_2) {
                        candidates.add(candidate.getLocation());
                        break;
                    }
                }
            }
        }

        Collections.shuffle(candidates, random);
        int spawned = 0;
        for (Location loc : candidates) {
            if (spawned >= chestCount) break;
            triggerEnvoyDrop(loc);
            spawned++;
        }

        totalChestsSpawned = spawned;

        if (spawned > 0) {
            broadcastEnvoyStart(spawned);
            startActionBarBroadcast();
            scheduleCountdownWarnings();
        } else {
            plugin.getLogger().warning("[ENVOY] No valid spawn locations found!");
            envoyRunning.set(false);
        }
    }

    private void broadcastEnvoyStart(int count) {
        ApexTheme.announce(
                "&6&lSupply Drop",
                "&7" + count + " crates are falling into the &cWarzone&7.",
                "&7Punch a crate to pop it and claim loot.",
                "&7Event lasts &c5 minutes&7."
        );

        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.7f, 0.8f);
    }

    private void scheduleCountdownWarnings() {
        // 3 min warning
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get())
                    ApexTheme.line("&6&lSupply Drop &8| &7Expires in &c3 minutes&7.");
            }
        }.runTaskLater(plugin, (ENVOY_DURATION_MS - 180_000L) / 50L));

        // 1 min warning
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get())
                    ApexTheme.line("&6&lSupply Drop &8| &7Expires in &c1 minute&7.");
            }
        }.runTaskLater(plugin, (ENVOY_DURATION_MS - 60_000L) / 50L));

        // Expiry
        scheduledTasks.add(new BukkitRunnable() {
            @Override public void run() {
                if (envoyRunning.get()) {
                    ApexTheme.line("&c&lSupply Drop &8| &7Ended &8| &f" + activeChestKeys.size()
                            + " &7crates left on the ground.");
                    cleanupChests();
                    stopActionBarTask();
                    envoyRunning.set(false);
                }
            }
        }.runTaskLater(plugin, ENVOY_DURATION_MS / 50L));
    }

    // =========================================================================
    // FALLING BLOCK DROP
    // =========================================================================

    private void triggerEnvoyDrop(final Location targetLoc) {
        // Spawn the falling chest HIGH above the target — +50 blocks
        Location dropLoc = targetLoc.clone().add(0.5, 50.0, 0.5);
        FallingBlock fb = targetLoc.getWorld().spawnFallingBlock(dropLoc, Material.CHEST, (byte) 0);
        fb.setDropItem(false);
        fb.setHurtEntities(false);
        activeFallingDrops.add(fb);

        // Trail particles
        final FallingBlock fallingBlock = fb;
        BukkitTask trail = new BukkitRunnable() {
            @Override public void run() {
                if (fallingBlock.isDead() || !activeFallingDrops.contains(fallingBlock)) { cancel(); return; }
                fallingBlock.getWorld().spigot().playEffect(fallingBlock.getLocation(), Effect.FIREWORKS_SPARK, 0, 0, 0.2f, 0.2f, 0.2f, 0.05f, 10, 40);
                fallingBlock.getWorld().spigot().playEffect(fallingBlock.getLocation(), Effect.FLAME, 0, 0, 0.1f, 0.1f, 0.1f, 0.02f, 5, 40);
            }
        }.runTaskTimer(plugin, 0L, 2L);
        particleTasks.add(trail);

        // ── Fallback poller — catches EntityChangeBlockEvent misses on 1.8.9 ──
        BukkitTask poller = new BukkitRunnable() {
            @Override public void run() {
                if (!activeFallingDrops.contains(fallingBlock)) { cancel(); return; }
                if (fallingBlock.isDead()) {
                    activeFallingDrops.remove(fallingBlock);
                    // The block the entity would have replaced IS targetLoc — place chest there directly
                    spawnChestAt(targetLoc);
                    playLandEffects(targetLoc);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 5L, 1L);
        particleTasks.add(poller);
    }

    @EventHandler
    public void onEnvoyLand(EntityChangeBlockEvent e) {
        if (!(e.getEntity() instanceof FallingBlock)) return;
        FallingBlock fb = (FallingBlock) e.getEntity();
        if (!activeFallingDrops.contains(fb)) return;

        e.setCancelled(true);
        activeFallingDrops.remove(fb);
        fb.remove();

        // ── FIX: e.getBlock() IS the block the falling block lands ON.
        // We place the chest AT that block — not above it.
        Location chestLoc = e.getBlock().getLocation();
        spawnChestAt(chestLoc);
        playLandEffects(chestLoc);
    }

    private void playLandEffects(Location loc) {
        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 1.0f, 0.8f);
    }

    // =========================================================================
    // CHEST SPAWNING
    // =========================================================================

    private void spawnChestAt(Location loc) {
        Block block = loc.getBlock();
        block.setType(Material.CHEST);
        registerChest(loc);

        // Fill chest
        Chest chest = (Chest) block.getState();
        chest.getInventory().clear();
        int rMin = plugin.getConfig().getInt("envoy.loot-rolls-min", 7);
        int rMax = plugin.getConfig().getInt("envoy.loot-rolls-max", 12);
        if (rMax < rMin) rMax = rMin;
        int rolls = rMin + random.nextInt(rMax - rMin + 1);
        for (int i = 0; i < rolls; i++) {
            double r = random.nextDouble();
            if      (r < 0.28) rollHighTierDirect(chest.getInventory());
            else if (r < 0.54) rollMediumTierDirect(chest.getInventory());
            else if (r < 0.78) rollLuckyTierDirect(chest.getInventory());
            else               rollVeryLuckyTierDirect(chest.getInventory());
        }
        chest.update(true);

        spawnHologram(loc);
        startChestParticles(loc);
    }

    /**
     * Hologram — positioned 1.5 blocks above the chest block top (Y + 1.5 + 0.5 base offset = Y + 2.0).
     * DecentHolograms renders from the bottom line upward, so we set top-Y and add lines down.
     */
    private void spawnHologram(Location loc) {
        try {
            // ── FIX: replace ':' with '_' — DHAPI only allows alphanumeric, _ and - ──
            String id = "envoy_" + locKey(loc).replace(":", "_");
            Location holoLoc = loc.clone().add(0.5, 2.0, 0.5);

            DHAPI.createHologram(id, holoLoc);
            Hologram holo = Hologram.getCachedHologram(id);
            if (holo == null) return;

            DHAPI.addHologramLine(holo, new ItemStack(ENVOY_HOLO_ICONS[0]));
            DHAPI.addHologramLine(holo, cc("&6&lSupply Drop"));
            DHAPI.addHologramLine(holo, cc("&7Punch to claim"));

            activeHolograms.add(id);
            startEnvoyHoloSpinner(id);
        } catch (Exception e) {
            plugin.getLogger().warning("[ENVOY] Hologram spawn failed: " + e.getMessage());
        }
    }

    private void startEnvoyHoloSpinner(final String holoId) {
        stopEnvoyHoloSpinner(holoId);
        final int[] index = {0};
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                Hologram h = Hologram.getCachedHologram(holoId);
                if (h == null) {
                    cancel();
                    envoyHoloSpinners.remove(holoId);
                    return;
                }
                try {
                    index[0] = (index[0] + 1) % ENVOY_HOLO_ICONS.length;
                    DHAPI.setHologramLine(h, ENVOY_HOLO_ITEM_LINE, new ItemStack(ENVOY_HOLO_ICONS[index[0]]));
                } catch (Throwable ex) {
                    cancel();
                    envoyHoloSpinners.remove(holoId);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        envoyHoloSpinners.put(holoId, task);
    }

    private void stopEnvoyHoloSpinner(String holoId) {
        BukkitTask t = envoyHoloSpinners.remove(holoId);
        if (t != null) {
            try {
                t.cancel();
            } catch (Throwable ignored) {}
        }
    }

    private void stopAllEnvoyHoloSpinners() {
        for (BukkitTask t : new ArrayList<>(envoyHoloSpinners.values())) {
            try {
                t.cancel();
            } catch (Throwable ignored) {}
        }
        envoyHoloSpinners.clear();
    }

    private void startChestParticles(final Location loc) {
        BukkitTask t = new BukkitRunnable() {
            @Override public void run() {
                if (!isActiveChest(loc) || loc.getBlock().getType() != Material.CHEST) { cancel(); return; }
                loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 1.0, 0.5),
                        Effect.HAPPY_VILLAGER, 0, 0, 0.3f, 0.3f, 0.3f, 0.01f, 3, 20);
            }
        }.runTaskTimer(plugin, 0L, 10L);
        particleTasks.add(t);
    }

    // =========================================================================
    // PUNCH TO EXPLODE — no inventory, loot drops naturally
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerPunchChest(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) return;
        if (!isActiveChest(block.getLocation())) return;

        e.setCancelled(true);
        Player player = e.getPlayer();

        // Punch cooldown
        long now = System.currentTimeMillis();
        Long last = punchCooldown.get(player.getUniqueId());
        if (last != null && now - last < PUNCH_COOLDOWN_MS) return;
        punchCooldown.put(player.getUniqueId(), now);

        // ── Explode the crate ──────────────────────────────────────────────
        Location loc = block.getLocation();

        // Grab loot BEFORE clearing the block
        Chest chest = (Chest) block.getState();
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack item : chest.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item);
        }
        chest.getInventory().clear();
        chest.update(true);

        // Remove chest block immediately
        block.setType(Material.AIR);
        cleanupChest(loc);

        // Drop loot naturally at chest location
        for (ItemStack item : loot) {
            loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), item);
        }

        // Visual explosion burst (no damage)
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.EXPLOSION_HUGE, 0, 0, 0, 0, 0, 0.1f, 1, 30);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.FIREWORKS_SPARK, 0, 0, 0.5f, 0.5f, 0.5f, 0.1f, 30, 30);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 0.8f, 1.2f);
        loc.getWorld().playSound(loc, Sound.CHEST_OPEN, 1f, 0.5f);

        // Personal feedback
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        player.sendMessage(ChatUtil.color("&6&lSupply Drop &8| &7Crate popped - loot at your feet."));

        // Tally & broadcast
        chestsLooted++;
        int remaining = totalChestsSpawned - chestsLooted;

        // ActionBar notice to ALL players for 3 seconds, then resumes ticker
        String noticeBar = ChatUtil.color("&6&lSupply Drop &8| &a" + player.getName()
                + " &7claimed a crate &8| &f" + remaining + " &7left");
        broadcastActionBarNotice(noticeBar);

        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 0.5f, 1.4f);

        // All looted?
        if (remaining <= 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                ApexTheme.announce("&a&lSupply Drop", "&7Every crate was claimed.");
                stopActionBarTask();
                envoyRunning.set(false);
            }, 20L);
        }
    }

    // =========================================================================
    // BLOCK BREAK PROTECTION
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        if (!isActiveChest(e.getBlock().getLocation())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatUtil.color("&6&lSupply Drop &8| &cCrates are punch-only."));
    }

    // =========================================================================
    // CLEANUP
    // =========================================================================

    public void stopEnvoy() {
        cleanupChests();
        synchronized (activeFallingDrops) {
            for (FallingBlock fb : new ArrayList<>(activeFallingDrops)) {
                if (fb != null && !fb.isDead()) fb.remove();
            }
            activeFallingDrops.clear();
        }
        stopActionBarTask();
        envoyRunning.set(false);
    }

    private void cleanupChests() {
        for (Location loc : new ArrayList<>(activeChestLocations.values())) {
            Block b = loc.getBlock();
            if (b.getType() == Material.CHEST) b.setType(Material.AIR);
        }
        activeChestKeys.clear();
        activeChestLocations.clear();

        stopAllEnvoyHoloSpinners();
        for (String id : new ArrayList<>(activeHolograms)) {
            try { DHAPI.removeHologram(id); } catch (Exception ignored) {}
        }
        activeHolograms.clear();
        cancelAllParticleTasks();
    }

    private void cleanupChest(Location loc) {
        unregisterChest(loc);
        // ── FIX: same replacement as spawnHologram ──
        String id = "envoy_" + locKey(loc).replace(":", "_");
        stopEnvoyHoloSpinner(id);
        activeHolograms.remove(id);
        try { DHAPI.removeHologram(id); } catch (Exception ignored) {}
    }


    // =========================================================================
    // LOOT TABLES (envoy — buffed: keys, bank notes, books; tuned for mid PvP)
    // =========================================================================

    private void addLootKey(org.bukkit.inventory.Inventory inv, String crateId, int amount) {
        if (plugin.getCrateManager() == null || amount < 1) return;
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) return;
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(amount);
        inv.addItem(key);
    }

    private void rollHighTierDirect(org.bukkit.inventory.Inventory inv) {
        double r = random.nextDouble();
        if (r < 0.14) {
            addLootKey(inv, "vote", 1);
        } else if (r < 0.52) {
            inv.addItem(new ItemStack(Material.DIAMOND, 3 + random.nextInt(5)));
        } else if (r < 0.84) {
            inv.addItem(new ItemStack(Material.EXP_BOTTLE, 6 + random.nextInt(10)));
        } else {
            inv.addItem(new ItemStack(Material.GOLDEN_APPLE, 16 + random.nextInt(17)));
        }
    }

    private void rollMediumTierDirect(org.bukkit.inventory.Inventory inv) {
        double r = random.nextDouble();
        if (r < 0.10) {
            addLootKey(inv, "vote", 1);
        } else if (r < 0.52) {
            inv.addItem(plugin.getItemManager().createBankNote(45 + random.nextInt(56)));
        } else if (r < 0.72) {
            inv.addItem(plugin.getItemManager().getMysteryBook("Common"));
        } else if (r < 0.88) {
            inv.addItem(plugin.getItemManager().getMysteryBook("Rare"));
        } else {
            ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
            sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 2);
            sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
            inv.addItem(sword);
        }
    }

    private void rollLuckyTierDirect(org.bukkit.inventory.Inventory inv) {
        double r = random.nextDouble();
        if (r < 0.18) {
            addLootKey(inv, "vote", 1);
        } else if (r < 0.32) {
            addLootKey(inv, "event", 1);
        } else if (r < 0.58) {
            inv.addItem(plugin.getItemManager().createBankNote(85 + random.nextInt(66)));
        } else if (r < 0.78) {
            inv.addItem(new ItemStack(Material.POTION, 1, (short) 8194));
        } else if (r < 0.92) {
            inv.addItem(new ItemStack(Material.ENDER_PEARL, 4 + random.nextInt(5)));
        } else {
            ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
            boots.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            boots.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
            inv.addItem(boots);
        }
    }

    private void rollVeryLuckyTierDirect(org.bukkit.inventory.Inventory inv) {
        double r = random.nextDouble();
        if (r < 0.22) {
            addLootKey(inv, "vote", 1 + random.nextInt(2));
        } else if (r < 0.34) {
            addLootKey(inv, "event", 1);
        } else if (r < 0.48) {
            inv.addItem(plugin.getItemManager().getMysteryBook("Rare"));
        } else if (r < 0.72) {
            inv.addItem(plugin.getItemManager().createBankNote(150 + random.nextInt(151)));
        } else {
            inv.addItem(new ItemStack(Material.GOLDEN_APPLE, 1 + random.nextInt(2), (short) 1));
        }
    }

    // =========================================================================
    // ADMIN COMMANDS
    // =========================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("envoy")) return false;
        if (!sender.hasPermission("apex.envoy.admin")) { sender.sendMessage(cc("&cNo permission!")); return true; }

        if (args.length == 0) {
            sender.sendMessage(cc("&6&lENVOY ADMIN &8»"));
            sender.sendMessage(cc("  &e/envoy start &7- Force start"));
            sender.sendMessage(cc("  &e/envoy stop &7- Stop scheduler"));
            sender.sendMessage(cc("  &e/envoy cleanup &7- Remove all crates"));
            sender.sendMessage(cc("  &e/envoy status &7- Current state"));
            sender.sendMessage(cc("  &e/envoy setregion &7- Check region"));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "start":
                if (envoyRunning.get()) { sender.sendMessage(cc("&cAlready running! Use /envoy cleanup first.")); return true; }
                lastEnvoyStartMs = 0L;
                startEnvoyEventGuarded("admin:" + sender.getName());
                sender.sendMessage(cc("&aForce-started supply drop!"));
                break;

            case "stop":
                cancelAllScheduledTasks();
                sender.sendMessage(cc("&aStopped envoy scheduler."));
                break;

            case "cleanup":
                stopEnvoy();
                sender.sendMessage(cc("&aCleaned up all active supply drops!"));
                break;

            case "status":
                sender.sendMessage(cc("&6&lENVOY STATUS"));
                sender.sendMessage(cc("  &7Running: " + (envoyRunning.get() ? "&aYES" : "&cNO")));
                sender.sendMessage(cc("  &7Active Chests: &e" + activeChestKeys.size()));
                sender.sendMessage(cc("  &7Falling Blocks: &e" + activeFallingDrops.size()));
                sender.sendMessage(cc("  &7Looted: &e" + chestsLooted + "&7/&e" + totalChestsSpawned));
                if (envoyRunning.get()) {
                    long rem = Math.max(0, envoyEndTimeMs - System.currentTimeMillis());
                    sender.sendMessage(cc("  &7Expires in: &c" + (rem / 1000) + "s"));
                }
                break;

            case "setregion":
                World world = Bukkit.getWorlds().get(0);
                if (worldGuard == null) { sender.sendMessage(cc("&cWorldGuard not loaded!")); break; }
                ProtectedRegion region = worldGuard.getRegionManager(world).getRegion(REGION_NAME);
                if (region == null) {
                    sender.sendMessage(cc("&cRegion '&e" + REGION_NAME + "&c' NOT FOUND!"));
                    sender.sendMessage(cc("&7Create it: &e//wand &7→ select area → &e/rg define " + REGION_NAME));
                } else {
                    BlockVector mn = region.getMinimumPoint(), mx = region.getMaximumPoint();
                    sender.sendMessage(cc("&aFound region '&e" + REGION_NAME + "&a'"));
                    sender.sendMessage(cc("  &7Min: &e" + mn.getBlockX() + ", " + mn.getBlockY() + ", " + mn.getBlockZ()));
                    sender.sendMessage(cc("  &7Max: &e" + mx.getBlockX() + ", " + mx.getBlockY() + ", " + mx.getBlockZ()));
                }
                break;

            default:
                sender.sendMessage(cc("&cUnknown subcommand."));
        }
        return true;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
