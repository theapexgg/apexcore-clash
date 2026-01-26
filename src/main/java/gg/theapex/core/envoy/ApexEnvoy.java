package gg.theapex.core.envoy;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class ApexEnvoy implements Listener, CommandExecutor {

    private final ApexCore plugin;
    private WorldGuardPlugin worldGuard;
    private final Random random = new Random();
    private final List<Location> activeChests = new ArrayList<>();
    private final List<String> activeHolograms = new ArrayList<>();

    // CRITICAL FIX: Track ALL tasks, not just one
    private final List<BukkitTask> scheduledTasks = new ArrayList<>();

    // CRITICAL FIX: Hard guard against multi-fire
    private boolean envoyRunning = false;
    private long lastEnvoyStartMs = 0L;
    private static final long MIN_GAP_MS = 60_000L; // 1 min buffer

    private static final String REGION_NAME = "arena_envoy";

    public ApexEnvoy(ApexCore plugin) {
        this.plugin = plugin;
        setupWorldGuard();
        // REMOVED: plugin.getServer().getPluginManager().registerEvents(this, plugin); (Registered in ApexCore)

        if (plugin.getConfig().getBoolean("envoy.enabled", true)) {
            scheduleEnvoyEvents();
        }

        plugin.getLogger().info("ApexEnvoy initialized.");
    }

    public void shutdown() {
        cancelAllScheduledTasks();
        cleanupChests();
    }

    private void setupWorldGuard() {
        Plugin wgPlugin = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
        if (wgPlugin instanceof WorldGuardPlugin) {
            worldGuard = (WorldGuardPlugin) wgPlugin;
        } else {
            plugin.getLogger().warning("WorldGuard not found - Envoy disabled!");
        }
    }

    private void cancelAllScheduledTasks() {
        for (BukkitTask task : new ArrayList<>(scheduledTasks)) {
            try { task.cancel(); } catch (Exception ignored) {}
        }
        scheduledTasks.clear();
        plugin.getLogger().info("Cancelled all envoy tasks.");
    }

    private void scheduleEnvoyEvents() {
        cancelAllScheduledTasks(); // Clear old tasks first

        List<String> times = plugin.getConfig().getStringList("envoy.times");
        boolean startOnBoot = plugin.getConfig().getBoolean("envoy.start-on-boot", false);

        // 1. Time-based Scheduling
        if (times != null && !times.isEmpty()) {
            plugin.getLogger().info("Scheduling envoy at times: " + times);

            for (final String timeStr : times) {
                final long targetTicks = plugin.timeStringToTicks(timeStr);
                final long delay = plugin.getTicksUntilTime(targetTicks);

                BukkitTask t = new BukkitRunnable() {
                    @Override
                    public void run() {
                        startEnvoyEventGuarded("time:" + timeStr);
                    }
                }.runTaskTimer(plugin, delay, 24000L); // 24000L = 1 day

                scheduledTasks.add(t);
            }
            return;
        }

        // 2. Interval-based Scheduling (Fallback)
        long intervalTicks = plugin.getConfig().getLong("envoy.interval", 40L) * 60L * 20L;
        long initialDelay = startOnBoot ? 0L : intervalTicks;

        plugin.getLogger().info("No envoy.times found - starting interval every " + (intervalTicks / 1200L) + " minutes (Initial delay: " + (initialDelay / 20) + "s)");

        BukkitTask t = new BukkitRunnable() {
            @Override
            public void run() {
                startEnvoyEventGuarded("interval");
            }
        }.runTaskTimer(plugin, initialDelay, intervalTicks);

        scheduledTasks.add(t);
    }

    // THE FIX: Prevents multiple tasks firing at once
    private void startEnvoyEventGuarded(String source) {
        long now = System.currentTimeMillis();

        if (envoyRunning) {
            plugin.getLogger().warning("Envoy blocked (already running) source=" + source);
            return;
        }

        // Block if ran less than 1 min ago (handles overlapping scheduled times)
        if (now - lastEnvoyStartMs < MIN_GAP_MS) {
            plugin.getLogger().warning("Envoy blocked (too soon) source=" + source);
            return;
        }

        envoyRunning = true;
        lastEnvoyStartMs = now;

        try {
            startEnvoyEvent();
        } finally {
            envoyRunning = false;
        }
    }

    public void startEnvoyEvent() {
        cleanupChests();

        org.bukkit.World world = Bukkit.getWorlds().get(0);
        if (worldGuard == null) return;

        RegionManager regionManager = worldGuard.getRegionManager(world);
        ProtectedRegion region = regionManager.getRegion(REGION_NAME);
        if (region == null) {
            plugin.getLogger().warning("Region '" + REGION_NAME + "' not found!");
            return;
        }

        BlockVector min = region.getMinimumPoint();
        BlockVector max = region.getMaximumPoint();

        int chestCount = 4 + random.nextInt(6);
        int spawned = 0;

        List<Location> spawnCandidates = new ArrayList<>();

        for (int x = (int)min.getBlockX(); x <= max.getBlockX(); x += 2) {
            for (int z = (int)min.getBlockZ(); z <= max.getBlockZ(); z += 2) {
                for (int y = Math.max(10, (int)min.getBlockY()); y <= Math.min(27, (int)max.getBlockY()); y++) {
                    Location candidate = new Location(world, x, y, z);
                    Block below = world.getBlockAt(x, y - 1, z);

                    if (candidate.getBlock().getType() == Material.AIR &&
                            below.getType() != Material.AIR &&
                            below.getType() != Material.WATER) {

                        spawnCandidates.add(candidate);
                    }
                }
            }
        }

        Collections.shuffle(spawnCandidates, random);

        for (Location loc : spawnCandidates) {
            if (spawned >= chestCount) break;

            if (region.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()) &&
                    loc.getBlock().getType() == Material.AIR) {

                spawnChest(loc);
                spawned++;
            }
        }

        if (spawned > 0) {
            Bukkit.broadcastMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "ENVOY DROP " + ChatColor.DARK_GRAY + "» " +
                    ChatColor.YELLOW + spawned + " Supply Crates in Warzone!");
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
            }
        }

        new BukkitRunnable() { public void run() { cleanupChests(); } }.runTaskLater(plugin, 4800L);
    }

    private void spawnChest(Location loc) {
        Block block = loc.getBlock();
        block.setType(Material.CHEST);
        activeChests.add(loc);

        Chest chest = (Chest) block.getState();
        Inventory chestInv = chest.getInventory();
        chestInv.clear();

        int totalRolls = 2 + random.nextInt(3); // 2-4 rolls (nerfed from 3-5)

        for (int i = 0; i < totalRolls; i++) {
            double roll = random.nextDouble();

            // Tier weights: 50% / 35% / 13% / 2%
            if (roll < 0.50) rollHighTierDirect(chestInv);
            else if (roll < 0.85) rollMediumTierDirect(chestInv);
            else if (roll < 0.98) rollLuckyTierDirect(chestInv);
            else rollVeryLuckyTierDirect(chestInv);
        }
        chest.update(true);

        try {
            String hologramId = "envoy_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
            Location hologramLoc = loc.clone().add(0.5, 1.5, 0.5);
            DHAPI.createHologram(hologramId, hologramLoc);
            Hologram hologram = Hologram.getCachedHologram(hologramId);
            if (hologram != null) {
                DHAPI.addHologramLine(hologram, ChatColor.translateAlternateColorCodes('&', "&6&lENVOY"));
            }
            activeHolograms.add(hologramId);
        } catch (Exception ignored) {}
    }

    private void cleanupChests() {
        for (Location loc : new ArrayList<>(activeChests)) {
            cleanupChest(loc);
        }
        activeChests.clear();

        for (String hologramId : new ArrayList<>(activeHolograms)) {
            try { DHAPI.removeHologram(hologramId); } catch (Exception ignored) {}
        }
        activeHolograms.clear();
    }

    private void cleanupChest(Location loc) {
        activeChests.remove(loc);
        Block block = loc.getBlock();
        if (block.getType() == Material.CHEST) {
            block.setType(Material.AIR);
        }

        String hologramId = "envoy_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
        activeHolograms.remove(hologramId);
        try { DHAPI.removeHologram(hologramId); } catch (Exception ignored) {}
    }

    private void rollHighTierDirect(Inventory inv) {
        double subRoll = random.nextDouble();

        if (subRoll < 0.25) {
            inv.addItem(new ItemStack(Material.DIAMOND, 2));
        } else if (subRoll < 0.65) {
            inv.addItem(new ItemStack(Material.EXP_BOTTLE, 1 + random.nextInt(3))); // 1-3
        } else {
            inv.addItem(new ItemStack(Material.GOLDEN_APPLE, 12 + random.nextInt(13))); // 12-24
        }
    }



    private void rollMediumTierDirect(Inventory inv) {
        double subRoll = random.nextDouble();

        if (subRoll < 0.45) {
            int value = 20 + random.nextInt(31); // 20-50
            inv.addItem(plugin.getItemManager().createBankNote(value));
        } else if (subRoll < 0.80) {
            inv.addItem(plugin.getItemManager().getMysteryBook("Common"));
        } else {
            ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
            sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 1);
            inv.addItem(sword);
        }
    }



    private void rollLuckyTierDirect(Inventory inv) {
        double subRoll = random.nextDouble();

        if (subRoll < 0.50) {
            short speedIData = 8194; // Speed I
            inv.addItem(new ItemStack(Material.POTION, 1, speedIData));
        } else if (subRoll < 0.80) {
            int value = 40 + random.nextInt(51); // 40-90
            inv.addItem(plugin.getItemManager().createBankNote(value));
        } else {
            ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
            boots.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 1);
            inv.addItem(boots);
        }
    }


    private void rollVeryLuckyTierDirect(Inventory inv) {
        double subRoll = random.nextDouble();

        if (subRoll < 0.60) {
            int value = 75 + random.nextInt(76); // 75-150
            inv.addItem(plugin.getItemManager().createBankNote(value));
        } else {
            inv.addItem(new ItemStack(Material.GOLDEN_APPLE, 1));
        }
    }


    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        Player player = (Player) e.getPlayer();
        if (!(e.getInventory().getHolder() instanceof Chest)) return;

        Chest chest = (Chest) e.getInventory().getHolder();
        Location chestLoc = chest.getLocation();

        if (activeChests.contains(chestLoc) && isEmpty(e.getInventory())) {
            String user = player.getName();
            Bukkit.broadcastMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "ENVOYS " + ChatColor.DARK_GRAY + "» " +
                    ChatColor.YELLOW + user + " looted an envoy!");

            Bukkit.getScheduler().runTaskLater(plugin, () -> cleanupChest(chestLoc), 1L);
        }
    }

    private boolean isEmpty(Inventory inv) {
        for (ItemStack item : inv.getContents()) {
            if (item != null && item.getType() != Material.AIR) {
                return false;
            }
        }
        return true;
    }


    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        Location loc = e.getBlock().getLocation();
        if (activeChests.contains(loc) && e.getBlock().getType() == Material.CHEST) {
            e.setCancelled(true);
            cleanupChest(loc);
            e.getPlayer().sendMessage(ChatColor.RED + "Envoy crate destroyed!");
            e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.ANVIL_LAND, 1f, 1f);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("envoy")) {
            if (!sender.hasPermission("apex.envoy.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission!");
                return true;
            }

            if (args.length > 0 && args[0].equalsIgnoreCase("start")) {
                startEnvoyEventGuarded("command");
                sender.sendMessage(ChatColor.GREEN + "Force started envoy event!");
                return true;
            } else if (args.length > 0 && args[0].equalsIgnoreCase("cleanup")) {
                cleanupChests();
                sender.sendMessage(ChatColor.GREEN + "Cleaned up all envoy chests!");
                return true;
            } else if (args.length > 0 && args[0].equalsIgnoreCase("stop")) {
                cancelAllScheduledTasks();
                sender.sendMessage(ChatColor.GREEN + "Stopped envoy scheduler!");
                return true;
            }
        }
        return false;
    }
}
