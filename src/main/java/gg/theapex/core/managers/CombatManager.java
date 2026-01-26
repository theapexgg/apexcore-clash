package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CombatManager implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Long> combatTags = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastAttackerMap = new ConcurrentHashMap<>();
    private final Set<String> blockedCommands = new HashSet<>();

    // --- ACTION BAR OVERRIDE SYSTEM ---
    private final Map<UUID, Long> actionBarPauseUntil = new ConcurrentHashMap<>();
    private final Map<UUID, String> actionBarOverrideMsg = new ConcurrentHashMap<>();

    private BukkitTask tagTickerTask;
    private static final long TAG_DURATION_MS = 15000L;

    public CombatManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();

        // Ticker runs every 2 ticks (0.1s) for smooth updates
        this.tagTickerTask = new BukkitRunnable() {
            @Override
            public void run() {
                updateCombatTags();
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    public void shutdown() {
        if (tagTickerTask != null) {
            tagTickerTask.cancel();
            tagTickerTask = null;
        }
        combatTags.clear();
        actionBarPauseUntil.clear();
    }

    /**
     * Call this when you want to show a message (Enchant proc) that hides the combat timer briefly.
     * @param p The player
     * @param msg The message (e.g. "PLASMA STRIKE")
     * @param durationTicks How long to show it (e.g. 40 ticks = 2 seconds)
     */
    public void pushActionBarPriority(Player p, String msg, int durationTicks) {
        actionBarOverrideMsg.put(p.getUniqueId(), msg);
        actionBarPauseUntil.put(p.getUniqueId(), System.currentTimeMillis() + (durationTicks * 50L));
        // Force send immediately for instant feedback
        TitleUtils.sendActionBar(p, msg);
    }

    private void updateCombatTags() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = combatTags.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            UUID uuid = entry.getKey();
            Long expiry = entry.getValue();
            Player p = Bukkit.getPlayer(uuid);

            if (p == null || !p.isOnline()) {
                it.remove();
                lastAttackerMap.remove(uuid);
                continue;
            }

            // 1. Check for Overrides (Plasma, Trap, etc.)
            if (actionBarPauseUntil.containsKey(uuid)) {
                if (actionBarPauseUntil.get(uuid) > now) {
                    // Send the override message instead of the timer
                    String override = actionBarOverrideMsg.get(uuid);
                    if (override != null) TitleUtils.sendActionBar(p, override);
                    continue; // Skip standard timer
                } else {
                    // Expired
                    actionBarPauseUntil.remove(uuid);
                    actionBarOverrideMsg.remove(uuid);
                }
            }

            // 2. Standard Logic
            if (now > expiry) {
                it.remove();
                lastAttackerMap.remove(uuid);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a&lCOMBAT &8» &aYou are no longer in combat."));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
                TitleUtils.sendActionBar(p, "");
                continue;
            }

            long remainingMillis = expiry - now;
            double seconds = remainingMillis / 1000.0;
            String color = (seconds > 10.0) ? "&c" : (seconds > 5.0) ? "&6" : "&e";
            String timeString = String.format("%.1f", seconds);

            TitleUtils.sendActionBar(p, ChatColor.translateAlternateColorCodes('&',
                    "&c&lCOMBAT &8» " + color + timeString + "s"));
        }
    }

    // --- EXISTING METHODS (UNCHANGED) ---

    public void tag(Player victim, Player attacker) {
        if (victim.isDead() || attacker.isDead()) return;
        long duration = TAG_DURATION_MS;
        if (victim.equals(attacker)) duration = 10000L;

        long expiry = System.currentTimeMillis() + duration;

        if (!isTagged(victim)) {
            victim.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out."));
        }
        if (!victim.equals(attacker) && !isTagged(attacker)) {
            attacker.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out."));
        }

        combatTags.put(victim.getUniqueId(), expiry);
        combatTags.put(attacker.getUniqueId(), expiry);

        if (!victim.equals(attacker)) {
            lastAttackerMap.put(victim.getUniqueId(), attacker.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = null;

        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Projectile) {
            Projectile proj = (Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) {
                attacker = (Player) proj.getShooter();
            }
        }

        if (attacker != null) {
            tag(victim, attacker);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        clearTag(e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isTagged(e.getPlayer())) return;
        String message = e.getMessage().toLowerCase();
        String command = message.split(" ")[0];
        if (blockedCommands.contains(command)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (isTagged(p)) {
            p.setHealth(0.0);
            clearTag(p);
        }
    }

    public boolean isTagged(Player p) {
        if (p == null) return false;
        Long expiry = combatTags.get(p.getUniqueId());
        return expiry != null && expiry > System.currentTimeMillis();
    }

    public void clearTag(Player p) {
        if (p == null) return;
        combatTags.remove(p.getUniqueId());
        lastAttackerMap.remove(p.getUniqueId());
        actionBarPauseUntil.remove(p.getUniqueId()); // Clear pauses too
        if (p.isOnline()) {
            TitleUtils.sendActionBar(p, "");
        }
    }

    private void loadBlockedCommands() {
        blockedCommands.add("/spawn");
        blockedCommands.add("/home");
        blockedCommands.add("/tpa");
        blockedCommands.add("/tpaccept");
        blockedCommands.add("/tpdeny");
        blockedCommands.add("/clan");
        blockedCommands.add("/c");
        blockedCommands.add("/f");
        blockedCommands.add("/warp");
        blockedCommands.add("/koth");
        blockedCommands.add("/w");
        blockedCommands.add("/ec");
        blockedCommands.add("/enderchest");
        blockedCommands.add("/pv");
        blockedCommands.add("/playervault");
        blockedCommands.add("/vault");
        blockedCommands.add("/fix");
        blockedCommands.add("/repair");
        blockedCommands.add("/outpost");
        blockedCommands.add("/trash");
        blockedCommands.add("/ah");
        blockedCommands.add("/auction");
        blockedCommands.add("/shop");
        blockedCommands.add("/trade");
    }
}
