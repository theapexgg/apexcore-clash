package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.data.Clan;
import gg.theapex.core.gui.ClanAdminGUI;
import gg.theapex.core.gui.ClanPointHistoryGUI;
import gg.theapex.core.gui.ClanTopGUI;
import gg.theapex.core.gui.ClanUpgradeGUI;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.utils.LogUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.*;

public class ClanCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final ClanManager clanManager;

    private final String PRIMARY = ChatColor.GOLD.toString();
    private final String ACCENT = ChatColor.YELLOW.toString();
    private final String TEXT = ChatColor.GRAY.toString();
    private final String VALUE = ChatColor.WHITE.toString();
    private final String ERROR_PREFIX = ChatColor.RED + "✖ " + ChatColor.GRAY;
    private final String SUCCESS_PREFIX = ChatColor.GREEN + "✔ " + ChatColor.GRAY;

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
            case "promote": handlePromote(p, clan, args); break;
            case "demote": handleDemote(p, clan, args); break;
            case "chat":
            case "c": handleChat(p, clan, args); break;
            case "top":
            case "list":
                ClanTopGUI.open(p);
                break;
            case "admin":
                handleAdmin(p, args);
                break;

            default: sendHelp(p); break;
        }
        return true;
    }

    private void handleAdmin(Player p, String[] args) {
        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ERROR_PREFIX + "No permission.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(LINE);
            p.sendMessage("         " + ChatColor.RED + ChatColor.BOLD + "CLAN ADMIN COMMANDS");
            p.sendMessage("");
            p.sendMessage(ACCENT + "/clan admin inspect <clan>");
            p.sendMessage(ACCENT + "/clan admin list [page]");
            p.sendMessage(ACCENT + "/clan admin history <clan> [page|filter <source>]");
            p.sendMessage(ACCENT + "/clan admin summary <clan>");
            p.sendMessage(ACCENT + "/clan admin bank <clan> [add/remove/set <amount>]");
            p.sendMessage(ACCENT + "/clan admin forcejoin <player> <clan>");
            p.sendMessage(ACCENT + "/clan admin forcekick <player>");
            p.sendMessage(ACCENT + "/clan admin disband <clan>");
            p.sendMessage(ACCENT + "/clan admin points <clan> <add/remove/set> <amount>");
            p.sendMessage(ACCENT + "/clan admin vault <clan>");
            p.sendMessage("");
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "STRIKES SYSTEM:");
            p.sendMessage(ACCENT + "/clan admin strike <clan> <reason>");
            p.sendMessage(ACCENT + "/clan admin removestrike <clan>");
            p.sendMessage(ACCENT + "/clan admin clearstrikes <clan>");
            p.sendMessage(ACCENT + "/clan admin strikeinfo <clan>");
            p.sendMessage(LINE);
            return;
        }

        String action = args[1].toLowerCase();

       
        if (action.equals("inspect")) {
            if (args.length < 3) { p.sendMessage(ChatColor.GRAY + "Usage: /clan admin inspect <clanName>"); return; }
            Clan c = plugin.getClanManager().getClanByName(args[2]);
            if (c == null) { p.sendMessage(ChatColor.RED + "Clan not found."); return; }
            new ClanAdminGUI(plugin).open(p, c);
            return;
        }

        if (action.equals("list")) {
            handleAdminList(p, args);
            return;
        }

        if (action.equals("history")) {
            handleAdminHistory(p, args);
            return;
        }

        if (action.equals("summary")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin summary <clan>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }
            handleAdminSummary(p, c);
            return;
        }

        if (action.equals("bank")) {
            handleAdminBank(p, args);
            return;
        }

        if (action.equals("forcejoin")) {
            if (args.length < 4) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin forcejoin <player> <clan>"); return; }
            Player t = Bukkit.getPlayer(args[2]);
            if (t == null) { p.sendMessage(ERROR_PREFIX + "Player offline."); return; }
            Clan c = clanManager.getClanByName(args[3]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }

            if (clanManager.getClanByPlayer(t) != null) clanManager.leaveClan(t, clanManager.getClanByPlayer(t));
            clanManager.joinClan(t, c);
            LogUtil.logAdminAction(p.getName(), "clan forcejoin", t.getName() + " -> " + c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Forced " + t.getName() + " into " + c.getName());
        }
        else if (action.equals("forcekick")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin forcekick <player>"); return; }
            Player t = Bukkit.getPlayer(args[2]);
            if (t == null) { p.sendMessage(ERROR_PREFIX + "Player offline."); return; }
            Clan c = clanManager.getClanByPlayer(t);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Player is not in a clan."); return; }

            clanManager.kickMember(t.getUniqueId(), c);
            LogUtil.logAdminAction(p.getName(), "clan forcekick", t.getName() + " from " + c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Force-kicked " + t.getName() + " from " + c.getName());
        }
        else if (action.equals("disband")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin disband <clan>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }

            clanManager.disbandClan(c);
            LogUtil.logAdminAction(p.getName(), "clan disband", c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Admin force-disbanded clan " + c.getName());
        }
        else if (action.equals("points")) {
            if (args.length < 5) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin points <clan> <add/remove/set> <amount>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }

            double amount;
            try { amount = Double.parseDouble(args[4]); } catch (Exception e) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

            String op = args[3].toLowerCase();
            double delta;
            String source;
            if (op.equals("add")) {
                delta = amount;
                source = "admin-add";
            } else if (op.equals("remove")) {
                delta = -amount;
                source = "admin-remove";
            } else if (op.equals("set")) {
                delta = amount - c.getPoints();
                source = "admin-set";
            } else {
                p.sendMessage(ERROR_PREFIX + "Use add, remove, or set.");
                return;
            }

            clanManager.modifyCompetitivePoints(c, delta, false, source, p.getName(), op + " " + amount);
            LogUtil.logAdminAction(p.getName(), "clan points " + op, c.getName() + " -> " + c.getPoints());
            p.sendMessage(SUCCESS_PREFIX + c.getName() + " points updated to " + c.getPoints());
        }
         else if (action.equals("vault")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /clan admin vault <clan>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Clan not found."); return; }
            p.openInventory(c.getVault());
            LogUtil.logAdminAction(p.getName(), "clan vault open", c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Silently opened " + c.getName() + "'s vault.");
        } else if (action.equalsIgnoreCase("strike")) {
            if (args.length < 4) {
                p.sendMessage(ERROR_PREFIX + "Usage: /clan admin strike <clan> <reason>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Clan not found.");
                return;
            }

            // Build reason string
            StringBuilder reasonBuilder = new StringBuilder();
            for (int i = 3; i < args.length; i++) {
                reasonBuilder.append(args[i]);
                if (i < args.length - 1) reasonBuilder.append(" ");
            }
            String reason = reasonBuilder.toString();

            c.addStrike(reason, p.getName());
            int currentStrikes = c.getStrikes();
            int strikeMax = clanManager.getStrikeMax();
            int disbandAt = clanManager.getStrikeDisbandAt();

            clanManager.broadcastStrike(c, reason, currentStrikes, p.getName());

            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "⚠ CLAN STRIKE RECEIVED ⚠");
                member.sendMessage(ChatColor.RED + "Your clan has received a strike from " + p.getName() + ".");
                member.sendMessage(ChatColor.RED + "Reason: " + ChatColor.GRAY + reason);
                member.sendMessage(ChatColor.RED + "Current Strikes: " + ChatColor.YELLOW + currentStrikes + "/" + strikeMax);
                if (currentStrikes >= disbandAt) {
                    member.sendMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "YOUR CLAN IS BEING DISBANDED.");
                }
                member.playSound(member.getLocation(), org.bukkit.Sound.WITHER_DEATH, 1f, 1f);
            }

            p.sendMessage(SUCCESS_PREFIX + "Issued strike to " + c.getName() + ". They now have " + currentStrikes + " strikes.");
            LogUtil.logAdminAction(p.getName(), "clan strike", c.getName() + " (" + reason + ")");

            if (currentStrikes >= disbandAt) {
                Bukkit.broadcastMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD + "⚠ " + ChatColor.RED +
                        "Clan " + c.getName() + " has been forcefully disbanded for reaching " + disbandAt + " strikes!");
                clanManager.disbandClan(c);
                return;
            }

            int penaltyPercent = clanManager.getStrikePenaltyPercent(currentStrikes);
            double penalty = clanManager.applyStrikePointPenalty(c, currentStrikes);
            if (penalty > 0) {
                p.sendMessage(SUCCESS_PREFIX + "Strike " + currentStrikes + " Penalty: Deducted "
                        + String.format("%.0f", penalty) + " points (" + penaltyPercent + "%).");
            }

            clanManager.saveClan(c);
        }
        else if (action.equalsIgnoreCase("removestrike")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /clan admin removestrike <clan>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Clan not found.");
                return;
            }

            if (c.getStrikes() == 0) {
                p.sendMessage(ERROR_PREFIX + "Clan has no strikes.");
                return;
            }

            c.removeLastStrike();
            clanManager.saveClan(c);

            p.sendMessage(SUCCESS_PREFIX + "Removed one strike from " + c.getName() + ". They now have " + c.getStrikes() + " strikes.");
            LogUtil.logAdminAction(p.getName(), "clan removestrike", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "✔ A strike has been removed from your clan by " + p.getName() + ".");
                member.sendMessage(ChatColor.GRAY + "Current Strikes: " + ChatColor.YELLOW + c.getStrikes() + "/3");
            }
        }
        else if (action.equalsIgnoreCase("clearstrikes")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /clan admin clearstrikes <clan>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Clan not found.");
                return;
            }

            int oldStrikes = c.getStrikes();
            c.clearStrikes();
            clanManager.saveClan(c);

            p.sendMessage(SUCCESS_PREFIX + "Cleared all " + oldStrikes + " strikes from " + c.getName() + ".");
            LogUtil.logAdminAction(p.getName(), "clan clearstrikes", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "✔ All strikes have been cleared from your clan by " + p.getName() + ".");
            }
        }
        else if (action.equalsIgnoreCase("strikeinfo")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /clan admin strikeinfo <clan>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Clan not found.");
                return;
            }

            p.sendMessage(LINE);
            p.sendMessage("         " + ChatColor.RED + ChatColor.BOLD + c.getName().toUpperCase() + " STRIKES");
            p.sendMessage("");
            p.sendMessage(TEXT + "  Current Strikes: " + (c.getStrikes() >= 2 ? ChatColor.RED : ChatColor.YELLOW) + c.getStrikes() + "/3");
            p.sendMessage("");

            if (c.getStrikeRecords().isEmpty()) {
                p.sendMessage(ChatColor.GRAY + "  No strike history.");
            } else {
                p.sendMessage(TEXT + "  Strike History:");
                java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("MM/dd HH:mm");
                for (String record : c.getStrikeRecords()) {
                    try {
                        String[] parts = Clan.parseStrikeRecord(record);
                        if (parts == null) {
                            p.sendMessage(ChatColor.GRAY + "  [Invalid Record]");
                            continue;
                        }
                        long timestamp = Long.parseLong(parts[0]);
                        String admin = parts[1];
                        String reason = parts.length > 2 ? parts[2] : "No reason";
                        String date = dateFormat.format(new java.util.Date(timestamp));
                        p.sendMessage(ChatColor.GRAY + "  [" + date + "] " + ChatColor.YELLOW + admin + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + reason);
                    } catch (Exception e) {
                        p.sendMessage(ChatColor.GRAY + "  [Invalid Record]");
                    }
                }
            }
            p.sendMessage(LINE);
        }

    }

    private void handleCreate(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan create <name>"); return; }
        if (clanManager.getClanByPlayer(p) != null) { p.sendMessage(ERROR_PREFIX + "You are already in a clan."); return; }

        String name = args[1];
        if (!name.matches("[a-zA-Z0-9]{3,10}")) {
            p.sendMessage(ERROR_PREFIX + "Name must be 3-10 alphanumeric characters.");
            return;
        }

        if (clanManager.createClan(p, name) != null) {
            p.sendMessage("");
            p.sendMessage(ChatColor.DARK_GRAY + "        " + ChatColor.GOLD + ChatColor.BOLD + "CLAN CREATED");
            p.sendMessage(ChatColor.GRAY + "  You are now the leader of " + ChatColor.GOLD + ChatColor.BOLD + name.toUpperCase());
            p.sendMessage("");
        } else {
            p.sendMessage(ERROR_PREFIX + "Name unavailable.");
        }
    }

    private void handleInvite(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.isCaptain(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "No permission."); return; }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /clan invite <player>"); return; }
        if (clan.getMembers().size() >= clan.getMaxMembers()) { p.sendMessage(ERROR_PREFIX + "Clan is full."); return; }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { p.sendMessage(ERROR_PREFIX + "Player not found."); return; }
        if (clanManager.getClanByPlayer(target) != null) { p.sendMessage(ERROR_PREFIX + "Player is already in a clan."); return; }

        clanManager.invitePlayer(target.getUniqueId(), clan);
        p.sendMessage(SUCCESS_PREFIX + "Invited " + VALUE + target.getName() + TEXT + ".");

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

        if (target.getMembers().size() >= target.getMaxMembers()) {
            p.sendMessage(ERROR_PREFIX + "Clan is full.");
            return;
        }

        clanManager.joinClan(p, target);

        target.broadcast(ChatColor.DARK_GRAY + "[" + ChatColor.GREEN + "+" + ChatColor.DARK_GRAY + "] " + ACCENT + p.getName());
        p.sendMessage(SUCCESS_PREFIX + "Joined " + PRIMARY + target.getName());
    }

    private void handleInfo(Player p, String targetName, Clan selfClan) {
        Clan clan;
        if (targetName == null) {
            clan = selfClan;
        } else {
            // Try by clan name first, then fall back to looking up the clan of a player by that name.
            clan = clanManager.getClanByName(targetName);
            if (clan == null) {
                Player target = Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    clan = clanManager.getClanByPlayer(target);
                } else {
                    // Offline player lookup — search by cached member name across all clans.
                    for (Clan c : clanManager.getAllClans()) {
                        for (UUID mid : c.getMembers().keySet()) {
                            String cached = c.getCachedMemberName(mid);
                            if (targetName.equalsIgnoreCase(cached)) {
                                clan = c;
                                break;
                            }
                        }
                        if (clan != null) break;
                    }
                }
            }
        }
        if (clan == null) { p.sendMessage(ERROR_PREFIX + "Clan or player not found."); return; }

        String kdrStr = String.format("%.2f", clan.getKDR());

        p.sendMessage(LINE);

        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + clan.getName().toUpperCase()
                + ChatColor.DARK_GRAY + " ┃ " + VALUE + clan.getMembers().size() + "/" + clan.getMaxMembers());
        p.sendMessage("");

        p.sendMessage(TEXT + "  Leader: " + VALUE + resolveLeaderName(clan)
                + TEXT + "  Rank: " + ChatColor.GOLD + "#" + resolveClanRank(clan));

        p.sendMessage(TEXT + "  Points: " + ChatColor.GOLD + String.format("%.0f", clan.getPoints())
                + TEXT + "  Kills: " + VALUE + clan.getKills()
                + TEXT + "  Deaths: " + VALUE + clan.getDeaths()
                + TEXT + "  KDR: " + VALUE + kdrStr);
        p.sendMessage(TEXT + "  KoTH wins: " + ChatColor.GOLD + clan.getKothWins()
                + TEXT + "  Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", clan.getBalance()));

        String strikesColor = clan.getStrikes() >= 2 ? ChatColor.RED.toString()
                : (clan.getStrikes() == 1 ? ChatColor.YELLOW.toString() : ChatColor.GREEN.toString());
        int vaultSlots = clan.getVaultLevel() * 9;
        String ffStatus = clan.isFriendlyFire() ? ChatColor.RED + "On" : ChatColor.GREEN + "Off";
        p.sendMessage(TEXT + "  Vault: " + ACCENT + "Lv " + clan.getVaultLevel()
                + TEXT + " (" + VALUE + vaultSlots + TEXT + " slots)  Strikes: " + strikesColor + clan.getStrikes() + "/3"
                + TEXT + "  FF: " + ffStatus);

        int str = clan.getBardStrengthLevel();
        int spd = clan.getBardSpeedLevel();
        int jmp = clan.getBardJumpLevel();
        p.sendMessage(TEXT + "  Bard: " + ACCENT + "Str " + str + TEXT + " · " + ACCENT + "Spd " + spd
                + TEXT + " · " + ACCENT + "Jump " + jmp);

        if (clan.getNametagColorCode() != null) {
            p.sendMessage(TEXT + "  Nametag: " + clan.getNametagColorFormatted() + "■ " + ChatColor.GREEN + "Unlocked");
        } else {
            p.sendMessage(TEXT + "  Nametag: " + TEXT + "Not unlocked");
        }

        p.sendMessage(TEXT + "  Roster Cap: " + VALUE + ClanManager.MAX_MEMBERS);

        p.sendMessage("");
        p.sendMessage(TEXT + "  Clan Members:");

        final Clan rosterClan = clan;
        List<UUID> sortedMembers = new ArrayList<>(rosterClan.getMembers().keySet());
        sortedMembers.sort((id1, id2) -> {
            int w1 = getWeight(rosterClan, id1);
            int w2 = getWeight(rosterClan, id2);
            return Integer.compare(w2, w1);
        });

        StringBuilder roster = new StringBuilder();
        for (UUID id : sortedMembers) {
            Player online = Bukkit.getPlayer(id);
            boolean isOnline = online != null && online.isOnline();

            String name = clan.getCachedMemberName(id);
            if (name == null) name = "Unknown";

            String rolePrefix;
            if (clan.isLeader(id)) {
                rolePrefix = ChatColor.GOLD + "**";
            } else if (clan.isCaptain(id)) {
                rolePrefix = ChatColor.YELLOW + "*";
            } else if (clan.getRole(id) == ClanRole.RECRUIT) {
                rolePrefix = TEXT + "+";
            } else {
                rolePrefix = "";
            }

            String statusColor = isOnline ? ChatColor.GREEN + "●" : ChatColor.RED + "●";

            roster.append(statusColor).append(" ").append(rolePrefix).append(name).append(ChatColor.RESET).append(" ");
        }

        p.sendMessage("  " + roster.toString());
        p.sendMessage(LINE);
    }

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

    private void handleChat(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan chat <message>");
            return;
        }

        StringBuilder message = new StringBuilder();
        for (int i = 1; i < args.length; i++) {
            message.append(args[i]).append(" ");
        }

        String formattedMessage = ChatColor.DARK_AQUA + "[Clan] " + ChatColor.AQUA + p.getName() + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + message.toString().trim();
        for (Player member : clan.getOnlineMembers()) {
            member.sendMessage(formattedMessage);
        }
    }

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

    private void handleLeave(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Disband the clan instead.");
            return;
        }

        clanManager.leaveClan(p, clan);

    }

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

        if (clan.isLeader(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick leader.");
            return;
        }
        if (clan.isCaptain(targetId) && !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick captain.");
            return;
        }

        clanManager.kickMember(targetId, clan);
        p.sendMessage(SUCCESS_PREFIX + "Player kicked.");
    }

    private void handleAdminList(Player p, String[] args) {
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                p.sendMessage(ERROR_PREFIX + "Invalid page number.");
                return;
            }
        }
        if (page < 1) page = 1;

        List<Clan> sorted = clanManager.getAllClansSortedByPoints();
        int pageSize = 10;
        int totalPages = Math.max(1, (sorted.size() + pageSize - 1) / pageSize);
        if (page > totalPages) page = totalPages;

        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "CLAN LIST " + ChatColor.GRAY
                + "(page " + page + "/" + totalPages + ")");
        p.sendMessage("");

        int from = (page - 1) * pageSize;
        int to = Math.min(sorted.size(), from + pageSize);
        if (from >= sorted.size()) {
            p.sendMessage(ChatColor.ITALIC + " No clans found.");
        } else {
            for (int i = from; i < to; i++) {
                Clan c = sorted.get(i);
                p.sendMessage(TEXT + " #" + (i + 1) + " " + VALUE + c.getName()
                        + TEXT + " — " + ChatColor.GOLD + ClanManager.formatClanPoints(c.getPoints()) + " CP"
                        + TEXT + " — " + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
            }
        }
        p.sendMessage("");
        p.sendMessage(TEXT + "Use " + ACCENT + "/clan admin inspect <clan>" + TEXT + " for details.");
        p.sendMessage(LINE);
    }

    private void handleAdminHistory(Player p, String[] args) {
        if (args.length < 3) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan admin history <clan> [page|filter <source>]");
            return;
        }
        Clan c = clanManager.getClanByName(args[2]);
        if (c == null) {
            p.sendMessage(ERROR_PREFIX + "Clan not found.");
            return;
        }

        int page = 1;
        String filter = null;
        if (args.length >= 5 && args[3].equalsIgnoreCase("filter")) {
            filter = args[4].toLowerCase();
        } else if (args.length >= 4) {
            try {
                page = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                p.sendMessage(ERROR_PREFIX + "Invalid page number.");
                return;
            }
        }

        int pageSize = 10;
        List<String> entries = clanManager.getPointHistoryPage(c, page, pageSize, filter);
        int totalPages = clanManager.getPointHistoryPageCount(c, pageSize, filter);

        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + c.getName().toUpperCase() + " POINT HISTORY "
                + ChatColor.GRAY + "(page " + page + "/" + totalPages + ")");
        if (filter != null) {
            p.sendMessage(TEXT + " Filter: " + ACCENT + filter);
        }
        p.sendMessage("");

        if (entries.isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No point history found.");
        } else {
            for (String entry : entries) {
                p.sendMessage(" " + ClanManager.formatPointHistoryLine(entry));
            }
        }
        p.sendMessage(LINE);
    }

    private void handleAdminSummary(Player p, Clan c) {
        Map<String, Double> totals = clanManager.summarizePointHistory(c);
        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + c.getName().toUpperCase() + " POINT SUMMARY");
        p.sendMessage("");
        p.sendMessage(TEXT + " Current points: " + ChatColor.GOLD + ClanManager.formatClanPoints(c.getPoints()));
        p.sendMessage("");

        if (totals.isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No audited point history yet.");
        } else {
            double net = 0;
            for (Map.Entry<String, Double> e : totals.entrySet()) {
                double val = e.getValue();
                net += val;
                ChatColor color = val >= 0 ? ChatColor.GOLD : ChatColor.RED;
                p.sendMessage(TEXT + " " + ACCENT + e.getKey() + TEXT + ": "
                        + color + ClanManager.formatClanPoints(val) + " CP");
            }
            p.sendMessage("");
            p.sendMessage(TEXT + " Net from history: " + ChatColor.GOLD + ClanManager.formatClanPoints(net) + " CP");
        }
        p.sendMessage(LINE);
    }

    private void handleAdminBank(Player p, String[] args) {
        if (args.length < 3) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan admin bank <clan> [add/remove/set <amount>]");
            return;
        }
        Clan c = clanManager.getClanByName(args[2]);
        if (c == null) {
            p.sendMessage(ERROR_PREFIX + "Clan not found.");
            return;
        }

        if (args.length == 3) {
            p.sendMessage(LINE);
            p.sendMessage(" " + PRIMARY + ChatColor.BOLD + c.getName().toUpperCase() + " BANK (ADMIN)");
            p.sendMessage("");
            p.sendMessage(TEXT + " Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
            p.sendMessage("");
            p.sendMessage(TEXT + " " + ChatColor.UNDERLINE + "Recent Transactions");

            List<String> logs = new ArrayList<>(c.getBankLogs());
            Collections.reverse(logs);
            if (logs.isEmpty()) {
                p.sendMessage(ChatColor.ITALIC + " No bank transactions found.");
            } else {
                logs.stream().limit(10).forEach(log -> p.sendMessage(" " + log));
            }
            p.sendMessage("");
            p.sendMessage(TEXT + "Edit: " + ACCENT + "/clan admin bank " + c.getName() + " <add/remove/set> <amount>");
            p.sendMessage(LINE);
            return;
        }

        if (args.length < 5) {
            p.sendMessage(ERROR_PREFIX + "Usage: /clan admin bank <clan> <add/remove/set> <amount>");
            return;
        }

        Double amount = parseAmount(args[4]);
        if (amount == null || amount < 0) {
            p.sendMessage(ERROR_PREFIX + "Invalid amount.");
            return;
        }

        String op = args[3].toLowerCase();
        if (!op.equals("add") && !op.equals("remove") && !op.equals("set")) {
            p.sendMessage(ERROR_PREFIX + "Use add, remove, or set.");
            return;
        }

        clanManager.modifyBankBalance(c, op, amount, p.getName());
        LogUtil.logAdminAction(p.getName(), "clan bank " + op, c.getName() + " -> $" + String.format("%.2f", c.getBalance()));
        p.sendMessage(SUCCESS_PREFIX + c.getName() + " bank balance is now "
                + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
    }

    private void handleBank(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;

        p.sendMessage(LINE);
        p.sendMessage(" " + PRIMARY + ChatColor.BOLD + clan.getName().toUpperCase() + " BANK");
        p.sendMessage("");
        p.sendMessage(TEXT + " Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", clan.getBalance()));
        p.sendMessage("");
        p.sendMessage(TEXT + " " + ChatColor.UNDERLINE + "Recent Transactions");

        if (clan.getLogs() == null || clan.getLogs().isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No transactions found.");
        } else {
            List<String> logs = new ArrayList<>(clan.getBankLogs());
            Collections.reverse(logs);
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

        if (clan.getBalance() < amount) {
            p.sendMessage(ERROR_PREFIX + "Clan does not have enough funds.");
            return;
        }

        if (clan.withdraw(amount, p.getName())) {
            plugin.getEconomy().depositPlayer(p, amount);
            clanManager.saveClan(clan);
            p.sendMessage(SUCCESS_PREFIX + "Withdrew " + ChatColor.RED + "$" + amount);
        }
    }

    private Double parseAmount(String str) {
        try {
            double val = Double.parseDouble(str);
            // Critical: Block NaN and Infinity from corrupting Vault/MongoDB
            if (Double.isNaN(val) || Double.isInfinite(val)) return null;

            // Truncate to exactly 2 decimal places to prevent micro-transaction rounding exploits
            return Math.floor(val * 100.0) / 100.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }


    private void sendHelp(Player p) {
        p.sendMessage(LINE);
        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + "CLAN COMMANDS");
        p.sendMessage("");

        // General Commands
        sendJsonHover(p, "/clan create <name>", "Start a new clan and become the Leader.");
        sendJsonHover(p, "/clan info [name]", "View leader, rank, upgrades, and roster.");
        sendJsonHover(p, "/clan top", "Open the Clan Leaderboards GUI.");
        sendJsonHover(p, "/clan chat <msg>", "Send a private message to clan members.");

        // Progression & Economy
        sendJsonHover(p, "/clan bank", "View the clan's balance and transaction history.");
        sendJsonHover(p, "/clan deposit <amount>", "Deposit your personal money into the clan bank.");
        sendJsonHover(p, "/clan withdraw <amount>", "Withdraw money from the clan bank (Captains+).");
        sendJsonHover(p, "/clan vault", "Open the shared Clan Vault (Upgradable).");
        sendJsonHover(p, "/clan upgrades", "Open the Clan Upgrades GUI to buy perks.");

        // Management Commands
        sendJsonHover(p, "/clan invite <player>", "Invite a player to your clan (Captains+).");
        sendJsonHover(p, "/clan join <clan>", "Accept a pending clan invitation.");
        sendJsonHover(p, "/clan kick <player>", "Kick a member from the clan (Captains+).");
        sendJsonHover(p, "/clan leave", "Leave your current clan.");
        sendJsonHover(p, "/clan promote <player>", "Promote a member to Captain (Leader only).");
        sendJsonHover(p, "/clan demote <player>", "Demote a Captain to Member (Leader only).");
        sendJsonHover(p, "/clan ff", "Toggle Friendly Fire for your clan (Leader only).");
        sendJsonHover(p, "/clan disband", "Permanently delete your clan (Leader only).");

        if (p.hasPermission("apex.admin")) {
            p.sendMessage("");
            sendJsonHover(p, "/clan admin", "Open the Admin Control Panel for clans.");
        }

        p.sendMessage(LINE);
    }

    private void sendJsonHover(Player p, String usage, String desc) {
        String formattedUsage = ACCENT + usage;
        TextComponent msg = new TextComponent("  " + formattedUsage);

        String[] split = usage.split(" ");
        String baseCmd = split.length > 1 ? split[0] + " " + split[1] : usage;
        msg.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, baseCmd + " "));

        // v1_8 API: must provide an initial string
        ComponentBuilder hoverBuilder = new ComponentBuilder(ChatColor.GOLD + "" + ChatColor.BOLD + "COMMAND INFO")
                .append("\n")
                .append(ChatColor.GRAY + desc)
                .append("\n\n")
                .append(ChatColor.YELLOW + "Click to auto-fill command.");

        msg.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hoverBuilder.create()));

        TextComponent separator = new TextComponent(ChatColor.DARK_GRAY + " ┃ ");
        TextComponent description = new TextComponent(TEXT + desc);

        msg.addExtra(separator);
        msg.addExtra(description);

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

    private String resolveLeaderName(Clan clan) {
        UUID leaderId = clan.getLeader();
        if (leaderId == null) return "Unknown";
        String cached = clan.getCachedMemberName(leaderId);
        if (cached != null && !cached.isEmpty()) return cached;
        String offline = Bukkit.getOfflinePlayer(leaderId).getName();
        return offline != null && !offline.isEmpty() ? offline : "Unknown";
    }

    private String resolveClanRank(Clan clan) {
        List<Clan> sorted = new ArrayList<>(clanManager.getAllClans());
        sorted.sort((a, b) -> Double.compare(b.getPoints(), a.getPoints()));
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getId().equals(clan.getId())) {
                return String.valueOf(i + 1);
            }
        }
        return "?";
    }

    private UUID getMemberByName(Clan clan, String name) {
        for (UUID id : clan.getMembers().keySet()) {
            Player online = Bukkit.getPlayer(id);
            if (online != null && online.getName().equalsIgnoreCase(name)) return id;

            // Safely fetch from cache instead of blocking the main thread with Bukkit.getOfflinePlayer()
            String cachedName = clan.getCachedMemberName(id);
            if (cachedName != null && cachedName.equalsIgnoreCase(name)) return id;
        }
        return null;
    }

}