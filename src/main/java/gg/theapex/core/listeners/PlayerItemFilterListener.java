package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.FilterManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.ItemStack;

public class PlayerItemFilterListener implements Listener {

    private static final int BLOCKED_PICKUP_DELAY = 20;

    private final ApexCore plugin;

    public PlayerItemFilterListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent event) {
        Player player = event.getPlayer();
        if (event.getItem() == null) return;

        ItemStack stack = event.getItem().getItemStack();
        if (stack == null) return;

        if (isSandboxed(player)) return;

        FilterManager filter = plugin.getFilterManager();
        if (filter == null) return;

        if (filter.shouldBlockPickup(player, stack)) {
            event.setCancelled(true);
            event.getItem().setPickupDelay(BLOCKED_PICKUP_DELAY);
        }
    }

    private boolean isSandboxed(Player player) {
        EventManager em = plugin.getEventManager();
        if (em != null && em.isPlayerInEvent(player)) return true;

        DuelManager dm = plugin.getDuelManager();
        if (dm != null && dm.isInDuel(player)) return true;

        if (plugin.getPlayerDataManager() != null) {
            gg.theapex.core.data.PlayerData data = plugin.getPlayerDataManager().getData(player);
            if (data != null && data.isJailed()) return true;
        }
        return false;
    }
}
