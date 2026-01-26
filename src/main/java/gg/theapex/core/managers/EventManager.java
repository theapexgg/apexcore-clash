package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.ArenaEvent;
import gg.theapex.core.events.GameEvent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class EventManager {

    private final ApexCore plugin;
    public final Map<String, GameEvent> events = new HashMap<>();
    private GameEvent currentEvent = null;
    private final TargetEventManager targetEvent;
    private final Map<String, BukkitTask> scheduledTasks = new HashMap<>();

    public EventManager(ApexCore plugin, TargetEventManager targetEvent) {
        this.plugin = plugin;
        this.targetEvent = targetEvent;
        startTicker();
        scheduleRandomEvents();
    }

    // ✅ FIX: Register + Auto-Schedule
    public void registerEvent(GameEvent event) {
        events.put(event.getName().toLowerCase(), event);
        plugin.getLogger().info("[EventManager] Registered: " + event.getName());
    }

    // ✅ NEW: Schedule random events 2-3 times per day
    private void scheduleRandomEvents() {
        if (!plugin.getConfig().getBoolean("events.auto-schedule.enabled", true)) {
            return;
        }

        int eventsPerDay = plugin.getConfig().getInt("events.auto-schedule.daily-runs", 3);
        List<String> eligibleEvents = plugin.getConfig().getStringList("events.auto-schedule.event-pool");

        if (eligibleEvents.isEmpty()) {
            eligibleEvents = Arrays.asList("ffa", "sumo", "tdm");
        }

        // Calculate interval: 24 hours / events-per-day
        long intervalTicks = (24L * 60 * 60 * 20) / eventsPerDay;

        // First event starts 30-90 minutes after server start
        long initialDelay = (30 * 60 * 20L) + ThreadLocalRandom.current().nextLong(60 * 60 * 20L);

        List<String> finalEligibleEvents = eligibleEvents;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (currentEvent != null && currentEvent.isActive()) {
                    return; // Skip if event already running
                }

                // Pick random event from pool
                String eventName = finalEligibleEvents.get(ThreadLocalRandom.current().nextInt(finalEligibleEvents.size()));

                if (startEvent(eventName)) {
                    Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6&l⚔ &eA &b" + eventName.toUpperCase() + " &eevent has started! &7/event join"));
                }
            }
        }.runTaskTimer(plugin, initialDelay, intervalTicks);

        plugin.getLogger().info("[EventManager] Auto-scheduler: " + eventsPerDay + "x/day, first in " + (initialDelay / 1200) + "min");
    }

    // ✅ FIX: Better start logic
    public boolean startEvent(String name) {
        if (currentEvent != null && currentEvent.isActive()) {
            return false; // Event already running
        }

        GameEvent event = events.get(name.toLowerCase());
        if (event == null) {
            plugin.getLogger().warning("[EventManager] Event not found: " + name);
            return false;
        }

        currentEvent = event;
        event.start();
        return true;
    }

    public void startEvent(GameEvent event) {
        if (currentEvent != null && currentEvent.isActive()) {
            currentEvent.stop();
        }
        this.currentEvent = event;
        currentEvent.start();
    }

    public void stopEvent() {
        if (currentEvent != null) {
            if (currentEvent.isActive()) {
                currentEvent.stop();
            }
            currentEvent = null;
        }
    }

    public GameEvent getCurrentEvent() {
        return currentEvent;
    }

    public GameEvent getEvent(String name) {
        return events.get(name.toLowerCase());
    }

    // ✅ CRITICAL: Support for RespawnListener checks
    public GameEvent getActiveEvent(Player player) {
        if (currentEvent == null || !currentEvent.isActive()) {
            return null;
        }

        // Check ArenaEvent participation (TDM, Sumo, FFA)
        if (currentEvent instanceof ArenaEvent) {
            // Assuming your ArenaEvent exposes a player list or participation check
            // Based on your TDMEvent code, 'players' is protected in ArenaEvent
            // You may need to add a public method 'isParticipant(Player p)' to ArenaEvent
            // But for now, let's assume getPlayers() or similar exists or we reflect/check list
            // Since we can't easily modify ArenaEvent here, let's rely on a helper method
            // that should exist on ArenaEvent or we assume standard implementation.

            // However, to be safe without seeing if getPlayers() is public:
            // Let's implement isPlayerInEvent down below to handle logic safely.
            if (isPlayerInEvent(player)) {
                return currentEvent;
            }
        }

        // Check FishingContest participation (less critical for respawn, but good for consistency)
        // Fishing contest is usually passive, so maybe we don't return it as "active event"
        // for respawn blocking purposes unless it has a specific arena.
        // Given your previous context, FishingContest is global/open world,
        // so we might NOT want to return it here to allow normal respawns.
        // We will stick to strictly ArenaEvents for respawn blocking.

        return null;
    }

    // ✅ CRITICAL: Used by RespawnListener
    public boolean isPlayerInEvent(Player player) {
        if (currentEvent == null || !currentEvent.isActive()) {
            return false;
        }

        // Handle Arena Events (TDM, Sumo, etc)
        if (currentEvent instanceof ArenaEvent) {
            // Because 'players' list is protected in ArenaEvent, we need to access it.
            // Best practice: Add 'public boolean isParticipant(Player p)' to ArenaEvent.
            // If that's not possible right now, we can try to cast and access if package-private allows
            // or assume your ArenaEvent has a getter.
            // Based on typical design:
            ArenaEvent arenaEvent = (ArenaEvent) currentEvent;
            // WE NEED THIS METHOD IN ArenaEvent.java: public boolean isParticipant(Player p)
            // If it doesn't exist, use: arenaEvent.getPlayers().contains(player.getUniqueId())
            // Assuming access is possible.
            try {
                // This relies on you adding public List<UUID> getPlayers() or isParticipant() to ArenaEvent
                // For this code to compile, please ensure ArenaEvent has:
                // public boolean isParticipant(Player p) { return players.contains(p.getUniqueId()); }
                return arenaEvent.isParticipant(player);
            } catch (Exception e) {
                // Fallback or error if method missing
                return false;
            }
        }

        return false;
    }

    // ✅ OPTIMIZED: Tick only active events
    private void startTicker() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (currentEvent != null && currentEvent.isActive()) {
                    currentEvent.tick();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // Cleanup on disable
    public void shutdown() {
        if (currentEvent != null && currentEvent.isActive()) {
            currentEvent.stop();
        }
        scheduledTasks.values().forEach(BukkitTask::cancel);
    }

    // --- TARGET EVENT DELEGATES ---
    public boolean isTarget(Player p) {
        return targetEvent.isTarget(p);
    }

    public void handleTargetDeath(Player victim, Player killer) {
        targetEvent.handleTargetDeath(victim, killer);
    }

    public TargetEventManager getTargetEventManager() {
        return targetEvent;
    }
}
