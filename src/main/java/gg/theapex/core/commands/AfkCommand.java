package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class AfkCommand implements CommandExecutor {

    private final ApexCore plugin;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    public AfkCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length > 0 && (args[0].equalsIgnoreCase("rewards") || args[0].equalsIgnoreCase("reward"))) {
            sendRewardsInfo(player);
            return true;
        }

        Location afkWarp = plugin.getWarpManager().getWarp("afkpool");
        if (afkWarp == null) afkWarp = plugin.getWarpManager().getWarp("afk");

        if (afkWarp == null) {
            player.sendMessage(ChatUtil.color("&c&lERROR &8» &7AFK warp is not configured."));
            return true;
        }

        plugin.getWarpManager().teleportWithWarmup(player, afkWarp, "afkpool");
        return true;
    }

    private void sendRewardsInfo(Player player) {
        int rewardMinutes = Math.max(1, plugin.getConfig().getInt("afk-pool.reward-minutes", 120));
        int maxDaily = Math.max(1, plugin.getConfig().getInt("afk-pool.max-daily-claims", 2));
        int hourlyXp = Math.max(0, plugin.getConfig().getInt("afk-pool.hourly-progression-xp", 12));

        int usedToday = 0;
        PlayerData data = plugin.getPlayerDataManager() != null ? plugin.getPlayerDataManager().getData(player) : null;
        if (data != null) {
            String today = LocalDate.now().format(DAY_FMT);
            if (today.equals(data.getAfkPoolRewardDay())) {
                usedToday = Math.max(0, data.getAfkPoolRewardsToday());
            }
        }
        int remaining = Math.max(0, maxDaily - usedToday);

        double moneyMin = plugin.getConfig().getDouble("afk-pool.rewards.money-min", 100);
        double moneyMax = plugin.getConfig().getDouble("afk-pool.rewards.money-max", 200);

        player.sendMessage(ChatUtil.color("&6&lAFK POOL &8» &7Rewards info"));
        player.sendMessage(ChatUtil.color(" &8• &7Time required: &e" + rewardMinutes + "m"));
        player.sendMessage(ChatUtil.color(" &8• &7Daily claims: &e" + usedToday + "&7/&e" + maxDaily + " &8(&a" + remaining + " left&8)"));
        player.sendMessage(ChatUtil.color(" &8• &7Base money: &a$" + String.format("%,.0f", moneyMin)
                + " &7to &a$" + String.format("%,.0f", moneyMax)));
        player.sendMessage(ChatUtil.color(" &8• &7Hourly AFK XP (while in pool): &a+" + hourlyXp));

        List<Map<?, ?>> extras = plugin.getConfig().getMapList("afk-pool.rewards.extras");
        if (!extras.isEmpty()) {
            player.sendMessage(ChatUtil.color(" &8• &7Possible bonus drops:"));
            for (Map<?, ?> entry : extras) {
                String type = entry.get("type") instanceof String ? (String) entry.get("type") : "";
                double chance = entry.get("chance") instanceof Number ? ((Number) entry.get("chance")).doubleValue() * 100.0 : 0.0;
                int amount = entry.get("amount") instanceof Number ? ((Number) entry.get("amount")).intValue() : 1;
                if ("crate-key".equalsIgnoreCase(type)) {
                    String crate = entry.get("crate") instanceof String ? (String) entry.get("crate") : "vote";
                    player.sendMessage(ChatUtil.color("   &8- &e" + amount + "x " + crate + " key &8(&f" + String.format("%.0f", chance) + "%&8)"));
                } else if ("item".equalsIgnoreCase(type)) {
                    String material = entry.get("material") instanceof String ? (String) entry.get("material") : "item";
                    player.sendMessage(ChatUtil.color("   &8- &e" + amount + "x " + material + " &8(&f" + String.format("%.0f", chance) + "%&8)"));
                }
            }
        }

        player.sendMessage(ChatUtil.color(" &8• &7Use &e/afk &7to warp to the pool."));
    }
}
