package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class VaultManager {
    private final ApexCore plugin;
    private final Map<UUID, Integer> openVaults = new HashMap<>();

    // Tracks if an admin is viewing another player's vault: AdminUUID -> TargetUUID
    private final Map<UUID, UUID> adminViewers = new HashMap<>();


    public VaultManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Determines how many vaults a player can access based on permission.
     * Default: 1 vault (ID 1)
     * Vanguard: 2 vaults
     * Serpent: 4 vaults
     * Apex: 6 vaults
     */
    public int getMaxVaults(Player player) {
        if (player.hasPermission("apexvaults.vaults.6")) return 6; // APEX
        if (player.hasPermission("apexvaults.vaults.4")) return 4; // Serpent
        if (player.hasPermission("apexvaults.vaults.2")) return 2; // Vanguard
        return 1; // Default
    }

    public boolean canAccessVault(Player player, int vaultId) {
        // Vault IDs are 1-based in commands usually, let's assume valid IDs are 1-6
        if (vaultId < 1) return false;

        if (openVaults.containsKey(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Close your current vault first!");
            return false;
        }

        int max = getMaxVaults(player);
        if (vaultId > max) {
            player.sendMessage(ChatColor.RED + "§cYou need a higher rank to access Vault #" + vaultId);
            player.sendMessage(ChatColor.GRAY + "Your limit: " + max + " vaults.");
            return false;
        }

        if (plugin.getCooldownManager().hasCooldown(player, "vault_" + vaultId)) {
            long remaining = plugin.getCooldownManager().getCooldownRemaining(player, "vault_" + vaultId);
            player.sendMessage(ChatColor.RED + "Vault is cooling down: " + remaining + "s");
            return false;
        }
        return true;
    }

    public Inventory loadVault(Player player, int vaultId) {
        UUID uuid = player.getUniqueId();
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);

        if (data == null) {
            plugin.getPlayerDataManager().loadPlayer(player);
            data = plugin.getPlayerDataManager().getData(uuid);
        }

        // Check size based on rank + vault ID
        int size = getVaultSize(player, vaultId);

        if (data == null) {
            return Bukkit.createInventory(null, size, ChatColor.GOLD + "Vault #" + vaultId);
        }

        String serialized = data.getVaultContents(vaultId);
        String storedHash = data.getVaultHash(vaultId);

        Inventory inv = Bukkit.createInventory(null, size, ChatColor.GOLD + "Vault #" + vaultId);

        if (serialized != null && storedHash != null) {
            try {
                ItemStack[] contents = deserializeInventory(serialized);

                // Handle Resizing (Upgrade or Downgrade)
                if (contents.length != size) {
                    ItemStack[] resized = new ItemStack[size];
                    // Copy fits items
                    System.arraycopy(contents, 0, resized, 0, Math.min(contents.length, size));

                    // If Downgrading (Contents > Size), return overflow items
                    if (contents.length > size) {
                        for (int i = size; i < contents.length; i++) {
                            if (contents[i] != null) player.getInventory().addItem(contents[i]);
                        }
                    }
                    contents = resized;
                }

                inv.setContents(contents);

                String currentHash = hashInventory(contents);
                if (!currentHash.equals(storedHash)) {
                    plugin.getLogger().warning("§cVault hash mismatch for " + player.getName() + " vault " + vaultId);
                    // Allowing load to prevent data loss, but logging warning
                }
            } catch (Exception e) {
                plugin.getLogger().warning("§cFailed to load vault for " + player.getName() + ": " + e.getMessage());
            }
        }
        return inv;
    }

    public void openVault(Player player, int vaultId) {
        if (!canAccessVault(player, vaultId)) return;

        // Standard open (self)
        loadAndOpen(player, player.getUniqueId(), vaultId, false);
    }

    public void openOtherVault(Player admin, OfflinePlayer target, int vaultId) {
        if (!admin.hasPermission("apex.admin.vault")) {
            admin.sendMessage(ChatColor.RED + "No permission to view other vaults.");
            return;
        }

        admin.sendMessage(ChatColor.YELLOW + "Opening Vault #" + vaultId + " of " + target.getName() + "...");
        LogUtil.logAdminAction(admin.getName(), "InvSee Vault #" + vaultId, target.getName());

        loadAndOpen(admin, target.getUniqueId(), vaultId, true);
    }

    private void loadAndOpen(Player viewer, UUID targetId, int vaultId, boolean isAdminView) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            // Pass targetId to loadVault, not viewer
            Inventory vaultInv = loadVault(targetId, vaultId, viewer.getName());

            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.openInventory(vaultInv);
                openVaults.put(viewer.getUniqueId(), vaultId); // Track that viewer has A vault open
                if (isAdminView) {
                    adminViewers.put(viewer.getUniqueId(), targetId);
                }
            });
        });
    }

    // Refactored to use UUID directly for offline support
    public Inventory loadVault(UUID ownerId, int vaultId, String ownerName) {
        PlayerData data = plugin.getPlayerDataManager().getData(ownerId);
        // Note: PlayerDataManager.getData(UUID) handles loading from disk if offline

        // Use fixed size 54 for consistency or logic from before
        // Since we don't have the Player object for offline targets easily to check perms,
        // we default to 54 for safety or 27 if you want strictness.
        // For admin view, showing full 54 is safer to see all items.
        int size = 54;

        if (data == null) {
            return Bukkit.createInventory(null, size, ChatColor.GOLD + "Vault #" + vaultId);
        }

        String serialized = data.getVaultContents(vaultId);
        String storedHash = data.getVaultHash(vaultId);

        // Modified Title to help VaultListener identify it's a vault
        Inventory inv = Bukkit.createInventory(null, size, ChatColor.GOLD + "Vault #" + vaultId);

        if (serialized != null && storedHash != null) {
            try {
                ItemStack[] contents = deserializeInventory(serialized);
                // Resize logic (simplified for offline)
                if (contents.length > size) {
                    // Warning: items might be hidden if size < contents
                    // Ideally we just set contents that fit
                    ItemStack[] fit = new ItemStack[size];
                    System.arraycopy(contents, 0, fit, 0, size);
                    contents = fit;
                }
                inv.setContents(contents);
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to load vault " + vaultId + " for " + ownerId);
            }
        }
        return inv;
    }

    // Updated saveVault to handle Admin View (Target UUID)
    public void saveVault(Player viewer, int vaultId, Inventory inv) {
        UUID viewerId = viewer.getUniqueId();
        UUID targetId = viewerId; // Default to self

        boolean isAdmin = false;
        if (adminViewers.containsKey(viewerId)) {
            targetId = adminViewers.remove(viewerId); // Get target and clear admin status
            isAdmin = true;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(targetId);
        if (data == null) return; // Should not happen

        ItemStack[] contents = inv.getContents();
        String contentsHash = hashInventory(contents);

        if (countItems(contents) > inv.getSize() * 64) {
            plugin.getLogger().warning("§cVault item count exploit detected: " + viewer.getName());
            return;
        }

        data.setVaultContents(vaultId, serializeInventory(contents));
        data.setVaultHash(vaultId, contentsHash);

        // Only update 'Last Access' if it's the owner
        if (!isAdmin) {
            data.setVaultLastAccess(vaultId, System.currentTimeMillis());
        }

        plugin.getPlayerDataManager().saveDataDirectly(data);
        openVaults.remove(viewerId);

        // Logs
        String targetName = Bukkit.getOfflinePlayer(targetId).getName();
        LogUtil.logVault(targetName, vaultId, "Saved (Modified by " + viewer.getName() + ")");

        // Apply cooldowns only to owner if they opened it
        if (!isAdmin) {
            plugin.getCooldownManager().applyCooldown(viewer, "vault_" + vaultId, getCooldownSeconds(viewer));
        }
    }
    // --- HELPER LOGIC ---

    /**
     * Determines vault size based on Rank and Vault ID.
     *
     * Default Rank:
     * - Vault 1: 27 Slots (3 Rows)
     *
     * Vanguard, Serpent, Apex:
     * - Vault 1: 54 Slots (6 Rows) [Upgraded]
     * - Vault 2-6: 54 Slots (6 Rows)
     */
    private int getVaultSize(Player player, int vaultId) {
        // Vaults 2+ are always large for those who can access them
        if (vaultId > 1) return 54;

        // Vault 1 logic:
        // If they have access to > 1 vault (Vanguard/Serpent/Apex), they get the upgrade
        if (getMaxVaults(player) > 1) {
            return 54; // 6 Rows
        }

        // Default Rank
        return 27; // 3 Rows
    }

    private int getCooldownSeconds(Player p) {
        // Higher rank = lower cooldown
        if (p.hasPermission("apexvaults.cooldown.bypass")) return 0;
        if (p.hasPermission("apexvaults.vaults.6")) return 0; // Apex
        if (p.hasPermission("apexvaults.vaults.4")) return 1; // Serpent
        if (p.hasPermission("apexvaults.vaults.2")) return 3; // Vanguard
        return 5; // Default
    }

    // --- SERIALIZATION (Unchanged) ---
    private String serializeInventory(ItemStack[] contents) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos);
            oos.writeInt(contents.length);
            for (ItemStack item : contents) {
                oos.writeObject(item);
            }
            oos.close();
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private ItemStack[] deserializeInventory(String data) {
        try {
            byte[] bytes = Base64.getDecoder().decode(data);
            ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
            BukkitObjectInputStream ois = new BukkitObjectInputStream(bais);
            int size = ois.readInt();
            ItemStack[] contents = new ItemStack[size];
            for (int i = 0; i < size; i++) {
                contents[i] = (ItemStack) ois.readObject();
            }
            ois.close();
            return contents;
        } catch (Exception e) {
            e.printStackTrace();
            return new ItemStack[0];
        }
    }

    private String hashInventory(ItemStack[] contents) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            for (ItemStack item : contents) {
                if (item != null) {
                    md.update(item.getType().toString().getBytes());
                    md.update(Integer.toString(item.getAmount()).getBytes());
                }
            }
            return String.format("%032x", new BigInteger(1, md.digest()));
        } catch (Exception e) {
            return "";
        }
    }

    private int countItems(ItemStack[] contents) {
        int count = 0;
        for (ItemStack item : contents) if (item != null) count += item.getAmount();
        return count;
    }

    public void forceCloseVault(Player player) {
        openVaults.remove(player.getUniqueId());
    }
}
