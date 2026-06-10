package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.RollbackManager;
import gg.theapex.core.managers.EventManager;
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

        Player killer = p.getKiller();
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(p, killer)) return;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p)) return;

        EventManager em = plugin.getEventManager();
        boolean lmsDeath = em != null && em.isEventRunning() && em.isServerLmsEvent() && em.isPlayerInEvent(p);

        if (!lmsDeath && rm.isGlobalPreventDrops()) {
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