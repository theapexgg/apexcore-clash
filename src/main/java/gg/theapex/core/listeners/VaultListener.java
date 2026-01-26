package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.VaultManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class VaultListener implements Listener {
    private final ApexCore plugin;
    private final VaultManager vaultManager;

    public VaultListener(ApexCore plugin) {
        this.plugin = plugin;
        this.vaultManager = plugin.getVaultManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();

        String title = event.getView().getTitle();
        if (title == null || !title.startsWith(ChatColor.GOLD + "Vault #")) return;

        try {
            // "Vault #1", "Vault #2" -> split by '#' -> "1", "2"
            String[] parts = title.split("#");
            if (parts.length < 2) return;

            int vaultId = Integer.parseInt(parts[1].trim());
            vaultManager.saveVault(player, vaultId, event.getInventory());
        } catch (NumberFormatException ignored) {
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        vaultManager.forceCloseVault(player);
        // Clean up any cooldowns if necessary, though cooldowns usually persist
    }
}
