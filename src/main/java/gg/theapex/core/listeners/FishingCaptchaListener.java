package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FishingManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class FishingCaptchaListener implements Listener {

    private final ApexCore plugin;
    private final FishingManager fishingManager;

    public FishingCaptchaListener(ApexCore plugin) {
        this.plugin = plugin;
        this.fishingManager = plugin.getFishingManager();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();

        // 1. Quick check (Read-only on concurrent map is generally safe for check)
        if (!fishingManager.isCaptchaActive(player)) {
            return;
        }

        // 2. Consume the event immediately to prevent chat leak
        event.setCancelled(true);
        String message = event.getMessage();

        // 3. Move logic to Main Thread to safely modify maps/tasks
        Bukkit.getScheduler().runTask(plugin, () -> {
            // Re-verify strictly on main thread in case of race condition
            if (!fishingManager.isCaptchaActive(player)) return;

            // Process the answer
            fishingManager.checkCaptchaAnswer(player, message);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Cleanup memory on quit
        fishingManager.resetStreak(event.getPlayer());
    }
}
