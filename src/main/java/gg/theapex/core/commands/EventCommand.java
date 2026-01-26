package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.ArenaEvent;
import gg.theapex.core.events.GameEvent;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public class EventCommand implements CommandExecutor {

    private final ApexCore plugin;

    public EventCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            showHelp(sender);
            return true;
        }

        String action = args[0].toLowerCase();

        // FIXED: /event join - Available to ALL players (no admin permission)
        if (action.equals("join")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Only players can join events.");
                return true;
            }

            GameEvent current = plugin.getEventManager().getCurrentEvent();
            if (current == null) {
                sender.sendMessage(ChatColor.RED + "There is no active event to join.");
                return true;
            }

            if (current instanceof ArenaEvent) {
                ((ArenaEvent) current).join((Player) sender);
            } else {
                sender.sendMessage(ChatColor.RED + "Current event is not joinable.");
            }
            return true;
        }

        // Admin-only commands start here
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        // /event list - Admin view of all registered events
        if (action.equals("list")) {
            sender.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "Registered Events:");
            for (Map.Entry<String, GameEvent> entry : plugin.getEventManager().events.entrySet()) {
                GameEvent event = entry.getValue();
                String status = event.isActive() ? ChatColor.GREEN + "[ACTIVE]" : ChatColor.GRAY + "[IDLE]";
                sender.sendMessage(ChatColor.WHITE + "  " + status + " " + ChatColor.YELLOW + entry.getKey());
            }
            return true;
        }

        // /event start <name>
        if (action.equals("start")) {
            if (args.length < 2) {
                sender.sendMessage(ChatColor.RED + "Usage: /event start <name>");
                return true;
            }
            String eventName = args[1];

            if (plugin.getEventManager().startEvent(eventName)) {
                sender.sendMessage(ChatColor.GREEN + "Success! Event '" + eventName + "' has started.");
            } else {
                sender.sendMessage(ChatColor.RED + "Failed. Event name incorrect or another event running.");
            }
            return true;
        }

        // /event stop
        if (action.equals("stop")) {
            plugin.getEventManager().stopEvent();
            sender.sendMessage(ChatColor.YELLOW + "Current event stopped.");
            return true;
        }

        showHelp(sender);
        return true;
    }

    private void showHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "Event Commands:");
        sender.sendMessage(ChatColor.GRAY + "▸ /event join" + (sender.hasPermission("apex.admin") ? " | /event list | /event start <name> | /event stop" : ""));
    }
}
