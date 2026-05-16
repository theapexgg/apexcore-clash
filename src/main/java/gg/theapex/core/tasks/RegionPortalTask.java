package gg.theapex.core.tasks;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives WorldGuard-region-based portals.
 *
 * Two triggers are used for low-latency detection:
 *   1. {@link PlayerMoveEvent} — fires instantly on a block-change. Only this
 *      event-driven path is expected to fire for >99% of real teleports.
 *   2. A lightweight tick fallback (every {@code poll-interval-ticks}) catches
 *      edge cases where move events are suppressed (e.g. vehicles, velocity
 *      pushes, teleport-in).
 *
 * Portal definitions live in {@code config.yml} under the {@code portals:}
 * section and can be edited live via {@code /portal} admin commands.
 */
public class RegionPortalTask extends BukkitRunnable implements Listener {

    private final ApexCore plugin;

    // Loaded portal definitions — keyed by lowercase id
    private final Map<String, Portal> portals = new LinkedHashMap<String, Portal>();

    // Per-player cooldown window (prevents bounce)
    private final ConcurrentHashMap<UUID, Long> cooldowns = new ConcurrentHashMap<UUID, Long>();

    // Tuning (overridable in config.yml)
    private long cooldownMs      = 2000L;
    private double exitVelocity  = 0.45;
    private int pollIntervalTicks = 5;

    public RegionPortalTask(ApexCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public int getPollIntervalTicks() { return pollIntervalTicks; }

    // ── Config / model ────────────────────────────────────────────────────────

    public void reload() {
        portals.clear();
        FileConfiguration cfg = plugin.getConfig();

        this.cooldownMs       = Math.max(500L, cfg.getLong("portals.cooldown-ms", 2000L));
        this.exitVelocity     = Math.max(0.0,  cfg.getDouble("portals.exit-velocity", 0.45));
        this.pollIntervalTicks= Math.max(1,    cfg.getInt("portals.poll-interval-ticks", 5));

        ConfigurationSection defs = cfg.getConfigurationSection("portals.definitions");
        if (defs == null) {
            // Install sensible defaults on first boot so admins see the format.
            installDefaults();
            defs = plugin.getConfig().getConfigurationSection("portals.definitions");
            if (defs == null) return;
        }

        for (String id : defs.getKeys(false)) {
            ConfigurationSection p = defs.getConfigurationSection(id);
            if (p == null) continue;

            Portal portal = Portal.fromConfig(id.toLowerCase(Locale.ROOT), p);
            if (portal == null) {
                plugin.getLogger().warning("[Portals] Skipping malformed portal '" + id + "'");
                continue;
            }
            portals.put(portal.id, portal);
        }
        plugin.getLogger().info("[Portals] Loaded " + portals.size() + " portal(s).");
    }

    private void installDefaults() {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("portals.poll-interval-ticks", 5);
        cfg.set("portals.cooldown-ms", 2000);
        cfg.set("portals.exit-velocity", 0.45);

        // End entrance
        String base = "portals.definitions.end-entrance.";
        cfg.set(base + "display",  "&5&lEND ENTRANCE");
        cfg.set(base + "subtitle", "&7Teleporting to the Silverfish Arena...");
        cfg.set(base + "sound",    "ENDERMAN_TELEPORT");
        cfg.set(base + "effect",   "END");
        cfg.set(base + "enter-regions", new ArrayList<String>() {{
            add("portal_to_end"); add("end_portal"); add("silverfish_portal");
        }});
        cfg.set(base + "destination.world", "world_the_end");
        cfg.set(base + "destination.x", -1074.5);
        cfg.set(base + "destination.y",  45.0);
        cfg.set(base + "destination.z", -1064.5);
        cfg.set(base + "destination.yaw",   0.0);
        cfg.set(base + "destination.pitch", 0.0);

        // End exit -> spawn
        String base2 = "portals.definitions.end-exit.";
        cfg.set(base2 + "display",  "&a&lRETURN TO SPAWN");
        cfg.set(base2 + "subtitle", "&7Returning you to spawn...");
        cfg.set(base2 + "sound",    "CHICKEN_EGG_POP");
        cfg.set(base2 + "effect",   "SPAWN");
        cfg.set(base2 + "enter-regions", new ArrayList<String>() {{
            add("portal_to_spawn"); add("spawn_portal"); add("end_exit");
        }});
        cfg.set(base2 + "use-spawn", true);

        plugin.saveConfig();
    }

    /**
     * Persists portal definitions back to config.yml. Called by admin commands.
     */
    public synchronized void save() {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("portals.cooldown-ms", cooldownMs);
        cfg.set("portals.exit-velocity", exitVelocity);
        cfg.set("portals.poll-interval-ticks", pollIntervalTicks);

        // Wipe + rewrite definitions
        cfg.set("portals.definitions", null);
        for (Portal portal : portals.values()) {
            String base = "portals.definitions." + portal.id + ".";
            cfg.set(base + "display",   portal.display);
            cfg.set(base + "subtitle",  portal.subtitle);
            cfg.set(base + "sound",     portal.sound.name());
            cfg.set(base + "effect",    portal.effect.name());
            cfg.set(base + "enter-regions", new ArrayList<String>(portal.enterRegions));
            if (portal.useSpawn) {
                cfg.set(base + "use-spawn", true);
            } else if (portal.destination != null) {
                Location d = portal.destination;
                cfg.set(base + "destination.world", d.getWorld() != null ? d.getWorld().getName() : null);
                cfg.set(base + "destination.x", d.getX());
                cfg.set(base + "destination.y", d.getY());
                cfg.set(base + "destination.z", d.getZ());
                cfg.set(base + "destination.yaw",   (double) d.getYaw());
                cfg.set(base + "destination.pitch", (double) d.getPitch());
            }
        }
        plugin.saveConfig();
    }

    public Map<String, Portal> getPortals() { return Collections.unmodifiableMap(portals); }

    public Portal getPortal(String id) {
        return id == null ? null : portals.get(id.toLowerCase(Locale.ROOT));
    }

    public Portal createPortal(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (portals.containsKey(key)) return null;
        Portal portal = new Portal();
        portal.id = key;
        portal.display  = "&e&lPORTAL";
        portal.subtitle = "&7Teleporting...";
        portal.sound    = Sound.ENDERMAN_TELEPORT;
        portal.effect   = PortalEffect.NONE;
        portals.put(key, portal);
        return portal;
    }

    public boolean deletePortal(String id) {
        return portals.remove(id.toLowerCase(Locale.ROOT)) != null;
    }

    // ── Tick fallback ─────────────────────────────────────────────────────────

    @Override
    public void run() {
        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null || portals.isEmpty()) return;

        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isCoolingDown(p.getUniqueId(), now)) continue;
            tryPortal(p, wg);
        }

        // Drop stale cooldown entries so the map doesn't grow unbounded
        cooldowns.entrySet().removeIf(e -> now - e.getValue() > 30_000L);
    }

    // ── Move-event instant trigger ────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (portals.isEmpty()) return;
        // Only react on block-change to avoid firing on every micro-movement.
        Location from = e.getFrom();
        Location to   = e.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }

        Player p = e.getPlayer();
        if (isCoolingDown(p.getUniqueId(), System.currentTimeMillis())) return;

        WorldGuardPlugin wg = (WorldGuardPlugin) Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null) return;

        tryPortal(p, wg);
    }

    private boolean isCoolingDown(UUID uuid, long now) {
        Long last = cooldowns.get(uuid);
        return last != null && (now - last) < cooldownMs;
    }

    // ── Portal resolution ─────────────────────────────────────────────────────

    private void tryPortal(Player p, WorldGuardPlugin wg) {
        Location loc = p.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        RegionManager rm = wg.getRegionManager(world);
        if (rm == null) return;

        ApplicableRegionSet set;
        try {
            set = rm.getApplicableRegions(loc);
        } catch (Throwable t) {
            return;
        }

        for (ProtectedRegion region : set) {
            String rid = region.getId().toLowerCase(Locale.ROOT);
            Portal match = findPortalByRegion(rid);
            if (match != null) {
                fire(p, match);
                return;
            }
        }
    }

    private Portal findPortalByRegion(String regionId) {
        for (Portal portal : portals.values()) {
            for (String pattern : portal.enterRegions) {
                if (regionId.equals(pattern) || regionId.contains(pattern)) {
                    return portal;
                }
            }
        }
        return null;
    }

    // ── Teleport execution ────────────────────────────────────────────────────

    private void fire(Player p, Portal portal) {
        UUID uuid = p.getUniqueId();
        long now  = System.currentTimeMillis();

        // Claim the cooldown slot first so concurrent move+tick can't both fire.
        Long prev = cooldowns.putIfAbsent(uuid, now);
        if (prev != null && (now - prev) < cooldownMs) return;
        cooldowns.put(uuid, now);

        Location dest = resolveDestination(portal, p);
        if (dest == null || dest.getWorld() == null) {
            p.sendMessage("§cPortal destination is missing. Notify staff.");
            return;
        }

        // Retain facing if the stored destination has a null yaw.
        Location target = dest.clone();
        if (target.getYaw() == 0f && target.getPitch() == 0f) {
            target.setYaw(p.getLocation().getYaw());
            target.setPitch(0f);
        }

        p.setFallDistance(0f);
        p.teleport(target);

        if (exitVelocity > 0) {
            Vector push = target.getDirection().setY(0).normalize().multiply(exitVelocity);
            p.setVelocity(push);
        }

        TitleUtils.sendActionBar(p, color(portal.display) + " §8- " + color(portal.subtitle));
        p.playSound(target, portal.sound, 0.9f, 0.6f);

        switch (portal.effect) {
            case END:
                playEndBurst(target);
                break;
            case SPAWN:
                target.getWorld().playEffect(target.clone().add(0, 1, 0), Effect.ENDER_SIGNAL, 0);
                break;
            case NONE:
            default:
                break;
        }
    }

    private Location resolveDestination(Portal portal, Player p) {
        if (portal.useSpawn) {
            Location spawn = plugin.getSpawnManager() != null
                    ? plugin.getSpawnManager().getSpawnLocation()
                    : null;
            return spawn;
        }
        Location d = portal.destination;
        if (d == null) return null;
        if (d.getWorld() == null && portal.destinationWorldName != null) {
            // World might've loaded after config parsing
            d.setWorld(Bukkit.getWorld(portal.destinationWorldName));
        }
        return d;
    }

    private void playEndBurst(Location loc) {
        World w = loc.getWorld();
        if (w == null) return;
        for (double i = 0; i < Math.PI * 2; i += Math.PI / 8) {
            double x = Math.cos(i) * 1.5;
            double z = Math.sin(i) * 1.5;
            Location pl = loc.clone().add(x, 1.0, z);
            w.playEffect(pl, Effect.PORTAL, 0);
            if (Math.random() > 0.5) w.playEffect(pl, Effect.WITCH_MAGIC, 0);
        }
    }

    private static String color(String s) {
        return s == null ? "" : org.bukkit.ChatColor.translateAlternateColorCodes('&', s);
    }

    // ── Model ─────────────────────────────────────────────────────────────────

    public enum PortalEffect { NONE, END, SPAWN }

    public static class Portal {
        public String id;
        public String display   = "&e&lPORTAL";
        public String subtitle  = "&7Teleporting...";
        public Sound sound      = Sound.ENDERMAN_TELEPORT;
        public PortalEffect effect = PortalEffect.NONE;
        public final Set<String> enterRegions = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
        public Location destination;              // null if useSpawn=true
        public String destinationWorldName;       // retained for late world loads
        public boolean useSpawn = false;

        static Portal fromConfig(String id, ConfigurationSection sec) {
            Portal p = new Portal();
            p.id       = id;
            p.display  = sec.getString("display", "&e&lPORTAL");
            p.subtitle = sec.getString("subtitle", "&7Teleporting...");
            try { p.sound = Sound.valueOf(sec.getString("sound", "ENDERMAN_TELEPORT")); }
            catch (Exception ex) { p.sound = Sound.ENDERMAN_TELEPORT; }
            try { p.effect = PortalEffect.valueOf(sec.getString("effect", "NONE").toUpperCase(Locale.ROOT)); }
            catch (Exception ex) { p.effect = PortalEffect.NONE; }

            List<String> regions = sec.getStringList("enter-regions");
            for (String r : regions) {
                if (r != null && !r.isEmpty()) p.enterRegions.add(r.toLowerCase(Locale.ROOT));
            }

            p.useSpawn = sec.getBoolean("use-spawn", false);

            if (!p.useSpawn) {
                ConfigurationSection d = sec.getConfigurationSection("destination");
                if (d == null) return null;
                String worldName = d.getString("world");
                p.destinationWorldName = worldName;
                World world = worldName != null ? Bukkit.getWorld(worldName) : null;
                p.destination = new Location(
                        world,
                        d.getDouble("x"),
                        d.getDouble("y"),
                        d.getDouble("z"),
                        (float) d.getDouble("yaw", 0.0),
                        (float) d.getDouble("pitch", 0.0)
                );
            }

            if (p.enterRegions.isEmpty()) return null;
            return p;
        }

        public void setDestination(Location loc) {
            this.useSpawn = false;
            this.destination = loc.clone();
            this.destinationWorldName = loc.getWorld() != null ? loc.getWorld().getName() : null;
        }

        public void setSpawnDestination() {
            this.useSpawn = true;
            this.destination = null;
            this.destinationWorldName = null;
        }
    }
}
