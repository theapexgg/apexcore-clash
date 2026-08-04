package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /apexcore seasonreset       — show what will happen (requires confirm)
 * /apexcore seasonreset confirm — wipe ApexCore Mongo + local state (Map / season reset)
 */
public class SeasonResetCommand implements CommandExecutor, TabCompleter {

    private static final String PERM = "apex.admin";

    private final ApexCore plugin;

    public SeasonResetCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 1 || !"seasonreset".equalsIgnoreCase(args[0])) {
            sendUsage(sender);
            return true;
        }

        if (args.length < 2 || !"confirm".equalsIgnoreCase(args[1])) {
            if (plugin.getSeasonResetManager() != null) {
                plugin.getSeasonResetManager().preview(sender);
            }
            return true;
        }

        if (plugin.getSeasonResetManager() != null) {
            plugin.getSeasonResetManager().execute(sender);
        } else {
            sender.sendMessage(ChatUtil.color("&cSeason reset manager is unavailable."));
        }
        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset &8— &7Preview map/season wipe"));
        sender.sendMessage(ChatUtil.color("&e/apexcore seasonreset confirm &8— &cExecute wipe"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) return Collections.emptyList();

        List<String> out = new ArrayList<String>();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            if ("seasonreset".startsWith(p)) out.add("seasonreset");
            return out;
        }
        if (args.length == 2 && "seasonreset".equalsIgnoreCase(args[0])) {
            String p = args[1].toLowerCase(Locale.ROOT);
            if ("confirm".startsWith(p)) out.add("confirm");
            return out;
        }
        return Collections.emptyList();
    }
}
