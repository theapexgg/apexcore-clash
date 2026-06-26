package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

public class ClearLagCommand implements CommandExecutor, Listener {

    private final ApexCore plugin;
    private BukkitTask task;

    public ClearLagCommand(ApexCore plugin) {
        this.plugin = plugin;
        startTask();
    }

    private void startTask() {
        if (task != null) task.cancel();
        if (!plugin.getConfig().getBoolean("clearlag.enabled", true)) return;
        long interval = Math.max(30, plugin.getConfig().getInt("clearlag.interval-seconds", 300)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> runClear(null, false), interval, interval);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("apex.admin.clearlag") && !sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("now")) {
            int removed = runClear(sender, true);
            sender.sendMessage(ChatUtil.color("&6&lClearLag &8» &aRemoved &f" + removed + " &aentities/items."));
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            startTask();
            sender.sendMessage(ChatUtil.color("&6&lClearLag &8» &aReloaded."));
            return true;
        }
        sender.sendMessage(ChatUtil.color("&cUsage: /clearlag [now|reload]"));
        return true;
    }

    private int runClear(CommandSender sender, boolean manual) {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!shouldClear(entity)) continue;
                entity.remove();
                removed++;
            }
        }
        if (!manual && removed > 0 && plugin.getConfig().getBoolean("clearlag.broadcast", true)) {
            Bukkit.broadcastMessage(ChatUtil.color("&6&lClearLag &8» &7Removed &f" + removed + " &7dropped entities/items."));
        }
        return removed;
    }

    private boolean shouldClear(Entity entity) {
        if (entity == null || entity.isDead()) return false;
        if (entity instanceof Item) {
            if (!plugin.getConfig().getBoolean("clearlag.remove-dropped-items", true)) return false;
            ItemStack stack = ((Item) entity).getItemStack();
            if (isProtectedItem(stack)) return false;
            return true;
        }
        if (entity instanceof Arrow && plugin.getConfig().getBoolean("clearlag.remove-projectiles", true)) return true;
        if (entity instanceof ExperienceOrb && plugin.getConfig().getBoolean("clearlag.remove-xp-orbs", true)) return true;
        if (plugin.getConfig().getBoolean("clearlag.remove-hostile-mobs", false)) {
            EntityType type = entity.getType();
            return type == EntityType.ZOMBIE || type == EntityType.SKELETON || type == EntityType.CREEPER
                    || type == EntityType.SPIDER || type == EntityType.ENDERMAN || type == EntityType.SILVERFISH;
        }
        return false;
    }

    private boolean isProtectedItem(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        if (!plugin.getConfig().getBoolean("clearlag.protect-named-items", true)) return false;
        if (!stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta.hasDisplayName() || (meta.hasLore() && !meta.getLore().isEmpty());
    }
}
