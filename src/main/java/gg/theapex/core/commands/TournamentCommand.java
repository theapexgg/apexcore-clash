package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.TournamentSpectateGUI;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class TournamentCommand implements CommandExecutor {

    private static final Set<String> MODES = new HashSet<>(Arrays.asList(
            "1v1", "2v2", "3v3", "4v4", "5v5", "10v10"));

    private final ApexCore plugin;

    public TournamentCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;
        TournamentManager tm = plugin.getTournamentManager();

        if (args.length == 0) {
            sendHelp(p, tm);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {

            case "host": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                int size = 1;
                int argIdx = 1;
                if (args.length > 1 && MODES.contains(args[1].toLowerCase(Locale.ROOT))) {
                    size = parseMode(args[1]);
                    argIdx = 2;
                }
                String kitName = "gapple";
                String prizeKey = "default";
                if (args.length > argIdx) {
                    if (isKitArg(args[argIdx])) {
                        kitName = plugin.getDuelKitManager().resolveTournamentKitId(args[argIdx]);
                        if (args.length > argIdx + 1) prizeKey = args[argIdx + 1].toLowerCase(Locale.ROOT);
                    } else {
                        prizeKey = args[argIdx].toLowerCase(Locale.ROOT);
                    }
                }
                tm.hostTournament(size, prizeKey, kitName);
                TournamentMessages.send(p, "&aHosted &e" + size + "v" + size + " &7kit &f" + kitName + " &7prize &f" + prizeKey);
                break;
            }

            case "start":
            case "begin":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.startBrackets();
                break;

            case "stop":
            case "end":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.cancelTournament();
                break;

            case "setarena": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    TournamentMessages.error(p, "Usage: /t setarena <name> <pos1|pos2>");
                    return true;
                }
                String arenaName = args[1].toLowerCase(Locale.ROOT);
                String pointType = args[2].toLowerCase(Locale.ROOT);
                if (!pointType.equals("pos1") && !pointType.equals("pos2")) {
                    TournamentMessages.error(p, "Use pos1 or pos2.");
                    return true;
                }
                plugin.getConfig().set("tournament.arenas." + arenaName + "." + pointType, serializeLocation(p.getLocation()));
                plugin.saveConfig();
                tm.loadArenas();
                TournamentMessages.send(p, "&aSet &f" + pointType + " &afor &f" + arenaName);
                break;
            }

            case "delarena":
            case "removearena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t delarena <name>");
                    return true;
                }
                tm.deleteArena(args[1], p);
                break;

            case "arenas":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentArenaGUIHandler().open(p);
                break;

            case "yes":
            case "confirmarena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (!plugin.getTournamentArenaGUIHandler().confirmPendingDelete(p)) {
                    if (!plugin.getTournamentKitEditorGUIHandler().confirmPendingDelete(p)) {
                        plugin.getTournamentPrizeEditorGUIHandler().confirmPendingDelete(p);
                    }
                }
                break;

            case "cancel":
            case "cancelarena":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (plugin.getTournamentKitEditorGUIHandler().cancelPendingAction(p)) {
                    break;
                }
                if (plugin.getTournamentPrizeEditorGUIHandler().cancelPendingAction(p)) {
                    break;
                }
                if (plugin.getTournamentArenaGUIHandler().hasPendingAction(p.getUniqueId())) {
                    plugin.getTournamentArenaGUIHandler().cancelPendingDelete(p);
                    break;
                }
                if (args[0].equalsIgnoreCase("cancel")) {
                    tm.cancelTournament();
                } else {
                    TournamentMessages.send(p, "&7Nothing to cancel.");
                }
                break;

            case "prizes":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentPrizeEditorGUIHandler().openList(p);
                break;

            case "setlobby":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                tm.setLobby(p.getLocation());
                TournamentMessages.send(p, "&aTournament lobby set to your location.");
                break;

            case "invite": {
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t invite <player>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    TournamentMessages.error(p, "Player not found.");
                    return true;
                }
                tm.inviteTeammate(p, target);
                break;
            }

            case "accept":
                tm.acceptInvite(p);
                break;

            case "deny":
                tm.denyInvite(p);
                break;

            case "kits":
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                plugin.getTournamentKitEditorGUIHandler().openList(p);
                break;

            case "restore": {
                if (!p.hasPermission("apex.admin")) {
                    TournamentMessages.error(p, "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    TournamentMessages.error(p, "Usage: /t restore <player>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    TournamentMessages.error(p, "Player not found.");
                    return true;
                }
                tm.restoreFromBackup(target, p);
                break;
            }

            case "join":
                if (args.length > 1 && !tm.is1v1Mode()) {
                    TournamentMessages.error(p, "You need an invite. Use &f/t accept &7after &f/t invite&7.");
                    break;
                }
                tm.requestTeam(p, null);
                break;

            case "leave":
            case "quit":
                if (tm.isMatchSpectator(p)) {
                    tm.leaveTournament(p);
                } else if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
                } else {
                    tm.leaveTournament(p);
                }
                break;

            case "status":
            case "info":
                tm.sendStatus(p);
                break;

            case "list":
            case "teams":
                tm.sendTeamList(p);
                break;

            case "spectate":
            case "spec": {
                if (args.length > 1 && args[1].equalsIgnoreCase("leave")) {
                    tm.removeSpectator(p);
                    break;
                }
                if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
                    break;
                }
                if (!tm.getActiveMatches().isEmpty()) {
                    new TournamentSpectateGUI(plugin).open(p);
                } else {
                    tm.setSpectator(p);
                }
                break;
            }

            default:
                sendHelp(p, tm);
                break;
        }
        return true;
    }

    private boolean isKitArg(String arg) {
        return plugin.getDuelKitManager().isValidTournamentKit(arg);
    }

    private static int parseMode(String mode) {
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "2v2": return 2;
            case "3v3": return 3;
            case "4v4": return 4;
            case "5v5": return 5;
            case "10v10": return 10;
            default: return 1;
        }
    }

    private void sendHelp(Player p, TournamentManager tm) {
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&lTOURNAMENT"));
        if (tm.isActive()) {
            p.sendMessage(ChatUtil.color("  &7Active: &e" + tm.getModeString()
                    + " &8| &7Kit: &f" + tm.getActiveKitName()
                    + " &8| &7Prize: &f" + tm.getActivePrizeKey()));
            p.sendMessage(ChatUtil.color(" "));
        }
        p.sendMessage(ChatUtil.color("  &e/t join &8— &71v1 register or create team (captain)"));
        p.sendMessage(ChatUtil.color("  &e/t invite <player> &8— &7Captain invites teammate"));
        p.sendMessage(ChatUtil.color("  &e/t accept &8| &e/t deny &8— &7Respond to invite"));
        p.sendMessage(ChatUtil.color("  &e/t leave &8— &7Leave registration or stop spectating"));
        p.sendMessage(ChatUtil.color("  &e/t spectate &8— &7Watch a match (&7run again or &f/t leave &7to exit&7)"));
        p.sendMessage(ChatUtil.color("  &e/t teams &8| &e/t status"));
        if (p.hasPermission("apex.admin")) {
            p.sendMessage(ChatUtil.color(" "));
            p.sendMessage(ChatUtil.color("  &c&lSTAFF"));
            p.sendMessage(ChatUtil.color("  &c/t host [mode] [kit] [prize]"));
            p.sendMessage(ChatUtil.color("  &c/t start &8| &c/t cancel"));
            p.sendMessage(ChatUtil.color("  &c/t arenas &8| &c/t delarena <name>"));
            p.sendMessage(ChatUtil.color("  &c/t yes &8| &c/t cancel &8— &7confirm GUI deletes"));
            p.sendMessage(ChatUtil.color("  &c/t kits &8— &7kit editor &8| &c/t prizes"));
            p.sendMessage(ChatUtil.color("  &c/t setlobby &8— &7set waiting lobby"));
            p.sendMessage(ChatUtil.color("  &c/t restore <player>"));
        }
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }
}
