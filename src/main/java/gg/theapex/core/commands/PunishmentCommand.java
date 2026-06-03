package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.gui.ActivePunishmentsGUI;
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
import java.util.List;

public class PunishmentCommand implements CommandExecutor {

    private final ApexCore         plugin;
    private final PunishmentManager manager;
    private final HistoryGUI        historyGUI;
    private final PunishmentGUI     punishmentGUI;
    private final ActivePunishmentsGUI activeGUI;

    public PunishmentCommand(ApexCore plugin) {
        this.plugin        = plugin;
        this.manager       = plugin.getPunishmentManager();
        this.historyGUI    = new HistoryGUI(plugin);
        this.punishmentGUI = new PunishmentGUI(plugin);
        this.activeGUI     = new ActivePunishmentsGUI(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();

        if (name.equals("history") || name.equals("staffhistory")) {
            return handleHistory(sender, args, name.equals("staffhistory"));
        }
        if (name.equals("punishlist")) {
            return handlePunishList(sender, args);
        }
        if (name.equals("blacklist")) {
            return handleBlacklist(sender, args);
        }
        if (name.equals("unblacklist")) {
            return handleUnblacklist(sender, args);
        }
        if (name.equals("ban")) {
            return handleBan(sender, args);
        }
        if (name.equals("mute")) {
            return handleMute(sender, args);
        }
        if (name.equals("kick")) {
            return handleKick(sender, args);
        }
        if (name.equals("warn")) {
            return handleWarn(sender, args);
        }
        if (name.equals("unban")) {
            return handleUnban(sender, args);
        }
        if (name.equals("unmute")) {
            return handleUnmute(sender, args);
        }
        return true;
    }

    private boolean handleHistory(CommandSender sender, String[] args, boolean staffView) {
        if (!sender.hasPermission("apex.punish.history")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("Console: use /punishlist for active punishments.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /" + (staffView ? "staffhistory" : "history") + " <player>"));
            return true;
        }
        Player p = (Player) sender;
        String targetName = args[0];
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    historyGUI.openMainMenu(p, target.getName(), target.getUniqueId(), staffView));
        });
        return true;
    }

    private boolean handlePunishList(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.history")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        Punishment.Type filter = null;
        if (args.length >= 1) {
            try {
                filter = Punishment.Type.valueOf(args[0].toUpperCase());
            } catch (IllegalArgumentException e) {
                sender.sendMessage(ChatUtil.color("&cUnknown type. Use: BAN, MUTE, BLACKLIST, KICK, WARN"));
                return true;
            }
        }
        if (sender instanceof Player) {
            activeGUI.open((Player) sender, filter, 1);
        } else {
            List<Punishment> active = manager.getAllActive(filter);
            sender.sendMessage(ChatUtil.color("&6Active punishments &7(" + active.size() + "):"));
            int shown = 0;
            for (Punishment p : active) {
                if (shown++ >= 25) {
                    sender.sendMessage(ChatUtil.color("&7... and " + (active.size() - 25) + " more."));
                    break;
                }
                sender.sendMessage(ChatUtil.color("&8- &f" + p.getTargetName()
                        + " &7[" + p.getType().name() + "] &f" + p.getReason()
                        + " &7by " + p.getIssuer()));
            }
        }
        return true;
    }

    private boolean handleBlacklist(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /blacklist <player> [reason]"));
            return true;
        }
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Blacklisted by staff";
        resolveAndRun(args[0], (name, uuid) ->
                manager.issuePunishment(name, uuid, sender, Punishment.Type.BLACKLIST, reason));
        return true;
    }

    private boolean handleUnblacklist(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unblacklist <player> [-f]"));
            return true;
        }
        boolean falsePositive = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        resolveAndRun(args[0], (name, uuid) ->
                manager.revokePunishment(sender, name, uuid, Punishment.Type.BLACKLIST, !falsePositive));
        return true;
    }

    private boolean handleBan(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /ban <player> [category|duration] [reason]"));
            return true;
        }
        if (args.length == 1) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cUsage: /ban <player> <category|duration> [reason]"));
                return true;
            }
            punishmentGUI.openBanMenu((Player) sender, args[0]);
            return true;
        }
        return handleTypedPunish(sender, args, Punishment.Type.BAN);
    }

    private boolean handleMute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.use")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /mute <player> [category|duration] [reason]"));
            return true;
        }
        if (args.length == 1) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cUsage: /mute <player> <category|duration> [reason]"));
                return true;
            }
            punishmentGUI.openMuteMenu((Player) sender, args[0]);
            return true;
        }
        return handleTypedPunish(sender, args, Punishment.Type.MUTE);
    }

    private boolean handleTypedPunish(CommandSender sender, String[] args, Punishment.Type type) {
        String targetName = args[0];
        String token = args[1];
        resolveAndRun(targetName, (name, uuid) -> {
            if (manager.isDurationToken(token)) {
                long duration = manager.parseDurationPublic(token);
                String reason = args.length > 2
                        ? String.join(" ", Arrays.copyOfRange(args, 2, args.length))
                        : type.name() + " by staff";
                manager.issuePunishment(name, uuid, sender, type, reason, duration);
            } else {
                String category = manager.resolveCategory(token);
                manager.issueLadderPunishment(name, uuid, sender, type, category);
            }
        });
        return true;
    }

    private boolean handleKick(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.kick")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /kick <player> [reason]"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not online."));
            return true;
        }
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Kicked by staff";
        manager.issuePunishment(target.getName(), target.getUniqueId(),
                sender, Punishment.Type.KICK, reason, 0L);
        return true;
    }

    private boolean handleWarn(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.warn")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /warn <player> [reason]"));
            return true;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not online."));
            return true;
        }
        String reason = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "Warned by staff";
        manager.issuePunishment(target.getName(), target.getUniqueId(),
                sender, Punishment.Type.WARN, reason, 0L);
        return true;
    }

    private boolean handleUnban(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unban <player> [-f]"));
            return true;
        }
        boolean falseBan = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        if (falseBan) {
            sender.sendMessage(ChatUtil.color("&7Flagged as false ban — will not escalate ladder."));
        }
        resolveAndRun(args[0], (name, uuid) ->
                manager.revokePunishment(sender, name, uuid, Punishment.Type.BAN, !falseBan));
        return true;
    }

    private boolean handleUnmute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("apex.punish.revoke")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatUtil.color("&cUsage: /unmute <player> [-f]"));
            return true;
        }
        boolean falseMute = args.length >= 2 && args[1].equalsIgnoreCase("-f");
        resolveAndRun(args[0], (name, uuid) ->
                manager.revokePunishment(sender, name, uuid, Punishment.Type.MUTE, !falseMute));
        return true;
    }

    private void resolveAndRun(String targetName, PunishAction action) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
            String name = target.getName() != null ? target.getName() : targetName;
            plugin.getServer().getScheduler().runTask(plugin, () -> action.run(name, target.getUniqueId()));
        });
    }

    @FunctionalInterface
    private interface PunishAction {
        void run(String targetName, java.util.UUID targetUuid);
    }
}
