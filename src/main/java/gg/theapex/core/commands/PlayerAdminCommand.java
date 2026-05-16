package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * TheArchon/InvadedLands-style admin player-manipulation command.
 * {@code /player <target> <action> [args...]}
 */
public class PlayerAdminCommand implements CommandExecutor {

    private final ApexCore plugin;

    public PlayerAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 2) {
            sendHelp(sender);
            return true;
        }

        String targetName = args[0];
        Player target = Bukkit.getPlayer(targetName);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cis not online."));
            return true;
        }

        String action = args[1].toLowerCase();
        switch (action) {
            case "setlevel":
            case "level":
                return handleSetLevel(sender, target, args);
            case "setxp":
            case "xp":
                return handleSetXp(sender, target, args);
            case "setbalance":
            case "balance":
            case "setbal":
            case "bal":
                return handleSetBalance(sender, target, args);
            case "addmoney":
            case "give":
                return handleAddMoney(sender, target, args);
            case "takemoney":
            case "take":
                return handleTakeMoney(sender, target, args);
            case "clearinv":
            case "clearinventory":
                return handleClearInventory(sender, target);
            case "clearenderchest":
            case "clearec":
                return handleClearEnderChest(sender, target);
            case "heal":
                return handleHeal(sender, target);
            case "feed":
                return handleFeed(sender, target);
            case "kill":
                return handleKill(sender, target);
            case "setkills":
                return handleSetKills(sender, target, args);
            case "setdeaths":
                return handleSetDeaths(sender, target, args);
            case "resetstats":
                return handleResetStats(sender, target);
            case "info":
            case "stats":
                return handleInfo(sender, target);
            default:
                sender.sendMessage(ChatUtil.color("&cUnknown action: &f" + action));
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lAPEX ADMIN &8» &fPlayer Management"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setlevel <amount> &7- Set profile level"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setxp <amount> &7- Set profile XP"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setbalance <amount> &7- Set economy balance"));
        sender.sendMessage(ChatUtil.color("&e/player <target> addmoney <amount> &7- Give money"));
        sender.sendMessage(ChatUtil.color("&e/player <target> takemoney <amount> &7- Take money"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setkills <amount> &7- Set kill count"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setdeaths <amount> &7- Set death count"));
        sender.sendMessage(ChatUtil.color("&e/player <target> resetstats &7- Reset PvP stats to 0"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearinv &7- Clear inventory"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearec &7- Clear ender chest"));
        sender.sendMessage(ChatUtil.color("&e/player <target> heal &7- Full health + hunger"));
        sender.sendMessage(ChatUtil.color("&e/player <target> feed &7- Full hunger"));
        sender.sendMessage(ChatUtil.color("&e/player <target> kill &7- Instantly kill"));
        sender.sendMessage(ChatUtil.color("&e/player <target> info &7- Show player stats"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    private boolean handleSetLevel(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setlevel <amount>"));
            return true;
        }
        try {
            int level = Integer.parseInt(args[2]);
            if (level < 1) level = 1;
            if (level > 10000) level = 10000;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            int targetXp = (level - 1) * 1000;
            data.setProfileXp(targetXp);
            plugin.getPlayerDataManager().applyPrestigeAttributes(target);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &alevel to &f" + level +
                    " &8(&f" + targetXp + " XP&8)"));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your profile level was set to &f" + level + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetXp(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setxp <amount>"));
            return true;
        }
        try {
            int xp = Integer.parseInt(args[2]);
            if (xp < 0) xp = 0;
            if (xp > 10_000_000) xp = 10_000_000;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            data.setProfileXp(xp);
            plugin.getPlayerDataManager().applyPrestigeAttributes(target);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            int level = data.getProfileLevel();
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &aXP to &f" + xp +
                    " &8(&fLevel " + level + "&8)"));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your profile XP was set to &f" + xp + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetBalance(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setbalance <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount < 0) amount = 0;

            double current = plugin.getEconomyManager().getBalance(target);
            if (amount > current) {
                plugin.getEconomyManager().deposit(target, amount - current);
            } else if (amount < current) {
                plugin.getEconomyManager().withdraw(target, current - amount);
            }

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &abalance to &f$" +
                    String.format("%,.2f", amount)));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your balance was set to &a$" +
                    String.format("%,.2f", amount) + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleAddMoney(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> addmoney <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount <= 0) {
                sender.sendMessage(ChatUtil.color("&cAmount must be positive."));
                return true;
            }

            plugin.getEconomyManager().deposit(target, amount);

            sender.sendMessage(ChatUtil.color("&aGave &f" + target.getName() + " &a$" +
                    String.format("%,.2f", amount)));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7You received &a$" +
                    String.format("%,.2f", amount) + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleTakeMoney(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> takemoney <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount <= 0) {
                sender.sendMessage(ChatUtil.color("&cAmount must be positive."));
                return true;
            }

            plugin.getEconomyManager().withdraw(target, amount);

            sender.sendMessage(ChatUtil.color("&aTook &f$" + String.format("%,.2f", amount) +
                    " &afrom &f" + target.getName()));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYou lost &f$" +
                    String.format("%,.2f", amount) + "&c."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleClearInventory(CommandSender sender, Player target) {
        target.getInventory().clear();
        target.getInventory().setArmorContents(null);
        target.updateInventory();
        sender.sendMessage(ChatUtil.color("&aCleared &f" + target.getName() + "'s &ainventory."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour inventory was cleared."));
        return true;
    }

    private boolean handleClearEnderChest(CommandSender sender, Player target) {
        target.getEnderChest().clear();
        sender.sendMessage(ChatUtil.color("&aCleared &f" + target.getName() + "'s &aender chest."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour ender chest was cleared."));
        return true;
    }

    private boolean handleHeal(CommandSender sender, Player target) {
        target.setHealth(target.getMaxHealth());
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.setFireTicks(0);
        for (org.bukkit.potion.PotionEffect effect : target.getActivePotionEffects()) {
            target.removePotionEffect(effect.getType());
        }
        sender.sendMessage(ChatUtil.color("&aHealed &f" + target.getName() + "&a."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &aYou were healed."));
        return true;
    }

    private boolean handleFeed(CommandSender sender, Player target) {
        target.setFoodLevel(20);
        target.setSaturation(20f);
        sender.sendMessage(ChatUtil.color("&aFed &f" + target.getName() + "&a."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &aYou were fed."));
        return true;
    }

    private boolean handleKill(CommandSender sender, Player target) {
        target.setHealth(0);
        sender.sendMessage(ChatUtil.color("&aKilled &f" + target.getName() + "&a."));
        return true;
    }

    private boolean handleSetKills(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setkills <amount>"));
            return true;
        }
        try {
            int amount = Integer.parseInt(args[2]);
            if (amount < 0) amount = 0;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            data.setKills(amount);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &akills to &f" + amount));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your kill count was set to &f" + amount + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetDeaths(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setdeaths <amount>"));
            return true;
        }
        try {
            int amount = Integer.parseInt(args[2]);
            if (amount < 0) amount = 0;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            data.setDeaths(amount);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &adeaths to &f" + amount));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your death count was set to &f" + amount + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleResetStats(CommandSender sender, Player target) {
        PlayerData data = plugin.getPlayerDataManager().getData(target);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
            return true;
        }

        data.setKills(0);
        data.setDeaths(0);
        data.setCurrentStreak(0);
        data.setBestStreak(0);
        plugin.getPlayerDataManager().saveData(target.getUniqueId());

        sender.sendMessage(ChatUtil.color("&aReset &f" + target.getName() + "'s &aPvP stats."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour PvP stats were reset."));
        return true;
    }

    private boolean handleInfo(CommandSender sender, Player target) {
        PlayerData data = plugin.getPlayerDataManager().getData(target);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
            return true;
        }

        double balance = plugin.getEconomyManager().getBalance(target);
        int profileXp = data.getProfileXp();
        int profileLevel = data.getProfileLevel();
        int kills = data.getKills();
        int deaths = data.getDeaths();
        int streak = data.getCurrentStreak();
        int bestStreak = data.getBestStreak();
        double kd = deaths == 0 ? kills : (double) kills / deaths;
        double dmgBonus = data.getPrestigeDamageBonus();
        double hpBonus = data.getPrestigeHealthBonusHearts();

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lPLAYER INFO &8» &f" + target.getName()));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&7Balance: &a$" + String.format("%,.2f", balance)));
        sender.sendMessage(ChatUtil.color("&7Profile: &fLevel " + profileLevel + " &8(&f" + profileXp + " XP&8)"));
        sender.sendMessage(ChatUtil.color("&7Prestige: &e+" + String.format("%.1f", dmgBonus) + " dmg &8| &c+" +
                String.format("%.1f", hpBonus) + " ❤"));
        sender.sendMessage(ChatUtil.color("&7Stats: &c" + kills + " &7kills &8| &7" + deaths + " deaths &8| &e" +
                String.format("%.2f", kd) + " KD"));
        sender.sendMessage(ChatUtil.color("&7Streak: &6" + streak + " &8(&fbest: &6" + bestStreak + "&8)"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        return true;
    }
}
