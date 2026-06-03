package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.RollbackManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

public class DeathRollbackListener implements Listener {

    private final ApexCore plugin;

    public DeathRollbackListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        RollbackManager rm = plugin.getRollbackManager();

        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) return;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isSpectating(p)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p)) return;

        if (rm.isGlobalPreventDrops()) {
            e.getDrops().clear();
        }

        String reason = "Environment";
        EntityDamageEvent lastDamage = p.getLastDamageCause();
        if (lastDamage != null) {
            reason = lastDamage.getCause().name();
        }

        boolean dropped = !e.getKeepInventory() && !rm.isGlobalPreventDrops();

        rm.createDeathBackup(p, reason, dropped);
    }
}