package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.gui.ClanTopGUI;
import gg.theapex.core.gui.ClanUpgradeGUI;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.managers.ClanManager;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import java.text.SimpleDateFormat;
import java.util.Date;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

public class ClanCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final ClanManager clanManager;

    // --- APEX BRANDING ---
    private final String PRIMARY = ChatColor.GOLD.toString(); // Main Highlights
    private final String ACCENT = ChatColor.YELLOW.toString(); // Secondary Text
    private final String TEXT = ChatColor.GRAY.toString(); // Base Text
    private final String VALUE = ChatColor.WHITE.toString(); // Numbers/Names
    private final String ERROR_PREFIX = ChatColor.RED + "✖ " + ChatColor.GRAY;
    private final String SUCCESS_PREFIX = ChatColor.GREEN + "✔ " + ChatColor.GRAY;

    // Clean bars without the "strikethrough" clutter
    private final String LINE = ChatColor.DARK_GRAY + "  ⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯  ";

    public ClanCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.clanManager = plugin.getClanManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length == 0) {
            sendHelp(p);
            return true;
        }

        String sub = args[0].toLowerCase();
        Clan clan = clanManager.getClanByPlayer(p);

        // Switch to cleaner method delegation
        switch (sub) {
            case "create": handleCreate(p, args); break;
            case "disband": handleDisband(p, clan); break;
            case "invite": handleInvite(p, clan, args); break;
            case "join": handleJoin(p, args); break;
            case "leave": handleLeave(p, clan); break;
            case "kick": handleKick(p, clan, args); break;
            case "bank": handleBank(p, clan); break;
            case "deposit":
            case "d": handleDeposit(p, clan, args); break;
            case "withdraw":
            case "w": handleWithdraw(p, clan, args); break;
            case "info":
            case "who":
                handleInfo(p, args.length > 1 ? args[1] : null, clan);
                break;
            case "vault":
            case "v":
                if (checkClan(p, clan)) p.openInventory(clan.getVault());
                break;
            case "upgrade":
            case "upgrades":
                if (checkClan(p, clan)) new ClanUpgradeGUI(plugin).open(p, clan);
                break;
            case "ff":
            case "friendlyfire": handleFriendlyFire(p, clan); break;
            // ADD to switch:
            case "promote": handlePromote(p, clan, args); break;
            case "demote": handleDemote(p, clan, args); break;
            case "top":
            case "list":
                ClanTopGUI.open(p, plugin);
                break;

            default: sendHelp(p); break;
        }
        return true;
    }

    // --- COMMAND HANDLERS ---

    private void handleCreate(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan create <name>"); return; }
        if (clanManager.getClanByPlayer(p) != null) { p.sendMessage(ERROR_PREFIX + "You are already in a clan."); return; }

        String name = args[1];
        if (!name.matches("[a-zA-Z0-9]{3,10}")) {
            p.sendMessage(ERROR_PREFIX + "Name must be 3-10 alphanumeric characters.");
            return;
        }

        if (clanManager.createClan(p, name) != null) {
            p.sendMessage(SUCCESS_PREFIX + "Clan " + PRIMARY + name + TEXT + " established.");
        } else {
            p.sendMessage(ERROR_PREFIX + "Name unavailable.");
        }
    }

    private void handleInvite(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.isCaptain(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "No permission."); return; }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan invite <player>"); return; }
        if (clan.getMembers().size() >= ClanManager.MAX_MEMBERS) { p.sendMessage(ERROR_PREFIX + "Clan is full."); return; }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { p.sendMessage(ERROR_PREFIX + "Player not found."); return; }
        if (clanManager.getClanByPlayer(target) != null) { p.sendMessage(ERROR_PREFIX + "Player is already in a clan."); return; }

        clanManager.invitePlayer(target.getUniqueId(), clan);
        p.sendMessage(SUCCESS_PREFIX + "Invited " + VALUE + target.getName() + TEXT + ".");

        // Interactive JSON Message
        target.sendMessage("");
        target.sendMessage(ChatColor.DARK_GRAY + " » " + PRIMARY + ChatColor.BOLD + "CLAN INVITE");
        target.sendMessage(TEXT + "   You have been invited to " + VALUE + clan.getName());

        TextComponent acceptBtn = new TextComponent(ChatColor.GREEN + "" + ChatColor.BOLD + "   [ACCEPT]");
        acceptBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(ChatColor.GRAY + "Click to join " + clan.getName()).create()));
        acceptBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/clan join " + clan.getName()));

        target.spigot().sendMessage(acceptBtn);
        target.sendMessage("");
    }

    private void handleJoin(Player p, String[] args) {
        if (clanManager.getClanByPlayer(p) != null) {
            p.sendMessage(ERROR_PREFIX + "Leave your clan first.");
            return;
        }

        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Specify a clan name.");
            return;
        }

        Clan target = clanManager.getClanByName(args[1]);
        if (target == null || !clanManager.hasInvite(p.getUniqueId(), target)) {
            p.sendMessage(ERROR_PREFIX + "No active invite found.");
            return;
        }

        if (target.getMembers().size() >= ClanManager.MAX_MEMBERS) {
            p.sendMessage(ERROR_PREFIX + "Clan is full.");
            return;
        }

        clanManager.joinClan(p, target);

        // FIXED: Apply clan TABLIST suffix only (Bard nametag preserved)


        target.broadcast(ChatColor.DARK_GRAY + "[" + ChatColor.GREEN + "+" + ChatColor.DARK_GRAY + "] " + ACCENT + p.getName());
        p.sendMessage(SUCCESS_PREFIX + "Joined " + PRIMARY + target.getName());
    }




    private void handleInfo(Player p, String targetName, Clan selfClan) {
        Clan clan = (targetName == null) ? selfClan : clanManager.getClanByName(targetName);
        if (clan == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }

        // Calc KDR
        double kdr = (clan.getDeaths() == 0) ? clan.getKills() : (double) clan.getKills() / clan.getDeaths();
        String kdrStr = String.format("%.2f", kdr);

        p.sendMessage(LINE);

        // Centered Header (Approximation)
        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + clan.getName().toUpperCase() + ChatColor.DARK_GRAY + " ┃ " + VALUE + clan.getMembers().size() + "/" + ClanManager.MAX_MEMBERS);
        p.sendMessage("");

        // Stats Grid - Added Balance Row
        p.sendMessage(TEXT + "  Points: " + ChatColor.GOLD + clan.getPoints() + TEXT + "  Kills: " + VALUE + clan.getKills() + TEXT + "  KDR: " + VALUE + kdrStr);
        p.sendMessage(TEXT + "  Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", clan.getBalance()));
        p.sendMessage(TEXT + "  Vault: " + ACCENT + "Lvl " + clan.getVaultLevel() + TEXT + "  Bard: " + ACCENT + "Lvl " + clan.getBardLevel());
        p.sendMessage("");
        p.sendMessage(TEXT + "  Clan Members:");

        // Advanced Sorting (Leader -> Captain -> Member) & Online check
        List<UUID> sortedMembers = new ArrayList<>(clan.getMembers().keySet());
        sortedMembers.sort((id1, id2) -> {
            int w1 = getWeight(clan, id1);
            int w2 = getWeight(clan, id2);
            return Integer.compare(w2, w1); // Descending
        });

        StringBuilder roster = new StringBuilder();
        for (UUID id : sortedMembers) {

            Player online = Bukkit.getPlayer(id);
            boolean isOnline = online != null && online.isOnline();

            String name = clan.getCachedMemberName(id);
            if (name == null) name = "Unknown";

            String roleColor = clan.isLeader(id) ? ChatColor.GOLD + "**"
                    : (clan.isCaptain(id) ? ChatColor.YELLOW + "*" : ChatColor.GRAY + "");

            String statusColor = isOnline ? ChatColor.GREEN + "●" : ChatColor.RED + "●";

            roster.append(statusColor).append(" ").append(roleColor).append(name).append(ChatColor.RESET).append(" ");
        }

        p.sendMessage("  " + roster.toString());
        p.sendMessage(LINE);
    }


    // ADD handlers:
    private void handlePromote(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan) || !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan promote <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null || clan.isCaptain(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Not a valid member.");
            return;
        }

        clan.setRank(targetId, "CAPTAIN");
        clanManager.saveClan(clan);
        clan.broadcast(SUCCESS_PREFIX + Bukkit.getOfflinePlayer(targetId).getName() + " promoted to Captain!");
    }

    private void handleDemote(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan) || !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan demote <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null || !clan.isCaptain(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Not a captain.");
            return;
        }

        clan.setRank(targetId, "MEMBER");
        clanManager.saveClan(clan);
        clan.broadcast(SUCCESS_PREFIX + Bukkit.getOfflinePlayer(targetId).getName() + " demoted to Member.");
    }


    // --- UTILS ---

    private void handleFriendlyFire(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }

        clan.setFriendlyFire(!clan.isFriendlyFire());
        clanManager.saveClan(clan);

        String status = clan.isFriendlyFire() ? ChatColor.RED + "ENABLED" : ChatColor.GREEN + "DISABLED";
        clan.broadcast(SUCCESS_PREFIX + "Friendly Fire: " + status);
        p.sendMessage(SUCCESS_PREFIX + "Friendly Fire toggled " + status.toLowerCase() + ".");
    }

    private void handleDisband(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "Leader only."); return; }
        clan.broadcast(ChatColor.RED + "Clan disbanded by " + p.getName());
        clanManager.disbandClan(clan);
    }

    // FIX handleLeave method
    private void handleLeave(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Disband the clan instead.");
            return;
        }

        // USE MANAGER (Fixes Cache/Update issue)
        clanManager.leaveClan(p, clan);

        // Clear tablist clan suffix (nametag Bard suffix preserved if active)

    }

    // FIX handleKick method
    private void handleKick(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.isCaptain(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "No permission.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan kick <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null) {
            p.sendMessage(ERROR_PREFIX + "Member not found.");
            return;
        }

        // Permission checks...
        if (clan.isLeader(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick leader.");
            return;
        }
        if (clan.isCaptain(targetId) && !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick captain.");
            return;
        }

        // USE MANAGER (Fixes Cache/Update issue)
        clanManager.kickMember(targetId, clan);

        // Clear kicked player's tablist clan suffix if online
        Player target = Bukkit.getPlayer(targetId);
        if (target != null && target.isOnline()) {

        }

        p.sendMessage(SUCCESS_PREFIX + "Player kicked.");
    }


    private void handleBank(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;

        p.sendMessage(LINE);
        p.sendMessage(" " + PRIMARY + ChatColor.BOLD + clan.getName().toUpperCase() + " BANK");
        p.sendMessage("");
        p.sendMessage(TEXT + " Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", clan.getBalance())); // ✅ FIXED
        p.sendMessage("");
        p.sendMessage(TEXT + " " + ChatColor.UNDERLINE + "Recent Transactions");

        if (clan.getLogs() == null || clan.getLogs().isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No transactions found.");
        } else {
            List<String> logs = new ArrayList<>(clan.getLogs());
            Collections.reverse(logs); // Newest first
            logs.stream().limit(10).forEach(log -> p.sendMessage(" " + log));
        }
        p.sendMessage(LINE);
    }
    private void handleDeposit(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan deposit <amount>"); return; }

        Double amount = parseAmount(args[1]);
        if (amount == null || amount <= 0) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

        if (plugin.getEconomy().getBalance(p) < amount) {
            p.sendMessage(ERROR_PREFIX + "Insufficient funds.");
            return;
        }

        plugin.getEconomy().withdrawPlayer(p, amount);
        clan.deposit(amount, p.getName());
        clanManager.saveClan(clan);

        p.sendMessage(SUCCESS_PREFIX + "Deposited " + ChatColor.GREEN + "$" + amount);
    }

    private void handleWithdraw(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.isCaptain(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "Captains only."); return; }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan withdraw <amount>"); return; }

        Double amount = parseAmount(args[1]);
        if (amount == null || amount <= 0) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

        if (clan.getBalance() < amount) { // ✅ FIXED
            p.sendMessage(ERROR_PREFIX + "Clan does not have enough funds.");
            return;
        }

        if (clan.withdraw(amount, p.getName())) { // ✅ Uses balance
            plugin.getEconomy().depositPlayer(p, amount);
            clanManager.saveClan(clan);
            p.sendMessage(SUCCESS_PREFIX + "Withdrew " + ChatColor.RED + "$" + amount);
        }
    }

    private Double parseAmount(String str) {
        try { return Double.parseDouble(str); } catch (NumberFormatException e) { return null; }
    }


    private void sendHelp(Player p) {
        p.sendMessage(LINE);
        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + "CLAN COMMANDS");
        p.sendMessage("");
        sendJsonHover(p, "/clan create <name>", "Start new clan");
        sendJsonHover(p, "/clan invite <player>", "Invite member");
        sendJsonHover(p, "/clan join <clan>", "Accept invite");
        sendJsonHover(p, "/clan promote/demote", "Manage captains");
        sendJsonHover(p, "/clan ff", "Toggle friendly fire");
        sendJsonHover(p, "/clan bank", "View clan balance");
        sendJsonHover(p, "/clan info", "View stats/roster");
        sendJsonHover(p, "/clan top", "Leaderboard");
        p.sendMessage(LINE);
    }

    // Helper for interactive help menu
    private void sendJsonHover(Player p, String usage, String desc) {
        TextComponent msg = new TextComponent(ACCENT + usage + ChatColor.DARK_GRAY + " - " + TEXT + desc);
        msg.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, usage.split(" ")[0] + " " + usage.split(" ")[1]));
        msg.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(ChatColor.YELLOW + "Click to auto-fill").create()));
        p.spigot().sendMessage(msg);
    }

    private boolean checkClan(Player p, Clan clan) {
        if (clan == null) { p.sendMessage(ERROR_PREFIX + "You are not in a clan."); return false; }
        return true;
    }

    private int getWeight(Clan c, UUID id) {
        if (c.isLeader(id)) return 3;
        if (c.isCaptain(id)) return 2;
        return 1;
    }

    private UUID getMemberByName(Clan clan, String name) {
        for (UUID id : clan.getMembers().keySet()) {
            // Optim: Try to match online players first to avoid disk IO on OfflinePlayer
            Player online = Bukkit.getPlayer(id);
            if (online != null && online.getName().equalsIgnoreCase(name)) return id;
            if (Bukkit.getOfflinePlayer(id).getName().equalsIgnoreCase(name)) return id;
        }
        return null;
    }
}
