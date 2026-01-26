package gg.theapex.core.managers;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class InventoryManager {
    private final Map<UUID, ItemStack[]> armorContents = new HashMap<>();
    private final Map<UUID, ItemStack[]> inventoryContents = new HashMap<>();

    public void saveInventory(Player p) {
        armorContents.put(p.getUniqueId(), p.getInventory().getArmorContents());
        inventoryContents.put(p.getUniqueId(), p.getInventory().getContents());
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
    }

    public void restoreInventory(Player p) {
        UUID uuid = p.getUniqueId();
        if (inventoryContents.containsKey(uuid)) {
            p.getInventory().setContents(inventoryContents.get(uuid));
            p.getInventory().setArmorContents(armorContents.get(uuid));

            // Clean up memory
            inventoryContents.remove(uuid);
            armorContents.remove(uuid);
        }
    }
}
