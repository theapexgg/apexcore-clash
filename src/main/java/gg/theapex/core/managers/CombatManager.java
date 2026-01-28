package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CombatManager implements Listener {

    private final ApexCore plugin;

    // Data Maps
    private final Map<UUID, Long> combatTags = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastAttackerMap = new ConcurrentHashMap<>();
    private final Set<String> blockedCommands = new HashSet<>();
    private final Set<UUID> kickedPlayers = Collections.synchronizedSet(new HashSet<>());

    // Action Bar Override (Traps, Procs, etc.)
    private final Map<UUID, Long> actionBarPauseUntil = new ConcurrentHashMap<>();
    private final Map<UUID, String> actionBarOverrideMsg = new ConcurrentHashMap<>();

    private BukkitTask tagTickerTask;
    private static final long TAG_DURATION_MS = 15000L; // 15s Standard
    private static final long SELF_TAG_DURATION_MS = 15000L; // Self-damage is usually same duration in HCF/KitPvP

    public CombatManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();

        // Ticker: Updates Action Bar every 0.1s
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
        kickedPlayers.clear();
    }

    /**
     * Call this to show "TRAPPED" or "PLASMA" instead of timer.
     */
    public void pushActionBarPriority(Player p, String msg, int durationTicks) {
        actionBarOverrideMsg.put(p.getUniqueId(), msg);
        actionBarPauseUntil.put(p.getUniqueId(), System.currentTimeMillis() + (durationTicks * 50L));
        TitleUtils.sendActionBar(p, msg);
    }

    // --- CORE LOGIC ---

    public void tag(Player victim, Player attacker) {
        if (victim.isDead() || attacker.isDead()) return;

        long now = System.currentTimeMillis();
        boolean isSelf = victim.equals(attacker);

        // 1. Calculate New Expiry
        long duration = isSelf ? SELF_TAG_DURATION_MS : TAG_DURATION_MS;
        long newExpiry = now + duration;

        // 2. EXPLOIT FIX: Bow Boost Logic
        // Only update if the new tag is LONGER than their current tag.
        // This prevents bow boosting from reducing a 14s timer to 10s.
        if (isTagged(victim)) {
            long currentExpiry = combatTags.get(victim.getUniqueId());
            if (newExpiry <= currentExpiry) {
                // Do not update tag, but do update "Last Attacker"
                if (!isSelf) lastAttackerMap.put(victim.getUniqueId(), attacker.getUniqueId());
                return;
            }
        }

        // 3. Apply Tag
        if (!isTagged(victim)) {
            victim.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out"));
        }
        combatTags.put(victim.getUniqueId(), newExpiry);

        if (!isSelf) {
            if (!isTagged(attacker)) {
                attacker.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out"));
            }
            // Attacker gets tagged too
            combatTags.put(attacker.getUniqueId(), newExpiry);
            lastAttackerMap.put(victim.getUniqueId(), attacker.getUniqueId());
        }
    }

    // --- EVENT HANDLERS ---

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = null;

        // EXPLOIT FIX: Pearl Damage
        if (e.getDamager() instanceof EnderPearl) return; // Pearls do not tag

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
        // If they died in combat, maybe drop a head or giving killer credits?
        // Logic handled in a separate DeathListener usually.
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isTagged(e.getPlayer())) return;

        // Check for "allow-list" logic if you prefer, but block-list is standard
        String message = e.getMessage().toLowerCase();
        String command = message.split(" ")[0];

        if (blockedCommands.contains(command)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
        }
    }

    // SAFETY: Prevent Kicks from Killing
    @EventHandler(priority = EventPriority.LOWEST)
    public void onKick(PlayerKickEvent e) {
        kickedPlayers.add(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        // If they were kicked, do NOT kill them.
        if (kickedPlayers.contains(uuid)) {
            kickedPlayers.remove(uuid);
            clearTag(p);
            return;
        }

        if (isTagged(p)) {
            // Log Combat Logger
            Player killer = Bukkit.getPlayer(lastAttackerMap.get(uuid));
            String killerName = (killer != null) ? killer.getName() : "Environment";
            Bukkit.broadcastMessage(ChatColor.RED + p.getName() + " logged out in combat");

            p.setHealth(0.0); // Kill them
        }

        clearTag(p);
    }

    // --- TICKER & UTILS ---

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

            // 1. Check Overrides
            if (actionBarPauseUntil.containsKey(uuid)) {
                if (actionBarPauseUntil.get(uuid) > now) {
                    // Send override
                    String override = actionBarOverrideMsg.get(uuid);
                    if (override != null) TitleUtils.sendActionBar(p, override);
                    continue;
                } else {
                    actionBarPauseUntil.remove(uuid);
                    actionBarOverrideMsg.remove(uuid);
                }
            }

            // 2. Timer Logic
            if (now > expiry) {
                // Expired
                it.remove();
                lastAttackerMap.remove(uuid);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a&lCOMBAT &8» &aYou are no longer in combat"));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
                TitleUtils.sendActionBar(p, "");
            } else {
                // Tick
                long remainingMillis = expiry - now;
                double seconds = remainingMillis / 1000.0;
                String color = (seconds > 10.0) ? "&c" : (seconds > 5.0) ? "&6" : "&e";
                TitleUtils.sendActionBar(p, ChatColor.translateAlternateColorCodes('&',
                        "&c&lCOMBAT &8» " + color + String.format("%.1f", seconds) + "s"));
            }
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
        actionBarPauseUntil.remove(p.getUniqueId());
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
