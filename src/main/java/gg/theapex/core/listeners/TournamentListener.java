package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager; // FIXED IMPORT
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentTeam; // FIXED IMPORT
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class TournamentListener implements Listener {

    private final ApexCore plugin;

    public TournamentListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();

        if (tm.isFighting(p)) {
            String cmd = event.getMessage().split(" ")[0].toLowerCase();
            if (tm.isCommandBlocked(cmd)) {
                event.setCancelled(true);
                p.sendMessage("§c§lTOURNAMENT §8» §7You cannot use §f" + cmd + " §7while in a match!");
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

            // Use getMatch() instead of getCurrentMatch()
            TournamentMatch match = tm.getMatch(p);
            if (match != null) {
                TournamentTeam loserTeam = match.getTeam(p);
                TournamentTeam winnerTeam = match.getOpponent(p);

                p.spigot().respawn();
                tm.handleWin(winnerTeam, loserTeam);
            }
        }
    }


    @EventHandler
    public void onSpectatorInteract(PlayerInteractEvent event) {
        if (plugin.getTournamentManager().isSpectator(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    // Cleanup spectators on quit
    @EventHandler
    public void onSpecQuit(PlayerQuitEvent event) {
        plugin.getTournamentManager().removeSpectator(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        TournamentManager tm = plugin.getTournamentManager();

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
