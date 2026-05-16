package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AdminInventoryListener implements Listener {

    private final ApexCore plugin;
    // Viewer -> Target UUID
    private final Map<UUID, UUID> offlineInvEditors = new HashMap<>();
    // Viewer -> Target UUID (EnderChest)
    private final Map<UUID, UUID> offlineEnderEditors = new HashMap<>();

    public AdminInventoryListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openOfflineInventory(Player admin, UUID targetId, String targetName) {
        PlayerData data = plugin.getPlayerDataManager().getData(targetId);
        if (data == null) {
            admin.sendMessage(ChatColor.RED + "Could not load data for " + targetName);
            return;
        }

        // Create dummy inventory
        Inventory inv = Bukkit.createInventory(null, 45, ChatColor.RED + "Offline Inv: " + targetName);

        // Restore items from Base64
        if (data.getInventoryData() != null) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data.getInventoryData());
            // Standard inventory is 36 slots + 4 armor. We map Armor to last row for visibility
            // 0-35 = Main, 36-39 = Armor
            for (int i = 0; i < Math.min(items.length, 36); i++) {
                if (items[i] != null) inv.setItem(i, items[i]);
            }
        }

        if (data.getArmorData() != null) {
            ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(data.getArmorData());
            // Armor: Boots, Leg, Chest, Helm (0-3)
            // Map to slots 36, 37, 38, 39
            for (int i = 0; i < armor.length; i++) {
                if (armor[i] != null) inv.setItem(36 + i, armor[i]);
            }
        }

        offlineInvEditors.put(admin.getUniqueId(), targetId);
        admin.openInventory(inv);
        admin.sendMessage(ChatColor.YELLOW + "Editing offline inventory. Close to save.");
        admin.sendMessage(ChatColor.GRAY + "Slots 36-39 are Armor (Boots -> Helm)");
    }

    public void openOfflineEnderChest(Player admin, UUID targetId, String targetName, int size) {
        PlayerData data = plugin.getPlayerDataManager().getData(targetId);
        if (data == null) {
            admin.sendMessage(ChatColor.RED + "Could not load data.");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, size, ChatColor.LIGHT_PURPLE + "Offline EC: " + targetName);

        if (data.getEnderChestData() != null) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data.getEnderChestData());
            ItemStack[] resized = new ItemStack[size];
            System.arraycopy(items, 0, resized, 0, Math.min(items.length, size));
            inv.setContents(resized);
        }

        offlineEnderEditors.put(admin.getUniqueId(), targetId);
        admin.openInventory(inv);
        admin.sendMessage(ChatColor.YELLOW + "Editing offline Ender Chest. Close to save.");
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Player admin = (Player) e.getPlayer();
        UUID adminId = admin.getUniqueId();

        // 1. Handle Offline Inventory Save
        if (offlineInvEditors.containsKey(adminId)) {
            UUID targetId = offlineInvEditors.remove(adminId);
            PlayerData data = plugin.getPlayerDataManager().getData(targetId);

            if (data != null) {
                Inventory inv = e.getInventory();

                // Extract Main Inventory (0-35)
                ItemStack[] mainContents = new ItemStack[36];
                for (int i = 0; i < 36; i++) mainContents[i] = inv.getItem(i);

                // Extract Armor (36-39)
                ItemStack[] armorContents = new ItemStack[4];
                for (int i = 0; i < 4; i++) armorContents[i] = inv.getItem(36 + i);

                data.setInventoryData(BukkitSerialization.toBase64(mainContents));
                data.setArmorData(BukkitSerialization.toBase64(armorContents));

                plugin.getPlayerDataManager().saveDataDirectly(data);
                admin.sendMessage(ChatColor.GREEN + "Offline inventory saved.");
            }
        }

        // 2. Handle Offline EnderChest Save
        if (offlineEnderEditors.containsKey(adminId)) {
            UUID targetId = offlineEnderEditors.remove(adminId);
            PlayerData data = plugin.getPlayerDataManager().getData(targetId);

            if (data != null) {
                data.setEnderChestData(BukkitSerialization.toBase64(e.getInventory().getContents()));
                plugin.getPlayerDataManager().saveDataDirectly(data);
                admin.sendMessage(ChatColor.GREEN + "Offline Ender Chest saved.");
            }
        }
    }
}