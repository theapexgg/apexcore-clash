package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.TournamentArenaGUI;
import gg.theapex.core.gui.TournamentSpectateGUI;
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
            sendHelp(p, tm);
            return true;
        }

        switch (args[0].toLowerCase()) {

            // ── ADMIN ─────────────────────────────────────────────────────────
            case "host": {
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                int size = 1;
                if (args.length > 1) {
                    switch (args[1].toLowerCase()) {
                        case "1v1":   size = 1; break;
                        case "2v2":   size = 2; break;
                        case "3v3":   size = 3; break;
                        case "4v4":   size = 4; break;
                        case "5v5":   size = 5; break;
                        case "10v10": size = 10; break;
                        default:
                            p.sendMessage("§cUsage: /t host [1v1|2v2|3v3|4v4|5v5|10v10] [prizeKey]");
                            return true;
                    }
                }
                String prizeKey = args.length > 2 ? args[2].toLowerCase() : "default";
                tm.hostTournament(size, prizeKey);
                p.sendMessage("§a§lTOURNAMENT §8» §7Hosted as §e" + size + "v" + size + " §7with prize key §f" + prizeKey);
                break;
            }

            case "start":
            case "begin":
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                tm.startBrackets();
                break;

            case "cancel":
            case "stop":
            case "end":
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                tm.cancelTournament();
                break;

            case "setarena": {
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                if (args.length < 3) { p.sendMessage("§cUsage: /t setarena <name> <pos1|pos2>"); return true; }
                String arenaName = args[1].toLowerCase();
                String pointType = args[2].toLowerCase();
                if (!pointType.equals("pos1") && !pointType.equals("pos2")) { p.sendMessage("§cUse pos1 or pos2."); return true; }
                plugin.getConfig().set("tournament.arenas." + arenaName + "." + pointType, serializeLocation(p.getLocation()));
                plugin.saveConfig();
                tm.loadArenas();
                p.sendMessage("§a§lTOURNAMENT §8» §7Set §e" + pointType + " §7for §6" + arenaName);
                break;
            }

            case "delarena":
            case "removearena":
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                if (args.length < 2) { p.sendMessage("§cUsage: /t delarena <name>"); return true; }
                tm.deleteArena(args[1], p);
                break;

            case "arenas":
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                new TournamentArenaGUI(plugin).open(p);
                break;

            case "prizes":
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                p.sendMessage("§6§lPRIZE PRESETS §8» §f" + String.join("§7, §f", tm.getPrizeKeys()));
                break;

            case "restore": {
                if (!p.hasPermission("apex.admin")) { p.sendMessage("§cNo permission."); return true; }
                if (args.length < 2) { p.sendMessage("§cUsage: /t restore <player>"); return true; }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) { p.sendMessage("§cPlayer not found."); return true; }
                tm.restoreFromBackup(target, p);
                break;
            }

            // ── PLAYER ────────────────────────────────────────────────────────
            case "join":
                if (tm.is1v1Mode()) {
                    tm.requestTeam(p, null);
                } else {
                    if (args.length > 1) {
                        Player target = Bukkit.getPlayer(args[1]);
                        if (target == null) { p.sendMessage("§cPlayer not found."); return true; }
                        tm.requestTeam(p, target);
                    } else {
                        tm.requestTeam(p, null);
                    }
                }
                break;

            case "leave":
            case "quit":
                if (tm.isSpectator(p)) tm.removeSpectator(p);
                else tm.leaveTournament(p);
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
                // If there are active matches, show picker GUI; otherwise fall back to plain spectate toggle
                if (!plugin.getTournamentManager().getActiveMatches().isEmpty()) {
                    new TournamentSpectateGUI(plugin).open(p);
                } else if (tm.isSpectator(p)) {
                    tm.removeSpectator(p);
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

    private void sendHelp(Player p, TournamentManager tm) {
        p.sendMessage("§8§m                                          ");
        p.sendMessage("  §6§lTOURNAMENT §8— §7Commands");
        p.sendMessage(" ");
        if (tm.isActive()) {
            String mode = tm.getModeString();
            p.sendMessage("  §7Active: §e" + mode + " §7tournament §8| §7Prize: §f" + tm.getActivePrizeKey());
            p.sendMessage(" ");
        }
        p.sendMessage("  §e/t join §8— §7Register (1v1) or create/join team");
        p.sendMessage("  §e/t join <player> §8— §7Join teammate's team or send invite");
        p.sendMessage("  §e/t leave §8— §7Leave during registration");
        p.sendMessage("  §e/t spectate §8— §7Opens match picker GUI to choose a fight to spectate");
        p.sendMessage("  §e/t teams §8— §7View registered teams");
        p.sendMessage("  §e/t status §8— §7Current tournament state");
        if (p.hasPermission("apex.admin")) {
            p.sendMessage(" ");
            p.sendMessage("  §c§lADMIN:");
            p.sendMessage("  §c/t host [1v1|2v2|3v3|4v4|5v5|10v10] [prizeKey] §8— §7Open registration");
            p.sendMessage("  §c/t start §8— §7Lock registration & generate brackets");
            p.sendMessage("  §c/t cancel §8— §7Force-cancel the tournament");
            p.sendMessage("  §c/t setarena <name> <pos1|pos2> §8— §7Set arena spawn points");
            p.sendMessage("  §c/t delarena <name> §8— §7Delete arena");
            p.sendMessage("  §c/t arenas §8— §7Open Arena CRUD GUI (create / edit / delete)");
            p.sendMessage("  §c/t prizes §8— §7List prize presets");
            p.sendMessage("  §c/t restore <player> §8— §7Restore player inv from backup");
        }
        p.sendMessage("§8§m                                          ");
    }

    private String serializeLocation(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }
}
