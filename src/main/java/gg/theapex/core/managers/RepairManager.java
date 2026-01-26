package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class RepairManager {

    private final ApexCore plugin;
    private final Map<UUID, RepairData> usageMap = new HashMap<>();

    // Permissions
    private static final String PERM_APEX = "apex.rank.apex";
    private static final String PERM_SERPENT = "apex.rank.serpent";
    private static final String PERM_VANGUARD = "apex.rank.vanguard";

    public RepairManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Attempts to repair the item in the player's hand.
     * Handles validation, costs, and daily limits.
     */
    public void fixHand(Player p) {
        ItemStack item = p.getItemInHand();

        // 1. Validation
        if (item == null || item.getType() == Material.AIR) {
            msg(p, "&cYou are not holding an item.");
            return;
        }
        if (!isRepairable(item)) {
            msg(p, "&cThis item cannot be repaired.");
            return;
        }
        if (item.getDurability() == 0) {
            msg(p, "&cThis item is already fully repaired.");
            return;
        }

        // 2. Data & Limits
        RepairData data = getData(p.getUniqueId());
        checkReset(data); // Check if day has rolled over

        int limit = getMaxFreeRepairs(p);
        int cost = getRepairCost(p);
        boolean isFree = data.used < limit;

        // 3. Payment Logic
        if (!isFree) {
            if (!plugin.getEconomyManager().has(p, cost)) {
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                msg(p, "&cYou have used your free daily repairs.");
                msg(p, "&cRepair Cost: &e$" + cost + " &7(Insufficient Funds)");
                return;
            }
            plugin.getEconomyManager().withdraw(p, cost);
        } else {
            data.used++; // Only increment usage if it was a free repair
        }

        // 4. Execution
        item.setDurability((short) 0);
        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.2f);

        // 5. Premium Feedback
        if (isFree) {
            msg(p, "&e&lREPAIR &8» &7Item repaired for &a&lFREE&7. (&f" + (limit - data.used) + "&7/&f" + limit + " &7left today)");
        } else {
            msg(p, "&e&lREPAIR &8» &7Item repaired for &c$" + cost + "&7.");
        }
    }

    // --- Data Access for Command ---

    public int getRepairCost(Player p) {
        if (p.hasPermission(PERM_APEX)) return 350;
        if (p.hasPermission(PERM_SERPENT)) return 400;
        if (p.hasPermission(PERM_VANGUARD)) return 450;
        return 500; // Default
    }

    public int getMaxFreeRepairs(Player p) {
        if (p.hasPermission(PERM_APEX)) return 9;
        if (p.hasPermission(PERM_SERPENT)) return 6;
        if (p.hasPermission(PERM_VANGUARD)) return 3;
        return 0; // Default
    }

    public int getUsedFreeRepairs(Player p) {
        RepairData data = getData(p.getUniqueId());
        checkReset(data);
        return data.used;
    }

    // --- Internals ---

    private void checkReset(RepairData data) {
        if (System.currentTimeMillis() > data.resetTime) {
            data.used = 0;
            // Reset timer triggers on next interaction, setting a new 24h window
            data.resetTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(24);
        }
    }

    private RepairData getData(UUID uuid) {
        return usageMap.computeIfAbsent(uuid, k -> new RepairData());
    }

    private boolean isRepairable(ItemStack item) {
        Material type = item.getType();
        return type.getMaxDurability() > 0 && !type.isBlock();
    }

    private void msg(Player p, String msg) {
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    // Simple Data Class (Consider persisting this to Flatfile/MySQL on disable)
    private static class RepairData {
        int used = 0;
        long resetTime = 0;
    }
}
