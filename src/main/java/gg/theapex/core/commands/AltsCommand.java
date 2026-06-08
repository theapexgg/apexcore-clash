package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AltsGUI;
import gg.theapex.core.managers.AltManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class AltsCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final AltsGUI altsGUI;

    public AltsCommand(ApexCore plugin, AltsGUI altsGUI) {
        this.plugin = plugin;
        this.altsGUI = altsGUI;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Console cannot use /alts — use in-game staff tools.");
            return true;
        }
        Player staff = (Player) sender;
        if (!staff.hasPermission("apex.staff")) {
            staff.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            staff.sendMessage(ChatUtil.color("&cUsage: /alts <player>"));
            return true;
        }

        String targetName = args[0];
        staff.sendMessage(ChatUtil.color("&7Looking up IP history for &f" + targetName + "&7..."));

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            String resolved = target.getName() != null ? target.getName() : targetName;
            AltManager.AltReport report = plugin.getAltManager().lookup(target.getUniqueId(), resolved);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!staff.isOnline()) return;
                altsGUI.open(staff, report, AltsGUI.ViewMode.IPS, 1);
            });
        });
        return true;
    }
}
