package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.utils.KothRegionUtil;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

public class KothCommand implements CommandExecutor {

    private final ApexCore plugin;

    public KothCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {

        if (args.length == 0) {
            if (sender instanceof Player) {
                plugin.getKothGUI().open((Player) sender);
            } else {
                sendInfo(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help":
            case "info":
                sendInfo(sender);
                break;

            case "gui":
                if (sender instanceof Player) plugin.getKothGUI().open((Player) sender);
                break;

            case "schedule":
                if (args.length > 1) {
                    String schedSub = args[1].toLowerCase();
                    if ((schedSub.equals("edit") || schedSub.equals("gui")) && sender instanceof Player) {
                        if (!checkPerm(sender)) return true;
                        plugin.getKothScheduleGUI().openList((Player) sender);
                        break;
                    }
                }
                sendSchedule(sender);
                break;

            case "rewards":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                plugin.getKothRewardsGUI().openHub((Player) sender);
                break;

            case "start":
                if (!checkPerm(sender)) return true;
                KothEvent.KothType type = KothEvent.KothType.STANDARD;
                KothHill hill = KothHill.SNOW;
                if (args.length > 1) {
                    if (args[1].equalsIgnoreCase("conquest")) {
                        type = KothEvent.KothType.CONQUEST;
                    } else {
                        hill = KothHill.fromConfig(args[1]);
                    }
                }
                plugin.getKothManager().startEvent(type, hill);
                String eventLabel = type == KothEvent.KothType.CONQUEST
                        ? "CONQUEST"
                        : hill.name() + " KoTH";
                sender.sendMessage(c("&a✓ Force-started &e" + eventLabel + "&a!"));
                break;

            case "stop":
                if (!checkPerm(sender)) return true;
                plugin.getKothManager().stopKoth();
                plugin.getEventManager().endEvent("Force Stopped");
                sender.sendMessage(c("&c✗ Stopped active event."));
                break;

            // /koth setregion <snow|end|conquest|koth> [regionName]
            // /koth setregion <regionName>   (backwards-compat — sets snow region)
            case "setregion":
                if (!checkPerm(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(c("&cUsage: /koth setregion <snow|end|conquest> [region]"));
                    sender.sendMessage(c("&7Omit region while standing in the cap to use WG at your feet."));
                    return true;
                }
                String zone = args[1].toLowerCase();
                KothManager kmSet = plugin.getKothManager();
                if (zone.equals("conquest")) {
                    if (args.length >= 3) {
                        kmSet.setConquestRegion(args[2]);
                        sender.sendMessage(c("&a✓ Conquest region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setConquestRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion conquest <region>"));
                    }
                } else if (zone.equals("end")) {
                    if (args.length >= 3) {
                        kmSet.setEndRegion(args[2]);
                        sender.sendMessage(c("&a✓ End KoTH region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setEndRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion end <region>"));
                    }
                } else if (zone.equals("snow") || zone.equals("koth")) {
                    if (args.length >= 3) {
                        kmSet.setKothRegion(args[2]);
                        sender.sendMessage(c("&a✓ Snow KoTH region set to &f" + args[2]));
                    } else if (sender instanceof Player) {
                        kmSet.setKothRegionFromFeet((Player) sender);
                    } else {
                        sender.sendMessage(c("&cUsage: /koth setregion snow <region>"));
                    }
                } else {
                    kmSet.setKothRegion(args[1]);
                    sender.sendMessage(c("&a✓ Snow KoTH region set to &f" + args[1]));
                }
                break;

            // /koth setspawn <add|clear|list|remove <#>>
            case "setspawn":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) { sender.sendMessage(c("&cPlayers only.")); return true; }
                Player sp = (Player) sender;
                String spawnSub = args.length > 1 ? args[1].toLowerCase() : "help";
                switch (spawnSub) {
                    case "add":
                        plugin.getKothManager().addSpawnPoint(sp.getLocation());
                        sp.sendMessage(c("&a✓ Added spawn point &8(#"
                                + plugin.getKothManager().getSpawnPoints().size() + "&8) &aat your location."));
                        break;
                    case "clear":
                        plugin.getKothManager().clearSpawnPoints();
                        sp.sendMessage(c("&c✗ Cleared all KoTH spawn points."));
                        break;
                    case "remove":
                        if (args.length < 3) {
                            sp.sendMessage(c("&cUsage: &f/koth setspawn remove <#> &7(see &f/koth setspawn list&7)"));
                            break;
                        }
                        try {
                            int n = Integer.parseInt(args[2]);
                            List<Location> ptsR = plugin.getKothManager().getSpawnPoints();
                            if (n < 1 || n > ptsR.size()) {
                                sp.sendMessage(c("&cInvalid index. You have &f" + ptsR.size() + " &cspawns."));
                                break;
                            }
                            plugin.getKothManager().removeSpawnPoint(n);
                            sp.sendMessage(c("&a✓ Removed spawn &f#" + n + "&a."));
                        } catch (NumberFormatException ex) {
                            sp.sendMessage(c("&cInvalid number."));
                        }
                        break;
                    case "list":
                        List<Location> pts = plugin.getKothManager().getSpawnPoints();
                        sp.sendMessage(c("&6&lKoTH Spawns &8(" + pts.size() + " configured):"));
                        for (int i = 0; i < pts.size(); i++) {
                            Location l = pts.get(i);
                            sp.sendMessage(c("  &8#" + (i + 1) + " &7" + l.getWorld().getName()
                                    + " &f" + Math.round(l.getX()) + " " + Math.round(l.getY()) + " " + Math.round(l.getZ())));
                        }
                        break;
                    default:
                        sp.sendMessage(c("&7Usage: &f/koth setspawn <add|clear|list|remove <#>>"));
                }
                break;

            case "setup":
            case "editor":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                plugin.getKothSetupGUI().open((Player) sender);
                break;

            case "where":
            case "regions":
                if (!checkPerm(sender)) return true;
                if (!(sender instanceof Player)) {
                    sender.sendMessage(c("&cPlayers only."));
                    return true;
                }
                Player wp = (Player) sender;
                List<String> regIds = KothRegionUtil.listRegionIdsAt(wp.getLocation());
                wp.sendMessage(c("&6WG at your feet &8(" + wp.getWorld().getName() + " "
                        + wp.getLocation().getBlockX() + "," + wp.getLocation().getBlockY() + "," + wp.getLocation().getBlockZ() + ")"));
                if (regIds.isEmpty()) {
                    wp.sendMessage(c("  &7No named regions (except possibly &f__global__&7)."));
                } else {
                    for (int i = 0; i < regIds.size(); i++) {
                        wp.sendMessage(c("  &8#" + (i + 1) + " &f" + regIds.get(i)));
                    }
                    wp.sendMessage(c("  &7Tip: &f/koth setregion end &7or &f/koth setup &7(GUI)."));
                }
                break;

            // /koth status — admin diagnostic view
            case "status":
                sendStatus(sender);
                break;

            case "next":
                sendNextKoth(sender);
                break;

            case "scan":
                if (!checkPerm(sender)) return true;
                boolean fullScan = true;
                if (args.length > 1) {
                    String mode = args[1].toLowerCase();
                    if (mode.equals("quick")) {
                        fullScan = false;
                    } else if (!mode.equals("full")) {
                        sender.sendMessage(c("&cUsage: /koth scan [quick|full]"));
                        return true;
                    }
                }
                plugin.getKothFlareScanner().runScan(sender, fullScan);
                break;

            case "clearflares":
                if (!checkPerm(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(c("&cUsage: /koth clearflares <player|*>"));
                    return true;
                }
                plugin.getKothFlareScanner().runClear(sender, args[1]);
                break;

            default:
                sender.sendMessage(c("&cUnknown subcommand. Try &f/koth help"));
                break;
        }

        return true;
    }

    private void sendInfo(CommandSender sender) {
        boolean admin = sender.hasPermission("apex.koth.admin");
        sender.sendMessage(c("&8&m─────────────────────────────────"));
        sender.sendMessage(c("&6&l\u2756 APEX KOTH &8\u00BB &eOverview"));
        sender.sendMessage(c(""));

        GameEvent event = plugin.getEventManager().getCurrentEvent();
        if (event instanceof KothEvent) {
            KothEvent koth = (KothEvent) event;
            String status = "&a&lACTIVE";
            if (koth.getKothStatus() == KothEvent.KothStatus.CONTESTED) status = "&c&lCONTESTED";
            else if (koth.getKothStatus() == KothEvent.KothStatus.GRACE) status = "&e&lGRACE PERIOD";

            boolean conq = koth.getType() == KothEvent.KothType.CONQUEST;
            String modeName = conq ? "&d&lConquest" : "&e&lKing of the Hill";
            String label    = conq ? "Zone" : "KoTH";

            sender.sendMessage(c(" &7Mode    &8\u00BB " + modeName));
            sender.sendMessage(c(" &7" + label + "    &8\u00BB &f" + koth.getDisplayName()));
            sender.sendMessage(c(" &7Status  &8\u00BB " + status));
            if (conq) {
                int winPts = koth.getConquestWinPoints();
                int topPts = koth.getConquestPoints().values().stream()
                        .mapToInt(Integer::intValue).max().orElse(0);
                String leader = koth.getConquestPoints().entrySet().stream()
                        .max(java.util.Map.Entry.comparingByValue())
                        .map(e -> koth.getConquestFactionNames().getOrDefault(e.getKey(), "?"))
                        .orElse("None");
                sender.sendMessage(c(" &7Leader  &8\u00BB &d" + leader + " &8(" + topPts + " &7/ &d" + winPts + " &7pts&8)"));
            } else {
                String capper = "None".equalsIgnoreCase(koth.getCapperName()) ? "&7None" : "&6" + koth.getCapperName();
                sender.sendMessage(c(" &7Capping &8\u00BB " + capper));
                int totalHeld = koth.getCurrentCapperTotalSeconds();
                int streak = koth.getCapStreakSeconds();
                int remain = koth.getTimer();
                sender.sendMessage(c(" &7Streak   &8\u00BB &f" + formatKothSecs(streak) + " &8/ &f" + formatKothSecs(koth.getMaxTime())));
                sender.sendMessage(c(" &7Capture &8\u00BB &f" + formatKothSecs(remain) + " &7left"));
                sender.sendMessage(c(" &7Total    &8\u00BB &f" + formatKothSecs(totalHeld) + " &8(&7#2/#3&8)"));
            }
            if (admin) {
                sender.sendMessage(c(" &8WG region: &f" + koth.getRegionName()));
            }
        } else {
            sender.sendMessage(c(" &7Status  &8\u00BB &cInactive"));
            sender.sendMessage(c(" &7Next    &8\u00BB &f" + getNextScheduledKoth()));
        }
        sender.sendMessage(c(""));
        sender.sendMessage(c(" &7Open menu &8\u00BB &f/koth gui"));
        sender.sendMessage(c(" &7Schedule  &8\u00BB &f/koth schedule &8(&7edit with &f/koth schedule gui&8)"));
        if (admin) {
            sender.sendMessage(c(" &7Admin     &8\u00BB &f/koth status"));
            sender.sendMessage(c(" &7Flares    &8\u00BB &f/koth scan &8| &f/koth clearflares <player|*>"));
        }
        sender.sendMessage(c("&8&m─────────────────────────────────"));
    }

    private void sendStatus(CommandSender sender) {
        KothManager km = plugin.getKothManager();
        sender.sendMessage(c("&8&m─────────────────────────────"));
        sender.sendMessage(c("&6&lKoTH Admin Status"));
        sender.sendMessage(c(" &7Snow Region:     &f" + km.getKothRegion()));
        sender.sendMessage(c(" &7End Region:       &f" + km.getEndRegion()));
        sender.sendMessage(c(" &7Conquest Region: &f" + km.getConquestRegion()));
        sender.sendMessage(c(" &7Spawn Points:    &f" + km.getSpawnPoints().size() + " configured"));
        sender.sendMessage(c(" &7Capture Time:    &f" + km.getCaptureTimeSeconds() + " sec"));
        sender.sendMessage(c(" &7Event Running:   " + (km.isRunning() ? "&a✓ Yes" : "&c✗ No")));
        sender.sendMessage(c(""));
        sender.sendMessage(c("&eAdmin Commands:"));
        sender.sendMessage(c("  &f/koth start [snow|end|conquest] &8— &7Force-start"));
        sender.sendMessage(c("  &f/koth stop               &8— &7Force-stop current event"));
        sender.sendMessage(c("  &f/koth setregion <snow|end|conquest> [region]"));
        sender.sendMessage(c("  &f/koth setspawn add|clear|list|remove <#>"));
        sender.sendMessage(c("  &f/koth setup              &8— &7WG + spawns GUI"));
        sender.sendMessage(c("  &f/koth where              &8— &7WG regions at feet"));
        sender.sendMessage(c("  &f/koth schedule gui        &8— &7Edit auto-start times"));
        sender.sendMessage(c("  &f/koth rewards             &8— &7Edit #1/#2/#3 payouts"));
        sender.sendMessage(c("  &f/koth schedule           &8— &7View schedule"));
        sender.sendMessage(c("  &f/koth scan [quick|full]  &8— &7Find KoTH Starter flares server-wide"));
        sender.sendMessage(c("  &f/koth clearflares <player|*> &8— &7Remove KoTH Starter flares"));
        sender.sendMessage(c("&8&m─────────────────────────────"));
    }

    private void sendSchedule(CommandSender sender) {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();

        sender.sendMessage(c("&8&m─────────────────────────────────"));
        sender.sendMessage(c("&6&l\u2756 APEX KOTH &8\u00BB &eSchedule &8(&7CET&8)"));
        sender.sendMessage(c(""));

        if (schedules.isEmpty()) {
            sender.sendMessage(c(" &7No schedules configured."));
        } else {
            schedules.stream().sorted((a, b) -> a.getTime().compareTo(b.getTime())).forEach(schedule -> {
                String time = schedule.getTime().format(DateTimeFormatter.ofPattern("HH:mm"));
                String typeCol = schedule.getType() == KothEvent.KothType.CONQUEST
                        ? "&d[Conquest]"
                        : schedule.getHill().scheduleTag();
                sender.sendMessage(c(" &f" + time + " &8\u00BB " + typeCol + " &7" + getDayDisplay(schedule)));
            });
        }
        sender.sendMessage(c(""));
        sender.sendMessage(c(" &7Next &8\u00BB &f" + getNextScheduledKoth()));
        sender.sendMessage(c("&8&m─────────────────────────────────"));
    }

    private void sendNextKoth(CommandSender sender) {
        sender.sendMessage(c("&6&lAPEX KOTH &8\u00BB &7Next event: &f" + getNextScheduledKoth()));
    }

    private String getNextScheduledKoth() {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) return "No schedules";

        LocalTime now = LocalTime.now();
        LocalTime nextTime = schedules.stream()
                .map(KothManager.KothSchedule::getTime)
                .filter(time -> time.isAfter(now))
                .sorted()
                .findFirst()
                .orElse(schedules.stream().map(KothManager.KothSchedule::getTime).sorted().findFirst().orElse(null));

        if (nextTime == null) return "No schedules";

        String timeStr = nextTime.format(DateTimeFormatter.ofPattern("HH:mm"));
        return (nextTime.isAfter(now)) ? "Today at " + timeStr : "Tomorrow at " + timeStr;
    }

    private String getDayDisplay(KothManager.KothSchedule schedule) {
        int weekdays = schedule.getWeekdayOccurrences();
        int weekends = schedule.getWeekendOccurrences();
        if (weekdays == 5 && weekends == 2) return "Every day";
        if (weekdays == 5 && weekends == 0) return "Weekdays only";
        if (weekdays == 0 && weekends == 2) return "Weekends only";
        return schedule.getDays().stream().map(day -> day.toString().substring(0, 3)).collect(Collectors.joining(", "));
    }

    private boolean checkPerm(CommandSender sender) {
        if (!sender.hasPermission("apex.koth.admin")) {
            sender.sendMessage(ChatColor.RED + "✗ No permission.");
            return false;
        }
        return true;
    }

    private String c(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private static String formatKothSecs(int seconds) {
        int s = Math.max(0, seconds);
        return (s >= 60) ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }
}
