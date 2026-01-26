package gg.theapex.core.listeners;

import gg.theapex.core.managers.HeadMerchantManager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;

public class MerchantListener implements Listener {

    private final HeadMerchantManager merchantManager;

    public MerchantListener(HeadMerchantManager merchantManager) {
        this.merchantManager = merchantManager;
    }

    @EventHandler
    public void onMerchantClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Villager)) return;

        // Check if this specific villager is our merchant
        if (merchantManager.isHeadMerchant(event.getRightClicked())) {
            event.setCancelled(true); // Stop the trade GUI

            Player player = event.getPlayer();
            merchantManager.sellHeads(player);
        }
    }
}
