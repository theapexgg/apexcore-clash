package gg.theapex.core.papi;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.quests.Quest;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.util.List;

public class ApexExpansion extends PlaceholderExpansion {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("#,###");
    private final DecimalFormat dfKdr = new DecimalFormat("0.00");

    public ApexExpansion(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() { return true; }
    @Override
    public boolean canRegister() { return true; }
    @Override
    public String getIdentifier() { return "apex"; }
    @Override
    public String getAuthor() { return "ApexDev"; }
    @Override
    public String getVersion() { return "1.3-STABLE"; }

    private String getProgressBar(int current, int max) {
        int totalBars = 20;
        if (max <= 0) max = 1;
        double percentage = Math.max(0.0, Math.min(1.0, (double) current / max));
        int filledBars = (int) (percentage * totalBars);
        int emptyBars = totalBars - filledBars;
        String symbol = ":";
        return "&a" + repeat(symbol, filledBars) + "&7" + repeat(symbol, emptyBars);
    }

    private String repeat(String s, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) sb.append(s);
        return sb.toString();
    }



    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (params == null) return null;

        // 1. CLAN PLACEHOLDERS
        if (params.startsWith("clan_")) {
            if (player == null) return "";

            Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan == null) return "";

            String sub = params.replace("clan_", "");
            switch (sub.toLowerCase()) {
                case "name": return clan.getName();
                case "tag": return clan.getName(); // Fallback to Name if getTag() is missing
                case "points": return df.format(clan.getPoints());
                case "kills": return String.valueOf(clan.getKills());
                case "kdr": return dfKdr.format(clan.getKDR());
                case "members": return String.valueOf(clan.getMembers().size());
                case "max_members": return "8"; // Hardcoded safe value since method was missing
                default: return null;
            }
        }

        // 2. KOTH & EVENTS
        if (params.equalsIgnoreCase("koth_progress_bar")) {
            try {
                GameEvent currentEvent = plugin.getEventManager().getCurrentEvent();
                if (!(currentEvent instanceof KothEvent)) return "&8[:::::::::::::::::::::::&8]";

                KothEvent koth = (KothEvent) currentEvent;
                int currentTimer = koth.getTimer();
                int maxTime = koth.getMaxTime() > 0 ? koth.getMaxTime() : 300;
                int timeHeld = maxTime - currentTimer;
                String bar = getProgressBar(timeHeld, maxTime);

                return ChatColor.translateAlternateColorCodes('&', "&8[" + bar + "&8]");
            } catch (Exception e) {
                return "&8[:::::::::::::::::::::::::::&8]";
            }
        }

        if (params.equalsIgnoreCase("koth_next") || params.equalsIgnoreCase("apex_koth_next")) {
            try {
                KothManager km = plugin.getKothManager();
                if (km == null) return "&cError";
                String time = km.getNextKothFormatted();
                return (time != null && !time.trim().isEmpty()) ? time : "No Event";
            } catch (Exception e) { return "&cError"; }
        }

        if (params.equalsIgnoreCase("target_name")) {
            return plugin.getTargetEventManager().getCurrentTargetName();
        }

        if (params.equalsIgnoreCase("target_bounty")) {
            if (plugin == null || plugin.getTargetEventManager() == null) return "0";
            if (!plugin.getTargetEventManager().isActive()) return "0";
            // Formatting: 1,000 instead of 1000
            return String.format("%,d", plugin.getTargetEventManager().getCurrentBounty());
        }

        // 3. OUTPOST PLACEHOLDERS
        if (params.startsWith("outpost_line_")) {
            String id = params.replace("outpost_line_", "");
            Outpost op = plugin.getOutpostManager().getOutpost(id);
            if (op == null) return "&cError";

            String status;
            String colorStatus = plugin.getOutpostManager().getStatus(id);
            if (colorStatus != null && colorStatus.contains("Contested")) {
                status = "&c&lContested";
            } else if (op.getController() != null) {
                Clan c = plugin.getClanManager().getClanById(op.getController());
                status = "&c" + (c != null ? c.getName() : "None");
            } else {
                status = "&aUncontrolled";
            }
            return "&e" + op.getDisplayName() + " &7- " + status;
        }

        if (params.startsWith("outpost_status_")) {
            return plugin.getOutpostManager().getStatus(params.replace("outpost_status_", ""));
        }

        if (params.startsWith("outpost_owner_")) {
            String outpostId = params.replace("outpost_owner_", "");
            String status = plugin.getOutpostManager().getStatus(outpostId);
            if (status != null && status.contains("Contested")) return "&c&lContested";

            Clan owner = plugin.getOutpostManager().getOutpostOwner(outpostId);
            return (owner != null) ? "&fControlled by " + owner.getName() : "&aUncontrolled";
        }

        if (params.startsWith("outpost_progress_")) {
            String outpostId = params.replace("outpost_progress_", "");
            Outpost op = plugin.getOutpostManager().getOutpost(outpostId);
            if (op == null) return "&cNone";
            return plugin.getOutpostManager().getPercentage(op) + "%";
        }

        if (params.equalsIgnoreCase("arsenal_next")) {
            return plugin.getOutpostManager().getTimeUntilDrop();
        }

        if (params.equalsIgnoreCase("mint_next")) {
            return plugin.getOutpostManager().getTimeUntilMintDrop();
        }

        if (params.equalsIgnoreCase("forge_next")) {
            return plugin.getOutpostManager().getTimeUntilForgeDrop();
        }

        // 4. QUESTS
        if (params.startsWith("quest_daily_name_")) {
            if (player == null) return "";
            try {
                int index = Integer.parseInt(params.split("_")[3]) - 1;
                PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
                if (data == null) return "Loading...";
                plugin.getQuestManager().checkAndResetQuests(data);
                List<Quest> quests = data.getDailyQuests();
                if (index >= quests.size()) return "&7---";
                Quest q = quests.get(index);
                return q.isCompleted() ? "&7&m" + q.getType().getName() : "&e" + q.getType().getName();
            } catch (Exception e) { return "&7Error"; }
        }

        if (params.startsWith("quest_clan_name_")) {
            if (player == null) return "";
            try {
                int index = Integer.parseInt(params.split("_")[3]) - 1;
                Clan clan = plugin.getClanManager().getClanByPlayer(player);
                if (clan == null) return "&cNo Clan";
                if (clan.getActiveMissions().isEmpty()) plugin.getQuestManager().generateClanMissions(clan);
                List<Quest> quests = clan.getActiveMissions();
                if (index >= quests.size()) return "&7---";
                Quest q = quests.get(index);
                return q.isCompleted() ? "&a&m" + q.getType().getName() : "&f" + q.getType().getName();
            } catch (Exception e) { return "&7Error"; }
        }

        if (params.equalsIgnoreCase("quest_daily")) {
            return player == null ? "0" : String.valueOf(plugin.getQuestManager().getAvailableCount(player, "daily"));
        }

        if (params.equalsIgnoreCase("quest_clan")) {
            return player == null ? "0" : String.valueOf(plugin.getQuestManager().getAvailableCount(player, "clan"));
        }

        // 5. LEADERBOARDS (PATCHED)
        if (params.startsWith("top_")) {
            String[] args = params.split("_");
            if (args.length < 4) return "Invalid Format";

            String category = args[1];
            String type = args[2];
            int rank;
            try {
                rank = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) { return "Invalid Rank"; }

            if (category.equalsIgnoreCase("clan")) {
                List<Clan> list = plugin.getClanManager().getTopClans();
                if (list == null || rank < 1 || rank > list.size()) {
                    return type.equalsIgnoreCase("name") ? "---" : "0";
                }
                Clan clan = list.get(rank - 1);
                return type.equalsIgnoreCase("name") ? clan.getName() : df.format(clan.getPoints());
            }

            List<PlayerData> list = null;
            switch (category.toLowerCase()) {
                case "kills": list = plugin.getLeaderboardManager().getTopKills(); break;
                case "kdr": list = plugin.getLeaderboardManager().getTopKDR(); break;
                case "streak": list = plugin.getLeaderboardManager().getTopStreak(); break;
                case "target": list = plugin.getLeaderboardManager().getTopTargetKills(); break;
                default: return null;
            }

            if (list == null || rank < 1 || rank > list.size()) {
                return type.equalsIgnoreCase("name") ? "---" : "0";
            }

            PlayerData data = list.get(rank - 1);
            if (type.equalsIgnoreCase("name")) {
                if (data.getName() != null && !data.getName().equalsIgnoreCase("null") && !data.getName().equalsIgnoreCase("Unknown")) {
                    return data.getName();
                }
                try {
                    if (data.getUuid() != null) {
                        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(data.getUuid());
                        if (offlinePlayer != null && offlinePlayer.getName() != null) {
                            return offlinePlayer.getName();
                        }
                    }
                } catch (Exception ignored) {}
                return "Unknown";
            } else if (type.equalsIgnoreCase("value")) {
                switch (category.toLowerCase()) {
                    case "kills": return String.valueOf(data.getKills());
                    case "kdr": return dfKdr.format(data.getKDR());
                    case "streak": return String.valueOf(data.getBestStreak());
                    case "target": return String.valueOf(data.getTargetKills());
                }
            }
        }

        return null;
    }
}
