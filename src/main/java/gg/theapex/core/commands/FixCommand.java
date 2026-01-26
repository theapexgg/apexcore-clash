package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.RepairManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class FixCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final Map<UUID, Long> confirmations = new HashMap<>();
    private static final long CONFIRM_WINDOW = 15000L; // Reduced to 15s for snappy feel

    public FixCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player p = (Player) sender;
        UUID uuid = p.getUniqueId();

        // BLOCK FIX ALL
        if (args.length > 0 && (args[0].equalsIgnoreCase("all") || args[0].equalsIgnoreCase("*"))) {
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            p.sendMessage(ChatColor.RED + "You cannot repair all items.");
            p.sendMessage(ChatColor.GRAY + "Please use /fix while holding an item.");
            return true;
        }

        ItemStack item = p.getItemInHand();
        if (item == null || item.getType() == Material.AIR) {
            p.sendMessage(ChatColor.RED + "You are not holding an item.");
            return true;
        }

        // Confirmation Logic
        long now = System.currentTimeMillis();
        Long timestamp = confirmations.get(uuid);

        // If no confirmation active or expired
        if (timestamp == null || (now - timestamp > CONFIRM_WINDOW)) {
            RepairManager manager = plugin.getRepairManager();
            int limit = manager.getMaxFreeRepairs(p);
            int used = manager.getUsedFreeRepairs(p);
            int cost = manager.getRepairCost(p);
            int remaining = Math.max(0, limit - used);

            // Dynamic Confirmation Message
            p.sendMessage("");
            p.sendMessage(ChatColor.YELLOW + "  Confirm Repair?");

            if (remaining > 0) {
                p.sendMessage(ChatColor.GRAY + "  Cost: " + ChatColor.GREEN + "FREE " + ChatColor.GRAY + "(" + ChatColor.WHITE + remaining + ChatColor.GRAY + " remaining)");
            } else {
                p.sendMessage(ChatColor.GRAY + "  Cost: " + ChatColor.RED + "$" + cost + ChatColor.GRAY + " (Daily limit reached)");
            }

            p.sendMessage(ChatColor.GRAY + "  Type " + ChatColor.GOLD + "/fix" + ChatColor.GRAY + " again to confirm.");
            p.sendMessage("");

            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.5f);
            confirmations.put(uuid, now);
            return true;
        }

        // Confirmed execution
        confirmations.remove(uuid);
        plugin.getRepairManager().fixHand(p);
        return true;
    }
}
