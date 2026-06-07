package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class KothManager {

    private final ApexCore plugin;
    private final List<KothSchedule> schedules = new ArrayList<>();

    private KothEvent activeKoth = null;
    private BukkitTask kothTask = null;
    private BukkitTask schedulerTask;

    private String kothRegion = "koth1_cap";
    private String endRegion = "koth1_cap";
    private String conquestRegion = "conquest_cap";
    /** If null/empty after load, fall back to {@link KothEvent#buildDisplayName(String)}. */
    private String kothDisplayNameOverride = "Snow KoTH";
    private String endDisplayNameOverride;
    private String conquestDisplayNameOverride;
    private int captureTime = 300;

    private final List<Location> spawnPoints = new ArrayList<>();
    private final Map<UUID, BukkitTask> pendingTeleports = new HashMap<>();

    public KothManager(ApexCore plugin) {
        this.plugin = plugin;
        loadConfig();
        loadSpawnPoints();
        startScheduler();
    }

    // -----------------------------------------------------------------------
    // Spawn points — load from config, fall back to hardcoded defaults
    // -----------------------------------------------------------------------

    private void loadSpawnPoints() {
        spawnPoints.clear();
        List<String> saved = plugin.getConfig().getStringList("koth.spawn-points");
        if (!saved.isEmpty()) {
            for (String entry : saved) {
                Location loc = parseLocationString(entry);
                if (loc != null) spawnPoints.add(loc);
            }
            return;
        }
        // Default hardcoded spawn points (used until admin configures via /koth setspawn)
        World w = Bukkit.getWorld("world");
        if (w != null) {
            spawnPoints.add(new Location(w, 792.5, 33, 2177.5, 90, 0));
            spawnPoints.add(new Location(w, 613.5, 33, 2357.5, -180, 0));
            spawnPoints.add(new Location(w, 434.5, 33, 2176.5, -94, 0));
            spawnPoints.add(new Location(w, 613.5, 33, 1997.5, -180, 0));
        }
    }

    public void addSpawnPoint(Location loc) {
        spawnPoints.add(loc.clone());
        saveSpawnPoints();
    }

    public void clearSpawnPoints() {
        spawnPoints.clear();
        plugin.getConfig().set("koth.spawn-points", new ArrayList<>());
        plugin.saveConfig();
    }

    /** 1-based index, same as {@code /koth setspawn list}. */
    public void removeSpawnPoint(int oneBasedIndex) {
        int i = oneBasedIndex - 1;
        if (i < 0 || i >= spawnPoints.size()) return;
        spawnPoints.remove(i);
        saveSpawnPoints();
    }

    /**
     * Sets {@code koth.region} from the highest-priority WG region at the player's block.
     * @return false if no usable region
     */
    public boolean setKothRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__). Stand inside the capture poly.");
            return false;
        }
        setKothRegion(id);
        p.sendMessage(ChatColor.GREEN + "KoTH capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    /**
     * Sets {@code koth.conquest-region} from WG at feet (single Conquest zone).
     */
    public boolean setConquestRegionFromFeet(Player p) {
        String id = KothRegionUtil.highestPriorityRegionIdAt(p.getLocation());
        if (id == null) {
            p.sendMessage(ChatColor.RED + "No WorldGuard region here (excluding __global__).");
            return false;
        }
        setConquestRegion(id);
        p.sendMessage(ChatColor.DARK_PURPLE + "Conquest capture zone set to " + ChatColor.WHITE + id);
        return true;
    }

    public List<Location> getSpawnPoints() { return spawnPoints; }

    private void saveSpawnPoints() {
        List<String> serialized = new ArrayList<>();
        for (Location loc : spawnPoints) serialized.add(serializeLocation(loc));
        plugin.getConfig().set("koth.spawn-points", serialized);
        plugin.saveConfig();
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":"
                + loc.getX() + ":" + loc.getY() + ":" + loc.getZ() + ":"
                + loc.getYaw() + ":" + loc.getPitch();
    }

    private Location parseLocationString(String s) {
        try {
            String[] parts = s.split(":");
            World w = Bukkit.getWorld(parts[0]);
            if (w == null) return null;
            double x = Double.parseDouble(parts[1]);
            double y = Double.parseDouble(parts[2]);
            double z = Double.parseDouble(parts[3]);
            float yaw   = parts.length > 4 ? Float.parseFloat(parts[4]) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5]) : 0f;
            return new Location(w, x, y, z, yaw, pitch);
        } catch (Exception ignored) { return null; }
    }

    public void cancelPendingTeleport(Player player) {
        if (player == null) return;
        BukkitTask task = pendingTeleports.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    /** Conquest-only: warmup teleport to a configured conquest spawn point while the event is live. */
    public void teleportToConquest(Player player) {
        if (plugin.getCombatManager() != null && plugin.getCombatManager().blockCombatTeleport(player)) {
            return;
        }
        if (!isRunning() || activeKoth == null || activeKoth.getType() != KothEvent.KothType.CONQUEST) {
            player.sendMessage(ChatColor.RED + "Conquest is not active right now.");
            return;
        }
        if (spawnPoints.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No Conquest spawn points configured. Ask staff to use /koth setspawn add.");
            return;
        }

        if (pendingTeleports.containsKey(player.getUniqueId())) {
            pendingTeleports.get(player.getUniqueId()).cancel();
            pendingTeleports.remove(player.getUniqueId());
        }

        player.sendMessage(ChatColor.YELLOW + "Teleporting to Conquest in " + ChatColor.RED + "5 seconds" + ChatColor.YELLOW + "... Do not move!");

        final Location startLoc = player.getLocation();
        final UUID uuid = player.getUniqueId();

        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = 5;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                if (startLoc.distanceSquared(player.getLocation()) > 0.1) {
                    player.sendMessage(ChatColor.RED + "Teleport cancelled due to movement.");
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                    pendingTeleports.remove(uuid);
                    plugin.getCombatManager().sendCombatTeleportDenied(player);
                    this.cancel();
                    return;
                }

                if (secondsLeft <= 0) {
                    Location randomSpawn = spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size()));
                    player.teleport(randomSpawn);
                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    player.sendMessage(ChatColor.GREEN + "Teleported to Conquest!");
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }
                secondsLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        pendingTeleports.put(uuid, task);
    }

    public boolean isRunning() {
        return activeKoth != null && activeKoth.getState() == GameEvent.GameState.RUNNING;
    }

    public void startEvent(KothEvent.KothType type) {
        startEvent(type, KothHill.SNOW);
    }

    public void startEvent(KothEvent.KothType type, KothHill hill) {
        if (isRunning()) stopKoth();

        int time = (type == KothEvent.KothType.CONQUEST) ? 35 * 60 : captureTime;
        KothHill useHill = type == KothEvent.KothType.STANDARD
                ? (hill != null ? hill : KothHill.SNOW) : null;
        activeKoth = new KothEvent(plugin, time, type, useHill);
        activeKoth.forceActiveState();
        activeKoth.onStart();

        kothTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (activeKoth != null && activeKoth.getState() == GameEvent.GameState.RUNNING) {
                    activeKoth.tick();
                } else {
                    this.cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }


    public void startKoth() {
        startEvent(KothEvent.KothType.STANDARD);
    }

    public void startConquest() {
        startEvent(KothEvent.KothType.CONQUEST);
    }

    public void stopKoth() {
        if (activeKoth != null) {
            activeKoth.onStop();
            activeKoth = null;
        }
        if (kothTask != null) {
            kothTask.cancel();
            kothTask = null;
        }
    }




    public void shutdown() {
        if (schedulerTask != null) schedulerTask.cancel();
        if (kothTask != null) kothTask.cancel();
        for (BukkitTask task : pendingTeleports.values()) task.cancel();
        pendingTeleports.clear();
    }

    public KothEvent getActiveKoth() {
        if (!isRunning()) return null;
        return activeKoth;
    }

    /**
     * Returns a human-readable countdown to the next event of the given type.
     * Used by GUI and PAPI expansion.
     */
    public String getNextEventFormatted(KothEvent.KothType type) {
        return getNextEventFormatted(type, null);
    }

    public String getNextEventFormatted(KothEvent.KothType type, KothHill hill) {
        if (isRunning() && activeKoth != null && activeKoth.getType() == type) {
            if (hill == null || type != KothEvent.KothType.STANDARD || activeKoth.getHill() == hill) {
                return type == KothEvent.KothType.CONQUEST ? "&d&lACTIVE NOW!" : "&a&lACTIVE NOW!";
            }
        }

        long totalSeconds = secondsUntilNearestOccurrence(type, hill);
        if (totalSeconds == Long.MAX_VALUE) return "&cNone scheduled";
        long hours   = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;

        if (hours == 0 && minutes == 0) return "&e<1m";
        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("h ");
        sb.append(minutes).append("m");
        return sb.toString();
    }

    // Keep the old one as a delegate for backwards compat
    public String getNextKothFormatted() {
        return getNextEventFormatted(KothEvent.KothType.STANDARD);
    }

    /**
     * Seconds until the next scheduled start of this KoTH type, {@code 0} if one is live,
     * or {@link Long#MAX_VALUE} if nothing is configured.
     */
    public long getSecondsUntilNext(KothEvent.KothType type) {
        return getSecondsUntilNext(type, null);
    }

    public long getSecondsUntilNext(KothEvent.KothType type, KothHill hill) {
        if (isRunning() && activeKoth != null && activeKoth.getType() == type) {
            if (hill == null || type != KothEvent.KothType.STANDARD || activeKoth.getHill() == hill) {
                return 0L;
            }
        }
        return secondsUntilNearestOccurrence(type, hill);
    }

    private long secondsUntilNearestOccurrence(KothEvent.KothType type) {
        return secondsUntilNearestOccurrence(type, null);
    }

    private long secondsUntilNearestOccurrence(KothEvent.KothType type, KothHill hillFilter) {
        if (schedules.isEmpty()) return Long.MAX_VALUE;

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nearest = null;

        for (KothSchedule schedule : schedules) {
            if (schedule.getType() != type) continue;
            if (hillFilter != null && type == KothEvent.KothType.STANDARD && schedule.getHill() != hillFilter) {
                continue;
            }
            for (DayOfWeek day : schedule.getDays()) {
                LocalDateTime next = calculateNextOccurrence(now, day, schedule.getTime());
                if (nearest == null || next.isBefore(nearest)) nearest = next;
            }
        }

        if (nearest == null) return Long.MAX_VALUE;
        return Math.max(0L, Duration.between(now, nearest).getSeconds());
    }

    private LocalDateTime calculateNextOccurrence(LocalDateTime now, DayOfWeek day, LocalTime time) {
        LocalDateTime candidate = now.with(TemporalAdjusters.nextOrSame(day))
                .withHour(time.getHour()).withMinute(time.getMinute()).withSecond(0).withNano(0);
        if (candidate.isBefore(now)) candidate = candidate.plusWeeks(1);
        return candidate;
    }

    private void loadConfig() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("koth");
        if (section == null) {
            plugin.getConfig().set("koth.region", "koth1_cap");
            plugin.getConfig().set("koth.capture-time", 300);
            plugin.getConfig().set("koth.schedules", new ArrayList<>());
            plugin.saveConfig();
            return;
        }

        this.kothRegion     = section.getString("region", "koth1_cap");
        this.endRegion      = section.getString("end-region", kothRegion);
        this.conquestRegion = section.getString("conquest-region", kothRegion);
        this.captureTime    = section.getInt("capture-time", 300);
        String dn = section.getString("display-name", "Snow KoTH");
        if (dn != null) dn = dn.trim();
        this.kothDisplayNameOverride = (dn == null || dn.isEmpty()) ? null : dn;
        String endDn = section.getString("end-display-name", "End KoTH");
        if (endDn != null) endDn = endDn.trim();
        this.endDisplayNameOverride = (endDn == null || endDn.isEmpty()) ? null : endDn;
        String conqDn = section.getString("conquest-display-name", null);
        if (conqDn != null) conqDn = conqDn.trim();
        this.conquestDisplayNameOverride = (conqDn == null || conqDn.isEmpty()) ? null : conqDn;

        schedules.clear();
        List<Map<?, ?>> list = section.getMapList("schedules");
        if (list == null || list.isEmpty()) return;

        for (Map<?, ?> map : list) {
            if (map == null) continue;
            Object timeObj = map.get("time");
            Object typeObj = map.get("type");
            Object daysObj = map.get("days");
            if (timeObj == null || daysObj == null) continue;

            String timeStr = String.valueOf(timeObj).trim();
            KothEvent.KothType parsedType = KothEvent.KothType.STANDARD;

            if (typeObj != null && String.valueOf(typeObj).equalsIgnoreCase("CONQUEST")) {
                parsedType = KothEvent.KothType.CONQUEST;
            }

            List<String> dayStrs = new ArrayList<>();
            if (daysObj instanceof List) {
                for (Object o : (List<?>) daysObj) if (o != null) dayStrs.add(String.valueOf(o));
            }

            if (dayStrs.isEmpty()) continue;

            KothHill hill = KothHill.SNOW;
            if (parsedType == KothEvent.KothType.STANDARD && map.containsKey("hill")) {
                hill = KothHill.fromConfig(String.valueOf(map.get("hill")));
            }

            try {
                schedules.add(new KothSchedule(timeStr, dayStrs, parsedType, hill));
            } catch (Exception ignored) {}
        }
    }

    private void startScheduler() {
        schedulerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (isRunning()) return;
                LocalTime now = LocalTime.now().truncatedTo(ChronoUnit.MINUTES);
                DayOfWeek today = LocalDate.now().getDayOfWeek();

                for (KothSchedule schedule : schedules) {
                    if (schedule.shouldStart(now, today)) {
                        startEvent(schedule.getType(), schedule.getHill());
                        break;
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    public void setKothRegion(String region) {
        this.kothRegion = region;
        plugin.getConfig().set("koth.region", region);
        plugin.saveConfig();
    }

    public void setConquestRegion(String region) {
        this.conquestRegion = region;
        plugin.getConfig().set("koth.conquest-region", region);
        plugin.saveConfig();
    }

    public List<KothSchedule> getSchedules() { return schedules; }
    public int getCaptureTimeSeconds() { return captureTime; }
    public String getKothRegion() { return kothRegion; }
    public String getEndRegion() { return (endRegion != null && !endRegion.isEmpty()) ? endRegion : kothRegion; }
    public String getConquestRegion() { return (conquestRegion != null && !conquestRegion.isEmpty()) ? conquestRegion : kothRegion; }

    public String getRegionForHill(KothHill hill) {
        return hill == KothHill.END ? getEndRegion() : kothRegion;
    }

    /** Clean player-facing label for the configured KoTH region. Admin-safe (no WG IDs leaked). */
    public String getKothDisplayName() {
        return getDisplayNameForHill(KothHill.SNOW);
    }

    public String getDisplayNameForHill(KothHill hill) {
        if (hill == KothHill.END) {
            if (endDisplayNameOverride != null && !endDisplayNameOverride.isEmpty()) {
                return ChatUtil.color(endDisplayNameOverride);
            }
            return KothEvent.buildDisplayName(getEndRegion());
        }
        if (kothDisplayNameOverride != null && !kothDisplayNameOverride.isEmpty()) {
            return ChatUtil.color(kothDisplayNameOverride);
        }
        return KothEvent.buildDisplayName(kothRegion);
    }

    /** Clean player-facing label for the configured Conquest region. Admin-safe (no WG IDs leaked). */
    public String getConquestDisplayName() {
        if (conquestDisplayNameOverride != null && !conquestDisplayNameOverride.isEmpty()) {
            return ChatUtil.color(conquestDisplayNameOverride);
        }
        return KothEvent.buildDisplayName(getConquestRegion());
    }
    public static KothManager getInstance() { return ApexCore.getInstance().getKothManager(); }

    // -----------------------------------------------------------------------
    // KothSchedule
    // -----------------------------------------------------------------------
    public static class KothSchedule {
        private final LocalTime time;
        private final List<DayOfWeek> days;
        private final KothEvent.KothType type;
        private final KothHill hill;
        private LocalTime lastStartTime = null;

        public KothSchedule(String timeStr, List<String> dayStrs, KothEvent.KothType type, KothHill hill) {
            this.type = type;
            this.hill = type == KothEvent.KothType.STANDARD
                    ? (hill != null ? hill : KothHill.SNOW) : KothHill.SNOW;
            if (timeStr.split(":").length == 2 && timeStr.split(":")[0].length() == 1) timeStr = "0" + timeStr;
            this.time = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));
            this.days = dayStrs.stream().map(d -> {
                try { return DayOfWeek.valueOf(d.toUpperCase()); } catch (Exception e) { return null; }
            }).filter(Objects::nonNull).collect(Collectors.toList());
        }

        public boolean shouldStart(LocalTime now, DayOfWeek today) {
            if (!days.contains(today)) return false;
            if (now.getHour() == time.getHour() && now.getMinute() == time.getMinute()) {
                LocalTime nowMinute = now.truncatedTo(ChronoUnit.MINUTES);
                if (lastStartTime != null && lastStartTime.equals(nowMinute)) return false;
                lastStartTime = nowMinute;
                return true;
            }
            return false;
        }

        public int getWeekdayOccurrences() {
            return (int) days.stream().filter(d -> d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY).count();
        }

        public int getWeekendOccurrences() {
            return (int) days.stream().filter(d -> d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY).count();
        }

        public LocalTime getTime() { return time; }
        public List<DayOfWeek> getDays() { return days; }
        public KothEvent.KothType getType() { return type; }
        public KothHill getHill() { return hill; }
    }
}
