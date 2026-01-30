package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class TournamentCommand implements CommandExecutor {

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
            sendHelp(p);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "host":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage("§cNo permission.");
                    return true;
                }

                // Parse mode: /t host 1v1 or /t host 2v2
                boolean mode1v1 = false;
                if (args.length > 1) {
                    if (args[1].equalsIgnoreCase("1v1")) {
                        mode1v1 = true;
                    } else if (args[1].equalsIgnoreCase("2v2")) {
                        mode1v1 = false;
                    } else {
                        p.sendMessage("§cUsage: /t host [1v1|2v2]");
                        return true;
                    }
                }

                tm.hostTournament(mode1v1);
                break;

            case "join":
                if (tm.is1v1Mode()) {
                    // 1v1: No argument needed
                    tm.requestTeam(p, null);
                } else {
                    // 2v2: Requires target player
                    if (args.length > 1) {
                        Player target = Bukkit.getPlayer(args[1]);
                        if (target == null) {
                            p.sendMessage("§cPlayer not found.");
                            return true;
                        }
                        tm.requestTeam(p, target);
                    } else {
                        p.sendMessage("§cUsage: /t join <player>");
                    }
                }
                break;

            case "start":
            case "begin":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage("§cNo permission.");
                    return true;
                }
                tm.startBrackets();
                break;

            case "cancel":
            case "stop":
            case "end":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage("§cNo permission.");
                    return true;
                }
                tm.cancelTournament();
                break;

            case "leave":
            case "quit":
                if (tm.isSpectator(p)) {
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
            case "spec":
                if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
                } else {
                    tm.setSpectator(p);
                }
                break;

            case "setarena":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage("§cNo permission.");
                    return true;
                }

                if (args.length < 3) {
                    p.sendMessage("§cUsage: /t setarena <name> <pos1|pos2>");
                    return true;
                }

                String arenaName = args[1].toLowerCase();
                String pointType = args[2].toLowerCase();

                if (!pointType.equals("pos1") && !pointType.equals("pos2")) {
                    p.sendMessage("§cInvalid point. Use: pos1 or pos2");
                    return true;
                }

                String locStr = serializeLocation(p.getLocation());
                plugin.getConfig().set("tournament.arenas." + arenaName + "." + pointType, locStr);
                plugin.saveConfig();
                tm.loadArenas();
                p.sendMessage("§a§lTOURNAMENT §8» §7Set §e" + pointType + " §7for §6" + arenaName);
                break;

            default:
                sendHelp(p);
                break;
        }

        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage("§8§m--------------------------------");
        p.sendMessage("§6§lTOURNAMENT COMMANDS");
        p.sendMessage("§e/t join [player] §7- Register or invite teammate");
        p.sendMessage("§e/t leave §7- Leave during registration");
        p.sendMessage("§e/t spectate §7- Spectate matches");
        if (p.hasPermission("apex.admin")) {
            p.sendMessage("§c/t host [1v1|2v2] §7- Open registration");
            p.sendMessage("§c/t start §7- Start the bracket");
            p.sendMessage("§c/t cancel §7- Cancel the tournament");
            p.sendMessage("§c/t setarena <name> <pos1|pos2> §7- Set spawn points");
        }
        p.sendMessage("§8§m--------------------------------");
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":" +
                loc.getX() + ":" +
                loc.getY() + ":" +
                loc.getZ() + ":" +
                loc.getYaw() + ":" +
                loc.getPitch();
    }
}
