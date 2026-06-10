package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.tournament.TournamentTeam;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TournamentListener implements Listener {

    private final ApexCore plugin;
    /** Keep auto-respawn for tournament flow, but long enough for the vanilla death-fall pose. */
    private static final long TOURNAMENT_FORCE_RESPAWN_DELAY_TICKS = 20L;

    private static final class PendingTournamentDeath {
        final TournamentTeam winnerTeam;
        final TournamentTeam loserTeam;
        final TournamentMatch match;

        PendingTournamentDeath(TournamentTeam winnerTeam, TournamentTeam loserTeam, TournamentMatch match) {
            this.winnerTeam = winnerTeam;
            this.loserTeam = loserTeam;
            this.match = match;
        }
    }

    private final Map<UUID, PendingTournamentDeath> pendingDeaths = new ConcurrentHashMap<>();

    public TournamentListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void clearPendingDeath(UUID uuid) {
        pendingDeaths.remove(uuid);
    }

    public void clearAllPendingDeaths() {
        pendingDeaths.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isFighting(p)) return;

        String cmd = event.getMessage().split(" ")[0].toLowerCase();
        if (cmd.contains(":")) {
            cmd = "/" + cmd.split(":")[1];
        }
        if (tm.isCommandBlocked(cmd)) {
            event.setCancelled(true);
            TournamentMessages.send(p, "&cThat command is blocked during a match.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!(event.getDamager() instanceof Player)) return;

        Player victim = (Player) event.getEntity();
        Player attacker = (Player) event.getDamager();
        TournamentManager tm = plugin.getTournamentManager();
        if (!tm.isFighting(victim) || !tm.isFighting(attacker)) return;

        TournamentMatch match = tm.getMatch(victim);
        if (match == null || match != tm.getMatch(attacker)) return;

        TournamentTeam victimTeam = match.getTeam(victim);
        TournamentTeam attackerTeam = match.getTeam(attacker);
        if (victimTeam != null && victimTeam.equals(attackerTeam)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        TournamentManager tm = plugin.getTournamentManager();

        if (!tm.isFighting(p)) return;

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setDeathMessage(null);
        p.setFireTicks(0);

        TournamentMatch match = tm.getMatch(p);
        if (match == null) return;

        TournamentTeam loserTeam = match.getTeam(p);
        TournamentTeam winnerTeam = match.getOpponent(p);
        if (loserTeam == null || winnerTeam == null) return;

        pendingDeaths.put(p.getUniqueId(), new PendingTournamentDeath(winnerTeam, loserTeam, match));

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline() && p.isDead()) {
                    p.spigot().respawn();
                }
            }
        }.runTaskLater(plugin, TOURNAMENT_FORCE_RESPAWN_DELAY_TICKS);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        PendingTournamentDeath pending = pendingDeaths.remove(p.getUniqueId());
        if (pending == null) {
            p.setFireTicks(0);
            return;
        }

        Location deathLoc = p.getLocation();
        if (deathLoc.getWorld() != null) {
            event.setRespawnLocation(deathLoc);
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!p.isOnline()) return;
                p.setFireTicks(0);
                p.setGameMode(GameMode.SPECTATOR);
                p.setHealth(p.getMaxHealth());

                TournamentManager tm = plugin.getTournamentManager();
                if (!tm.getActiveMatches().containsValue(pending.match)) return;

                tm.onPlayerEliminatedInMatch(p, pending.match);
            }
        }.runTaskLater(plugin, 1L);
    }

    @EventHandler
    public void onItemDrop(PlayerDropItemEvent event) {
        if (plugin.getTournamentManager().isFighting(event.getPlayer())) {
            event.setCancelled(true);
            TournamentMessages.send(event.getPlayer(), "&cYou cannot drop items during a match.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getTournamentManager().isFighting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (plugin.getTournamentManager().isFighting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPhysicalInteract(PlayerInteractEvent event) {
        if (plugin.getTournamentManager().isSpectator(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        if (event.getAction() == Action.PHYSICAL
                && plugin.getTournamentManager().isFighting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handleDisconnect(event.getPlayer());
    }

    @EventHandler
    public void onKick(PlayerKickEvent event) {
        handleDisconnect(event.getPlayer());
    }

    private void handleDisconnect(Player p) {
        pendingDeaths.remove(p.getUniqueId());
        plugin.getTournamentManager().onPlayerQuit(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.getTournamentManager().onPlayerJoin(event.getPlayer());
    }
}
