package gg.theapex.core.quests;



import org.bukkit.Material;

import org.bukkit.enchantments.Enchantment;

import org.bukkit.inventory.ItemStack;



import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;



/**

 * Quest templates for generating randomized competitive quests.

 * <p>

 * Cash tiers: Easy $500–$750, Normal $1.8k–$3.5k, Hard $6k–$12k, Weekly $22k–$42k (after reward mult).

 * Weekly {@code baseTarget} values are final weekly objectives (weekly target mult is 1.0).

 * {@code COLLECT_NETHERSTARS} mirrors {@code KILL_SILVERMITES} at each tier (same grind, same cash).

 * Pass XP: max pass is 99k (1k/tier); quest baseExp tuned so weeklies grant ~2–5 tiers, not 100+.

 */

public enum QuestTemplate {



    // === EASY QUESTS (~2–4 min; $500–$750 cash, Pass XP 30–40) ===

    EASY_KILLS("Rookie Slayer", "Get %d kills", QuestType.KILL_PLAYERS, 5, 600, 35, null),

    EASY_FISH("Novice Fisher", "Catch %d fish", QuestType.CATCH_FISH, 10, 500, 30, null),

    EASY_MOBS("Mob Hunter", "Kill %d mobs", QuestType.KILL_GRINDING_MOBS, 25, 550, 32, null),

    EASY_SILVER("Silvermite Scavenger", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 20, 525, 32, null),

    EASY_EVENTS("Event Participant", "Join %d events", QuestType.PARTICIPATE_EVENTS, 2, 750, 35, null),

    EASY_COINS("Money Maker", "Earn $%d", QuestType.EARN_COINS, 3000, 600, 30, null),

    EASY_DAMAGE("Warmup Damage", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 75, 575, 35, null),

    EASY_CRATES("Key Opener", "Open %d crates", QuestType.OPEN_CRATES, 2, 600, 30, null),

    EASY_VOTES("Server Supporter", "Vote %d times", QuestType.VOTE_SERVER, 1, 500, 30, createReward(Material.EXP_BOTTLE, 8)),



    // === NORMAL QUESTS (~8–15 min; $1.8k–$3.5k cash, Pass XP 80–110) ===

    NORMAL_KILLS("Skilled Combatant", "Eliminate %d players", QuestType.KILL_PLAYERS, 15, 900, 45, createReward(Material.GOLDEN_APPLE, 8)),

    NORMAL_KILLSTREAK("Streak Master", "Achieve %d killstreaks", QuestType.WIN_KILLSTREAKS, 4, 1250, 50, null),

    NORMAL_BOW("Sharpshooter", "Get %d bow kills", QuestType.BOW_KILLS, 10, 1000, 45, null),

    NORMAL_CLAN("Clan Warrior", "Get %d kills for your clan", QuestType.CLAN_KILLS, 20, 1500, 55, null),

    NORMAL_FISH_SELL("Master Trader", "Sell fish worth $%d", QuestType.SELL_FISH, 12000, 1100, 50, null),

    NORMAL_STARS("Star Collector", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 40, 1150, 40, null),

    NORMAL_SILVER("Silver Slayer", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 40, 1150, 52, null),

    NORMAL_DAMAGE("Damage Dealer", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 200, 1250, 50, null),

    NORMAL_ENCHANTS("Gear Tuner", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 5, 1500, 50, createReward(Material.EXP_BOTTLE, 24)),

    NORMAL_CRATES("Crate Grinder", "Open %d crates", QuestType.OPEN_CRATES, 6, 1600, 52, null),

    NORMAL_VOTES("Community Regular", "Vote %d times", QuestType.VOTE_SERVER, 3, 1250, 45, createReward(Material.GOLDEN_APPLE, 4)),



    // === HARD QUESTS (~25–45 min; $6k–$12k cash, Pass XP 210–315) ===

    HARD_KILLS("Elite Assassin", "Eliminate %d enemies", QuestType.KILL_PLAYERS, 30, 6000 / 3.5, 70, createReward(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 3)),

    HARD_KILLSTREAKS("Unstoppable", "Achieve %d high killstreaks", QuestType.WIN_KILLSTREAKS, 8, 8000 / 3.5, 75, null),

    HARD_END_STREAKS("Streak Ender", "End %d enemy killstreaks", QuestType.END_KILLSTREAK, 6, 7000 / 3.5, 72, null),

    HARD_CLAN_ASSASSIN("Rival Slayer", "Get %d rival clan kills", QuestType.CLAN_ASSASSINATION, 12, 9500 / 3.5, 85, createReward(Material.NETHER_STAR, 3)),

    HARD_KOTH("Hill Dominator", "Win %d KOTH events", QuestType.WIN_KOTH, 1, 12000 / 3.5, 80, null),

    HARD_TOP_3("Champion", "Place top 3 in %d events", QuestType.PLACE_TOP_3, 2, 11000 / 3.5, 78, null),

    HARD_DAMAGE("Devastator", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 400, 8500 / 3.5, 75, createReward(Material.GOLDEN_APPLE, 16)),

    HARD_STARS("Netherstar Hoarder", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 80, 8000 / 3.5, 70, null),

    HARD_SILVER("Silver Annihilator", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 80, 8000 / 3.5, 70, createReward(Material.GOLDEN_APPLE, 6)),

    HARD_ENCHANTS("Master Enchanter", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 10, 8500 / 3.5, 80, createReward(Material.EXP_BOTTLE, 64)),

    HARD_CRATES("Reward Hunter", "Open %d crates", QuestType.OPEN_CRATES, 10, 7500 / 3.5, 72, createReward(Material.GOLDEN_APPLE, 8)),



    // === WEEKLY QUESTS (~4–8 hrs / week; $22k–$42k cash, Pass XP 2k–5k; targets not scaled) ===

    WEEKLY_KILLS("Legendary Warrior", "Eliminate %d players this week", QuestType.KILL_PLAYERS, 150, 2200, 250, createReward(Material.DIAMOND_CHESTPLATE, 1, Enchantment.PROTECTION_ENVIRONMENTAL, 4)),

    WEEKLY_CLAN("Clan Champion", "Get %d clan kills this week", QuestType.CLAN_KILLS, 100, 2600, 300, createReward(Material.NETHER_STAR, 5)),

    WEEKLY_DAMAGE("Apex Predator", "Deal %d hearts this week", QuestType.DEAL_DAMAGE, 3500, 2800, 350, null),

    WEEKLY_STARS("Star Magnate", "Collect %d stars this week", QuestType.COLLECT_NETHERSTARS, 150, 2400, 250, createReward(Material.NETHER_STAR, 5)),

    WEEKLY_EVENTS("Event Legend", "Join %d events this week", QuestType.PARTICIPATE_EVENTS, 12, 3500, 400, null),

    WEEKLY_COINS("Tycoon", "Earn $%d this week", QuestType.EARN_COINS, 200000, 3800, 300, createReward(Material.GOLD_INGOT, 64)),

    WEEKLY_COMPLETE("Completionist", "Complete %d quests this week", QuestType.COMPLETE_QUESTS, 18, 4200, 500, createReward(Material.DIAMOND, 32)),

    WEEKLY_VOTES("Apex Ambassador", "Vote %d times this week", QuestType.VOTE_SERVER, 14, 2400, 200, createReward(Material.EMERALD, 16)),

    WEEKLY_CRATES("Vault Breaker", "Open %d crates this week", QuestType.OPEN_CRATES, 35, 2700, 250, createReward(Material.GOLDEN_APPLE, 16));



    private final String name;

    private final String descriptionFormat;

    private final QuestType type;

    private final int baseTarget;

    private final double baseCoinReward;

    private final int baseExpReward;

    private final ItemStack itemReward;



    QuestTemplate(String name, String descriptionFormat, QuestType type, int baseTarget,

                  double baseCoinReward, int baseExpReward, ItemStack itemReward) {

        this.name = name;

        this.descriptionFormat = descriptionFormat;

        this.type = type;

        this.baseTarget = baseTarget;

        this.baseCoinReward = baseCoinReward;

        this.baseExpReward = baseExpReward;

        this.itemReward = itemReward;

    }



    /**

     * Creates a quest instance from this template

     */

    public CompetitiveQuest createQuest(QuestDifficulty difficulty, long expiryTime, double clanPointReward) {

        String id = name().toLowerCase() + "_" + System.currentTimeMillis();

        String description = String.format(descriptionFormat,

            (int) (baseTarget * difficulty.getTargetMultiplier()));



        return new CompetitiveQuest(

            id,

            name(),

            name,

            description,

            type,

            difficulty,

            baseTarget,

            baseCoinReward,

            baseExpReward,

            clanPointReward,

            itemReward != null ? itemReward.clone() : null,

            expiryTime

        );

    }



    /**

     * Restores a quest from Mongo (same scaling as {@link #createQuest}).

     */

    public CompetitiveQuest restoreFromPersistence(QuestDifficulty difficulty, int progress, long expiryTime,
                                                   double clanPointReward) {

        CompetitiveQuest q = createQuest(difficulty, expiryTime, clanPointReward);

        q.setProgress(Math.min(progress, q.getTarget()));

        return q;

    }



    public static CompetitiveQuest fromPersistenceDocument(org.bson.Document d, double clanPointReward) {

        if (d == null || !d.containsKey("tpl")) return null;

        try {

            QuestTemplate tpl = QuestTemplate.valueOf(d.getString("tpl"));

            QuestDifficulty diff = QuestDifficulty.valueOf(d.getString("diff"));

            long exp = 0L;

            if (d.get("exp") instanceof Number) {

                exp = ((Number) d.get("exp")).longValue();

            }

            int prg = d.getInteger("prg", 0);

            CompetitiveQuest quest = tpl.restoreFromPersistence(diff, prg, exp, clanPointReward);

            // Backward compatibility:

            // if "clm" is absent, legacy completed quests are treated as already rewarded.

            boolean claimed = d.containsKey("clm")

                    ? d.getBoolean("clm", false)

                    : prg >= quest.getTarget();

            quest.setRewardClaimed(claimed);

            return quest;

        } catch (IllegalArgumentException ex) {

            return null;

        }

    }



    private static ItemStack createReward(Material material, int amount) {

        return new ItemStack(material, amount);

    }



    private static ItemStack createReward(Material material, int amount, Enchantment enchant, int level) {

        ItemStack item = new ItemStack(material, amount);

        item.addUnsafeEnchantment(enchant, level);

        return item;

    }



    /**

     * Gets all templates for the given difficulty.

     */

    public static QuestTemplate[] getTemplates(QuestDifficulty difficulty) {

        switch (difficulty) {

            case EASY:

                return new QuestTemplate[]{EASY_KILLS, EASY_FISH, EASY_MOBS, EASY_SILVER, EASY_EVENTS, EASY_COINS,

                        EASY_DAMAGE, EASY_CRATES, EASY_VOTES};

            case NORMAL:

                return new QuestTemplate[]{NORMAL_KILLS, NORMAL_KILLSTREAK, NORMAL_BOW, NORMAL_CLAN,

                    NORMAL_FISH_SELL, NORMAL_STARS, NORMAL_SILVER, NORMAL_DAMAGE, NORMAL_ENCHANTS, NORMAL_CRATES, NORMAL_VOTES};

            case HARD:

                return new QuestTemplate[]{HARD_KILLS, HARD_KILLSTREAKS, HARD_END_STREAKS, HARD_CLAN_ASSASSIN,

                    HARD_KOTH, HARD_TOP_3, HARD_DAMAGE, HARD_STARS, HARD_SILVER, HARD_ENCHANTS, HARD_CRATES};

            case WEEKLY:

                return new QuestTemplate[]{WEEKLY_KILLS, WEEKLY_CLAN, WEEKLY_DAMAGE, WEEKLY_STARS,

                    WEEKLY_EVENTS, WEEKLY_COINS, WEEKLY_COMPLETE, WEEKLY_VOTES, WEEKLY_CRATES};

            default:

                return new QuestTemplate[]{EASY_KILLS};

        }

    }



    public static boolean isClanGated(QuestType type) {
        return type == QuestType.CLAN_KILLS || type == QuestType.CLAN_ASSASSINATION;
    }

    /**

     * Gets a random template for the given difficulty

     */

    public static QuestTemplate getRandom(QuestDifficulty difficulty) {
        return getRandom(difficulty, true);
    }

    public static QuestTemplate getRandom(QuestDifficulty difficulty, boolean inClan) {
        QuestTemplate[] all = getTemplates(difficulty);
        List<QuestTemplate> pool = new ArrayList<>();
        for (QuestTemplate tpl : all) {
            if (!inClan && isClanGated(tpl.getType())) continue;
            pool.add(tpl);
        }
        if (pool.isEmpty()) {
            for (QuestTemplate tpl : all) {
                if (!isClanGated(tpl.getType())) pool.add(tpl);
            }
        }
        if (pool.isEmpty()) {
            return all[ThreadLocalRandom.current().nextInt(all.length)];
        }
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }



    public String getName() { return name; }

    public QuestType getType() { return type; }

}


