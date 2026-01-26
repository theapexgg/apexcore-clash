package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.Quest;
import gg.theapex.core.quests.QuestType;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

public class QuestManager {

    private final ApexCore plugin;
    private final Random random = new Random();

    public QuestManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ==========================================
    //              PROGRESS LOGIC
    // ==========================================

    public void addProgress(Player player, QuestType type, int amount) {
        // 1. Personal Quests
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data != null) {
            checkAndResetQuests(data); // Ensure they are up to date

            for (Quest quest : data.getDailyQuests()) {
                if (!quest.isCompleted() && quest.getType() == type) {
                    quest.addProgress(amount);

                    if (quest.isCompleted()) {
                        completeQuest(player, quest);
                    }
                }
            }
        }

        // 2. Clan Missions
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        if (clan != null) {
            // Check if missions are initialized (simple check)
            if (clan.getActiveMissions().isEmpty()) {
                generateClanMissions(clan);
            }

            boolean save = false;
            for (Quest mission : clan.getActiveMissions()) {
                if (!mission.isCompleted() && mission.getType() == type) {
                    mission.addProgress(amount);
                    save = true;

                    if (mission.isCompleted()) {
                        completeClanMission(clan, mission);
                    }
                }
            }
            if (save) plugin.getClanManager().saveClan(clan);
        }
    }

    // ADD to QuestManager.java - New Progression Hooks
    public void onFishCaught(Player player) {
        addProgress(player, QuestType.CATCH_FISH, 1);
    }

    public void onPlayerKill(Player killer, Player victim) {
        addProgress(killer, QuestType.KILL_PLAYERS, 1);

        // Clan assassination check
        Clan killerClan = plugin.getClanManager().getClanByPlayer(killer);
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (killerClan != null && victimClan != null && !killerClan.equals(victimClan)) {
            addProgress(killer, QuestType.CLAN_ASSASSINATION, 1);
        }
    }

    public void onVote(Player player) {
        addProgress(player, QuestType.VOTE_SITE, 1);
    }


    public void onOutpostCapture(Clan clan) {
        if (clan != null) {
            // Award all online members
            for (Player member : clan.getOnlineMembers()) {
                addProgress(member, QuestType.OUTPOST_CAPTURE, 1);
            }
        }
    }

    public void onOutpostDominance(Player player, int minutes) {
        addProgress(player, QuestType.CLAN_DOMINANCE, minutes);
    }


    private void completeQuest(Player player, Quest quest) {
        plugin.getEconomyManager().deposit(player, quest.getRewardMoney());
        player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&a&lQUEST COMPLETE! &7" + quest.getType().getName() + " &8- &7Received &2$" + String.format("%.0f", quest.getRewardMoney())));
    }

    private void completeClanMission(Clan clan, Quest quest) {
        plugin.getClanManager().addCompetitivePoints(clan, 5, true);

        clan.deposit(quest.getRewardMoney());
        clan.broadcast("&b&lCLAN MISSION COMPLETE! &7" + quest.getType().getName() + " &8- &7Added &2$" + String.format("%.0f", quest.getRewardMoney()) + " &7to bank.");
    }

    // ==========================================
    //              TAB LIST COUNTS (NEW)
    // ==========================================

    public int getAvailableCount(Player player, String type) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        Clan clan = plugin.getClanManager().getClanByPlayer(player);

        int count = 0;

        if ("daily".equalsIgnoreCase(type)) {
            // Count incomplete daily quests
            if (data != null) {
                checkAndResetQuests(data);
                for (Quest quest : data.getDailyQuests()) {
                    if (!quest.isCompleted()) {
                        count++;
                    }
                }
            }
        } else if ("clan".equalsIgnoreCase(type)) {
            // Count incomplete clan missions
            if (clan != null) {
                if (clan.getActiveMissions().isEmpty()) {
                    generateClanMissions(clan);
                }
                for (Quest mission : clan.getActiveMissions()) {
                    if (!mission.isCompleted()) {
                        count++;
                    }
                }
            }
        }

        return count;
    }

    // ==========================================
    //              GENERATION LOGIC
    // ==========================================

    public void checkAndResetQuests(PlayerData data) {
        long last = data.getLastQuestReset();
        // Check if day has changed
        if (isNextDay(last)) {
            generateDailyQuests(data);
            data.setLastQuestReset(System.currentTimeMillis());
        }
    }

    private boolean isNextDay(long timestamp) {
        if (timestamp == 0) return true; // Never generated

        Calendar current = Calendar.getInstance();
        Calendar last = Calendar.getInstance();
        last.setTimeInMillis(timestamp);

        return current.get(Calendar.DAY_OF_YEAR) != last.get(Calendar.DAY_OF_YEAR)
                || current.get(Calendar.YEAR) != last.get(Calendar.YEAR);
    }

    public void generateDailyQuests(PlayerData data) {
        List<Quest> quests = new ArrayList<>();

        // Core Quests (Always)
        quests.add(new Quest(QuestType.CATCH_FISH, 15 + random.nextInt(10), 150));
        quests.add(new Quest(QuestType.KILL_PLAYERS, 5 + random.nextInt(3), 100));

        // Random Specials (50% each)
        if (random.nextBoolean()) quests.add(new Quest(QuestType.END_KILLSTREAK, 1, 250));
        if (random.nextBoolean()) quests.add(new Quest(QuestType.VOTE_SITE, 1, 150));
        if (random.nextBoolean()) quests.add(new Quest(QuestType.HEAD_COLLECTION, 5, 125));

        data.setDailyQuests(quests);
    }


    public void generateClanMissions(Clan clan) {
        List<Quest> missions = new ArrayList<>();

        // Clan missions (3 active)
        missions.add(new Quest(QuestType.CLAN_ASSASSINATION, 3 + random.nextInt(3), 150));
        missions.add(new Quest(QuestType.OUTPOST_CAPTURE, 2 + random.nextInt(2), 200));
        missions.add(new Quest(QuestType.CLAN_DOMINANCE, 15 + random.nextInt(10), 250));

        clan.setActiveMissions(missions);
    }

}
