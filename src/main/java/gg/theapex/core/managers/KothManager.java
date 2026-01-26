package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.KothEvent;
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
    private BukkitTask schedulerTask;

    // Configurable Settings
    private String kothRegion = "koth1_cap";
    private int captureTime = 300; // seconds

    // SPAWN LOCATIONS (Hardcoded per request)
    // 792, 33, 2177 | 613, 33, 2357 | 434, 33, 2176 | 613, 33, 1997
    private final List<Location> spawnPoints = new ArrayList<>();


    private final Map<UUID, BukkitTask> pendingTeleports = new HashMap<>();

    public KothManager(ApexCore plugin) {
        this.plugin = plugin;
        loadConfig();
        initSpawns();
        startScheduler();
    }

    private void initSpawns() {
        World w = Bukkit.getWorld("world");
        if (w != null) {
            spawnPoints.add(new Location(w, 792.5, 33, 2177.5, 90,  0));
            spawnPoints.add(new Location(w, 613.5, 33, 2357.5, -180, 0));
            spawnPoints.add(new Location(w, 434.5, 33, 2176.5, -94, 0));
            spawnPoints.add(new Location(w, 613.5, 33, 1997.5, -180, 0));
        }
    }

    public void teleportToKoth(Player player) {
        if (spawnPoints.isEmpty()) {
            player.sendMessage(ChatColor.RED + "No KOTH spawn points available!");
            return;
        }

        // 1. Cancel any existing teleport attempt to prevent stacking
        if (pendingTeleports.containsKey(player.getUniqueId())) {
            pendingTeleports.get(player.getUniqueId()).cancel();
            pendingTeleports.remove(player.getUniqueId());
        }

        player.sendMessage(ChatColor.YELLOW + "Teleporting to KOTH in " + ChatColor.RED + "5 seconds" + ChatColor.YELLOW + "... Do not move!");

        // 2. Snapshot location to detect movement
        final Location startLoc = player.getLocation();
        final UUID uuid = player.getUniqueId();

        // 3. Schedule the timer (runs every 20 ticks = 1 second)
        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = 5;

            @Override
            public void run() {
                // Safety: Player logged out
                if (!player.isOnline()) {
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                // Logic: Cancel if moved (Ignore head rotation, detect walking/jumping)
                // 0.1 allows tiny jitters but catches actual movement
                if (startLoc.distanceSquared(player.getLocation()) > 0.1) {
                    player.sendMessage(ChatColor.RED + "Teleport cancelled due to movement.");
                    player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                // Logic: Teleport on 0
                if (secondsLeft <= 0) {
                    Location randomSpawn = spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size()));
                    player.teleport(randomSpawn);

                    player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 1f);
                    player.sendMessage(ChatColor.GREEN + "Teleported to KOTH!");

                    pendingTeleports.remove(uuid);
                    this.cancel();
                    return;
                }

                // Optional: Countdown Message (Uncomment if you want chat spam)
                // player.sendMessage(ChatColor.YELLOW + "Teleporting in " + secondsLeft + "...");

                secondsLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        // 4. Track the task
        pendingTeleports.put(uuid, task);
    }


    // --- API METHODS ---

    public boolean isRunning() {
        return activeKoth != null && activeKoth.isActive();
    }

    public void startEvent( int seconds) {
        if (isRunning()) {
            activeKoth.stop();
        }
        activeKoth = new KothEvent(plugin, seconds);
        plugin.getEventManager().startEvent(activeKoth);
    }

    public void startKoth() {
        startEvent(this.captureTime);
    }

    public void stopKoth() {
        if (activeKoth != null) {
            activeKoth.stop();
            activeKoth = null;
        }
    }

    public void shutdown() {
        if (schedulerTask != null) {
            schedulerTask.cancel();
        }
        for (BukkitTask task : pendingTeleports.values()) {
            task.cancel();
        }
        pendingTeleports.clear();
    }

    // --- GUI HELPERS ---

    public String getActiveKoth() {
        if (!isRunning()) return null;
        String name = activeKoth.getName();
        return name.substring(0, 1).toUpperCase() + name.substring(1);
    }

    public List<String> getArenaNames() {
        List<String> list = new ArrayList<>();
        String name = kothRegion.substring(0, 1).toUpperCase() + kothRegion.substring(1);
        list.add(name);
        return list;
    }

    /**
     * Teleports player to a random KOTH entrance.
     */
    public void teleportToKoth(Player p, String arenaName) {
        if (spawnPoints.isEmpty()) {
            p.performCommand("warp " + arenaName.toLowerCase());
            return;
        }

        Location loc = spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size()));
        p.teleport(loc);
        p.sendMessage("§e§lWARP §8» §7Teleported to KOTH entrance.");
    }

    // --- TAB LIST IMPLEMENTATION (Formatted Time) ---

    public String getNextKothFormatted() {
        if (isRunning()) return "&aActive!";
        if (schedules.isEmpty()) return "&cNone";

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nearestKoth = null;

        for (KothSchedule schedule : schedules) {
            for (DayOfWeek day : schedule.getDays()) {
                LocalDateTime next = calculateNextOccurrence(now, day, schedule.getTime());
                if (nearestKoth == null || next.isBefore(nearestKoth)) {
                    nearestKoth = next;
                }
            }
        }

        if (nearestKoth == null) return "&cUnknown";

        Duration duration = Duration.between(now, nearestKoth);
        long seconds = Math.max(0, duration.getSeconds());
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;

        if (hours == 0 && minutes == 0) return "<1m";

        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("h ");
        sb.append(minutes).append("m");

        return sb.toString();
    }

    private LocalDateTime calculateNextOccurrence(LocalDateTime now, DayOfWeek day, LocalTime time) {
        LocalDateTime candidate = now.with(TemporalAdjusters.nextOrSame(day))
                .withHour(time.getHour())
                .withMinute(time.getMinute())
                .withSecond(0)
                .withNano(0);

        if (candidate.isBefore(now)) {
            candidate = candidate.plusWeeks(1);
        }
        return candidate;
    }

    // --- CONFIG & SCHEDULER ---

    private void loadConfig() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("koth");
        if (section == null) {
            plugin.getConfig().set("koth.region", "koth1_cap");
            plugin.getConfig().set("koth.capture-time", 300);
            plugin.getConfig().set("koth.schedules", new ArrayList<>());
            plugin.saveConfig();
            return;
        }

        this.kothRegion = section.getString("region", "koth1_cap");
        this.captureTime = section.getInt("capture-time", 300);

        schedules.clear();

        // Your YAML is a list of maps: - time: "09:00"  days: [MONDAY,...]
        // getMapList() is the correct way to read that. [web:258][web:257]
        List<Map<?, ?>> list = section.getMapList("schedules");
        if (list == null || list.isEmpty()) return;

        for (Map<?, ?> map : list) {
            if (map == null) continue;

            Object timeObj = map.get("time");
            Object daysObj = map.get("days");

            if (timeObj == null || daysObj == null) continue;

            String timeStr = String.valueOf(timeObj).trim();

            List<String> dayStrs = new ArrayList<>();
            if (daysObj instanceof List) {
                for (Object o : (List<?>) daysObj) {
                    if (o != null) dayStrs.add(String.valueOf(o));
                }
            }

            if (dayStrs.isEmpty()) continue;

            try {
                schedules.add(new KothSchedule(timeStr, dayStrs));
            } catch (Exception ignored) {
                // If someone misconfigured time format, skip entry safely
            }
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
                        startKoth();
                        break;
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // checks every 60s
    }

    // --- GETTERS ---
    public int getWeekdayCount() { return schedules.stream().mapToInt(KothSchedule::getWeekdayOccurrences).sum(); }
    public int getWeekendCount() { return schedules.stream().mapToInt(KothSchedule::getWeekendOccurrences).sum(); }
    public String getScheduleInfo() { return "§7Weekdays: §f" + getWeekdayCount() + " §7| Weekends: §f" + getWeekendCount(); }
    public void setKothRegion(String region) { this.kothRegion = region; plugin.getConfig().set("koth.region", region); plugin.saveConfig(); }
    public List<KothSchedule> getSchedules() { return schedules; }
    public String getKothRegion() { return kothRegion; }
    public int getCaptureTime() { return captureTime; }
    public static KothManager getInstance() { return ApexCore.getInstance().getKothManager(); }

    // Inner Class
    public static class KothSchedule {
        private final LocalTime time;
        private final List<DayOfWeek> days;
        private LocalTime lastStartTime = null;

        public KothSchedule(String timeStr, List<String> dayStrs) {
            // Accept "9:00" and normalize to "09:00"
            if (timeStr.split(":").length == 2 && timeStr.split(":")[0].length() == 1) timeStr = "0" + timeStr;

            this.time = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));
            this.days = dayStrs.stream()
                    .map(d -> {
                        try {
                            return DayOfWeek.valueOf(d.toUpperCase());
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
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
    }
}
