package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentTeam;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public class TournamentListener implements Listener {

    private final ApexCore plugin;

    public TournamentListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();

        if (tm.isFighting(p)) {
            String cmd = event.getMessage().split(" ")[0].toLowerCase();

            if (cmd.contains(":")) {
                cmd = "/" + cmd.split(":")[1];
            }

            if (tm.isCommandBlocked(cmd)) {
                event.setCancelled(true);
                p.sendMessage("§c§lTOURNAMENT §8» §7You cannot use this command while in a match!");
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        TournamentManager tm = plugin.getTournamentManager();

        if (tm.isFighting(p)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            event.setDeathMessage(null);
            p.setFireTicks(0);

            TournamentMatch match = tm.getMatch(p);
            if (match != null) {
                TournamentTeam loserTeam = match.getTeam(p);
                TournamentTeam winnerTeam = match.getOpponent(p);
                Location deathLoc = p.getLocation();

                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline()) {
                        p.spigot().respawn();
                        p.teleport(deathLoc);
                        p.setGameMode(GameMode.SPECTATOR);
                        p.setHealth(p.getMaxHealth());
                        p.setFireTicks(0);

                        tm.handleWin(winnerTeam, loserTeam);
                    }
                }, 1L);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        event.getPlayer().setFireTicks(0);
    }

    @EventHandler
    public void onItemDrop(PlayerDropItemEvent event) {
        if (plugin.getTournamentManager().isFighting(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§c§lTOURNAMENT §8» §7You cannot drop items during a match.");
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

        if (event.getAction() == Action.PHYSICAL) {
            if (plugin.getTournamentManager().isFighting(event.getPlayer())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();

        tm.removeSpectator(p);
        tm.clearInvites(p);

        if (!tm.isFighting(p)) return;

        TournamentMatch match = tm.getMatch(p);
        if (match == null) return;

        TournamentTeam loserTeam = match.getTeam(p);
        TournamentTeam winnerTeam = match.getOpponent(p);

        if (loserTeam != null && winnerTeam != null) {
            tm.handleWin(winnerTeam, loserTeam);
        }
    }
}
