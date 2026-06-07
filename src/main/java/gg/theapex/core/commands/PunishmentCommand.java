package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.gui.HistoryGUI;
import gg.theapex.core.gui.PunishmentGUI;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Arrays;

public class PunishmentCommand implements CommandExecutor {

    private final ApexCore         plugin;
    private final PunishmentManager manager;
    private final HistoryGUI        historyGUI;
    private final PunishmentGUI     punishmentGUI;

    public PunishmentCommand(ApexCore plugin) {
        this.plugin        = plugin;
        this.manager       = plugin.getPunishmentManager();
        this.historyGUI    = new HistoryGUI(plugin);
        this.punishmentGUI = new PunishmentGUI(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();

        // ── /history <player> ──────────────────────────
        if (name.equals("history")) {
            if (!sender.hasPermission("apex.punish.history")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage("Console: use console commands."); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /history <player>")); return true;
            }
            Player p = (Player) sender;
            String targetName = args[0];
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        historyGUI.openMainMenu(p, target.getName(), target.getUniqueId(), false));
            });
            return true;
        }

        // ── /ban <player> [reason] ─────────────────────
        if (name.equals("ban")) {
            if (!sender.hasPermission("apex.punish.use")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /ban <player>")); return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage("Use GUI in-game."); return true;
            }
            punishmentGUI.openBanMenu((Player) sender, args[0]);
            return true;
        }

        // ── /mute <player> ─────────────────────────────
        if (name.equals("mute")) {
            if (!sender.hasPermission("apex.punish.use")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /mute <player>")); return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage("Use GUI in-game."); return true;
            }
            punishmentGUI.openMuteMenu((Player) sender, args[0]);
            return true;
        }

        // ── /kick <player> [reason] ────────────────────
        if (name.equals("kick")) {
            if (!sender.hasPermission("apex.punish.kick")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /kick <player> [reason]")); return true;
            }
            Player target = Bukkit.getPlayer(args[0]);
            if (target == null) {
                sender.sendMessage(ChatUtil.color("&cPlayer not online.")); return true;
            }
            String reason = args.length > 1
                    ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                    : "Kicked by staff";
            manager.issuePunishment(target.getName(), target.getUniqueId(),
                    sender, Punishment.Type.KICK, reason, 0L);
            return true;
        }

        // ── /warn <player> [reason] ────────────────────
        if (name.equals("warn")) {
            if (!sender.hasPermission("apex.punish.warn")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /warn <player> [reason]")); return true;
            }
            Player target = Bukkit.getPlayer(args[0]);
            if (target == null) {
                sender.sendMessage(ChatUtil.color("&cPlayer not online.")); return true;
            }
            String reason = args.length > 1
                    ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                    : "Warned by staff";
            manager.issuePunishment(target.getName(), target.getUniqueId(),
                    sender, Punishment.Type.WARN, reason, 0L);
            return true;
        }

        // ── /unban <player> [-f] ───────────────────────
        // -f flag = false ban, does NOT count toward ladder escalation
        if (name.equals("unban")) {
            if (!sender.hasPermission("apex.punish.revoke")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /unban <player> [-f]")); return true;
            }
            boolean falseBan = args.length >= 2 && args[1].equalsIgnoreCase("-f");
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        manager.revokePunishment(sender, args[0],
                                target.getUniqueId(), Punishment.Type.BAN, !falseBan));
            });
            if (args.length >= 2 && args[1].equalsIgnoreCase("-f")) {
                sender.sendMessage(ChatUtil.color(
                        "&7Flagged as false ban — will not escalate ladder."));
            }
            return true;
        }

        // ── /unmute <player> [-f] ──────────────────────
        if (name.equals("unmute")) {
            if (!sender.hasPermission("apex.punish.revoke")) {
                sender.sendMessage(ChatUtil.color("&cNo permission.")); return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatUtil.color("&cUsage: /unmute <player> [-f]")); return true;
            }
            boolean falseMute = args.length >= 2 && args[1].equalsIgnoreCase("-f");
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        manager.revokePunishment(sender, args[0],
                                target.getUniqueId(), Punishment.Type.MUTE, !falseMute));
            });
            return true;
        }

        return true;
    }
}
