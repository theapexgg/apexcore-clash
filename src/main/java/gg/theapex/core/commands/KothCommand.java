package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.gui.KothGUI; // Import the GUI
import gg.theapex.core.managers.KothManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player; // Needed for GUI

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

        // --- 1. DEFAULT BEHAVIOR (/koth) ---
        if (args.length == 0) {
            if (sender instanceof Player) {
                // Open GUI for players
                new KothGUI(plugin).open((Player) sender);
            } else {
                // Console fallback
                sendInfo(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help":
            case "info":
                // Explicitly ask for text info
                sendInfo(sender);
                break;

            case "gui": // Alternative way to open GUI
                if (sender instanceof Player) new KothGUI(plugin).open((Player) sender);
                break;

            case "schedule":
                sendSchedule(sender);
                break;

            case "start":
                if (!checkPerm(sender)) return true;
                plugin.getKothManager().startKoth();
                sender.sendMessage(ChatColor.GREEN + "✓ Force started KoTH!");
                break;

            case "stop":
                if (!checkPerm(sender)) return true;
                plugin.getKothManager().stopKoth();
                plugin.getEventManager().stopEvent();
                sender.sendMessage(ChatColor.RED + "✗ Stopped active KoTH.");
                break;

            case "setregion":
                if (!checkPerm(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Usage: /koth setregion <region>");
                    return true;
                }
                plugin.getKothManager().setKothRegion(args[1]);
                sender.sendMessage(ChatColor.GREEN + "✓ KoTH region set to: " + args[1]);
                break;

            case "next":
                sendNextKoth(sender);
                break;

            default:
                sender.sendMessage(ChatColor.RED + "Unknown command. Try /koth help");
                break;
        }

        return true;
    }

    // =========================================================================
    //                            SUBCOMMANDS (Unchanged Logic)
    // =========================================================================

    private void sendInfo(CommandSender sender) {
        sender.sendMessage(c("&8&m-----------------------------"));
        sender.sendMessage(c("&6&lTHE APEX &8» &eKoTH Info"));

        GameEvent event = plugin.getEventManager().getCurrentEvent();

        if (event != null && event instanceof KothEvent) {
            KothEvent koth = (KothEvent) event;
            sender.sendMessage(c(" &7Status: &a&lACTIVE"));
            sender.sendMessage(c(" &7Location: &f" + koth.getName()));

            String capper = (koth.getCapper() != null) ? "&c" + koth.getCapper().getName() : "&7None";
            sender.sendMessage(c(" &7Capper: " + capper));

            int timeLeft = koth.getTimer();
            String timeStr = formatTime(timeLeft);
            sender.sendMessage(c(" &7Time Left: &f" + timeStr));
        } else {
            sender.sendMessage(c(" &7Status: &cInactive"));
            sender.sendMessage(c(" &7Next Event: &f" + getNextScheduledKoth()));
        }

        sender.sendMessage(c(""));
        sender.sendMessage(c(" &7Type &f/koth gui &7to open menu."));
        sender.sendMessage(c("&8&m-----------------------------"));
    }

    private void sendSchedule(CommandSender sender) {
        KothManager manager = plugin.getKothManager();
        List<KothManager.KothSchedule> schedules = manager.getSchedules();

        sender.sendMessage(c("&8&m-----------------------------"));
        sender.sendMessage(c("&eKoTH Schedule (CET)"));
        sender.sendMessage(c(""));

        if (schedules.isEmpty()) {
            sender.sendMessage(c(" &7No schedules configured."));
        } else {
            schedules.stream()
                    .sorted((a, b) -> a.getTime().compareTo(b.getTime()))
                    .forEach(schedule -> {
                        String time = schedule.getTime().format(DateTimeFormatter.ofPattern("HH:mm"));
                        String days = getDayDisplay(schedule);
                        sender.sendMessage(c(" &6• &f" + time + " &7- " + days));
                    });
        }
        sender.sendMessage(c("&8&m-----------------------------"));
    }

    private void sendNextKoth(CommandSender sender) {
        sender.sendMessage(c("&6&lKoTH &8» &7Next event: &f" + getNextScheduledKoth()));
    }

    // =========================================================================
    //                              HELPERS
    // =========================================================================

    private String getNextScheduledKoth() {
        List<KothManager.KothSchedule> schedules = plugin.getKothManager().getSchedules();
        if (schedules.isEmpty()) return "No schedules";

        LocalTime now = LocalTime.now();
        LocalTime nextTime = schedules.stream()
                .map(KothManager.KothSchedule::getTime)
                .filter(time -> time.isAfter(now))
                .sorted()
                .findFirst()
                .orElse(schedules.stream()
                        .map(KothManager.KothSchedule::getTime)
                        .sorted()
                        .findFirst()
                        .orElse(null));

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
        return schedule.getDays().stream()
                .map(day -> day.toString().substring(0, 3))
                .collect(Collectors.joining(", "));
    }

    private String formatTime(int seconds) {
        int mins = seconds / 60;
        int secs = seconds % 60;
        return mins + "m " + secs + "s";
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
}
