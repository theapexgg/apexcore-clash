package gg.theapex.core.quests;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Quest templates for generating randomized competitive quests.
 * Provides pre-configured quest blueprints for different difficulties.
 */
public enum QuestTemplate {

    // === EASY QUESTS (~2–4 min; $500–$750 cash, ÷1.0 reward mult) ===
    EASY_KILLS("Rookie Slayer", "Get %d kills", QuestType.KILL_PLAYERS, 5, 600, 150, null),
    EASY_FISH("Novice Fisher", "Catch %d fish", QuestType.CATCH_FISH, 10, 500, 100, null),
    EASY_MOBS("Mob Hunter", "Kill %d mobs", QuestType.KILL_GRINDING_MOBS, 25, 550, 120, null),
    EASY_SILVER("Silvermite Scavenger", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 20, 525, 135, null),
    EASY_EVENTS("Event Participant", "Join %d events", QuestType.PARTICIPATE_EVENTS, 2, 750, 200, null),
    EASY_COINS("Money Maker", "Earn $%d", QuestType.EARN_COINS, 4000, 600, 150, null),
    EASY_DAMAGE("Warmup Damage", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 75, 575, 175, null),
    EASY_CRATES("Key Opener", "Open %d crates", QuestType.OPEN_CRATES, 2, 600, 150, null),
    EASY_VOTES("Server Supporter", "Vote %d times", QuestType.VOTE_SERVER, 1, 500, 125, createReward(Material.EXP_BOTTLE, 8)),

    // === NORMAL QUESTS (~8–15 min; $1.8k–$3.5k cash, ÷2.0 reward mult) ===
    NORMAL_KILLS("Skilled Combatant", "Eliminate %d players", QuestType.KILL_PLAYERS, 15, 900, 400, createReward(Material.GOLDEN_APPLE, 8)),
    NORMAL_KILLSTREAK("Streak Master", "Achieve %d killstreaks", QuestType.WIN_KILLSTREAKS, 5, 1250, 500, null),
    NORMAL_BOW("Sharpshooter", "Get %d bow kills", QuestType.BOW_KILLS, 10, 1000, 450, null),
    NORMAL_CLAN("Clan Warrior", "Get %d kills for your clan", QuestType.CLAN_KILLS, 20, 1500, 600, null),
    NORMAL_FISH_SELL("Master Trader", "Sell fish worth $%d", QuestType.SELL_FISH, 18000, 1100, 500, null),
    NORMAL_STARS("Star Collector", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 5, 1750, 700, null),
    NORMAL_SILVER("Silver Slayer", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 55, 1150, 520, null),
    NORMAL_DAMAGE("Damage Dealer", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 200, 1250, 550, null),
    NORMAL_ENCHANTS("Gear Tuner", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 5, 1500, 650, createReward(Material.EXP_BOTTLE, 24)),
    NORMAL_CRATES("Crate Grinder", "Open %d crates", QuestType.OPEN_CRATES, 6, 1600, 650, null),
    NORMAL_VOTES("Community Regular", "Vote %d times", QuestType.VOTE_SERVER, 3, 1250, 500, createReward(Material.GOLDEN_APPLE, 4)),

    // === HARD QUESTS (~25–45 min; $6k–$12k cash, ÷3.5 reward mult) ===
    HARD_KILLS("Elite Assassin", "Eliminate %d enemies", QuestType.KILL_PLAYERS, 50, 6000 / 3.5, 1500, createReward(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 4)),
    HARD_KILLSTREAKS("Unstoppable", "Achieve %d high killstreaks", QuestType.WIN_KILLSTREAKS, 15, 8000 / 3.5, 2000, null),
    HARD_END_STREAKS("Streak Ender", "End %d enemy killstreaks", QuestType.END_KILLSTREAK, 10, 7000 / 3.5, 1800, null),
    HARD_CLAN_ASSASSIN("Clan Hunter", "Assassinate %d rival clan members", QuestType.CLAN_ASSASSINATION, 25, 9500 / 3.5, 2500, createReward(Material.NETHER_STAR, 3)),
    HARD_KOTH("Hill Dominator", "Win %d KOTH events", QuestType.WIN_KOTH, 3, 12000 / 3.5, 3000, null),
    HARD_TOP_3("Champion", "Place top 3 in %d events", QuestType.PLACE_TOP_3, 5, 11000 / 3.5, 2800, null),
    HARD_DAMAGE("Devastator", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 1000, 8500 / 3.5, 2200, createReward(Material.GOLDEN_APPLE, 16)),
    HARD_STARS("Netherstar Hoarder", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 20, 9500 / 3.5, 2400, createReward(Material.NETHER_STAR, 5)),
    HARD_SILVER("Silver Annihilator", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 150, 8000 / 3.5, 2100, createReward(Material.GOLDEN_APPLE, 6)),
    HARD_ENCHANTS("Master Enchanter", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 15, 8500 / 3.5, 2300, createReward(Material.EXP_BOTTLE, 64)),
    HARD_CRATES("Reward Hunter", "Open %d crates", QuestType.OPEN_CRATES, 15, 7500 / 3.5, 2100, createReward(Material.GOLDEN_APPLE, 8)),

    // === WEEKLY QUESTS (~4–8 hrs / week; $22k–$42k cash, ÷10.0 reward mult) ===
    WEEKLY_KILLS("Legendary Warrior", "Eliminate %d players this week", QuestType.KILL_PLAYERS, 200, 2200, 8000, createReward(Material.DIAMOND_CHESTPLATE, 1, Enchantment.PROTECTION_ENVIRONMENTAL, 4)),
    WEEKLY_CLAN("Clan Champion", "Get %d clan kills this week", QuestType.CLAN_KILLS, 150, 2600, 10000, createReward(Material.NETHER_STAR, 10)),
    WEEKLY_DAMAGE("Apex Predator", "Deal %d hearts this week", QuestType.DEAL_DAMAGE, 5000, 2800, 12000, null),
    WEEKLY_STARS("Star Magnate", "Collect %d stars this week", QuestType.COLLECT_NETHERSTARS, 50, 3000, 15000, createReward(Material.NETHER_STAR, 20)),
    WEEKLY_EVENTS("Event Legend", "Win %d events this week", QuestType.WIN_KOTH, 10, 3500, 18000, null),
    WEEKLY_COINS("Tycoon", "Earn $%d this week", QuestType.EARN_COINS, 200000, 3800, 20000, createReward(Material.GOLD_INGOT, 64)),
    WEEKLY_COMPLETE("Completionist", "Complete %d quests this week", QuestType.COMPLETE_QUESTS, 25, 4200, 25000, createReward(Material.DIAMOND, 32)),
    WEEKLY_VOTES("Apex Ambassador", "Vote %d times this week", QuestType.VOTE_SERVER, 20, 2400, 9000, createReward(Material.EMERALD, 16)),
    WEEKLY_CRATES("Vault Breaker", "Open %d crates this week", QuestType.OPEN_CRATES, 50, 2700, 11000, createReward(Material.GOLDEN_APPLE, 16));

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
    public CompetitiveQuest createQuest(QuestDifficulty difficulty, long expiryTime) {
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
            itemReward != null ? itemReward.clone() : null,
            expiryTime
        );
    }

    /**
     * Restores a quest from Mongo (same scaling as {@link #createQuest}).
     */
    public CompetitiveQuest restoreFromPersistence(QuestDifficulty difficulty, int progress, long expiryTime) {
        CompetitiveQuest q = createQuest(difficulty, expiryTime);
        q.setProgress(Math.min(progress, q.getTarget()));
        return q;
    }

    public static CompetitiveQuest fromPersistenceDocument(org.bson.Document d) {
        if (d == null || !d.containsKey("tpl")) return null;
        try {
            QuestTemplate tpl = QuestTemplate.valueOf(d.getString("tpl"));
            QuestDifficulty diff = QuestDifficulty.valueOf(d.getString("diff"));
            long exp = 0L;
            if (d.get("exp") instanceof Number) {
                exp = ((Number) d.get("exp")).longValue();
            }
            int prg = d.getInteger("prg", 0);
            return tpl.restoreFromPersistence(diff, prg, exp);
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

    /**
     * Gets a random template for the given difficulty
     */
    public static QuestTemplate getRandom(QuestDifficulty difficulty) {
        QuestTemplate[] templates = getTemplates(difficulty);
        return templates[ThreadLocalRandom.current().nextInt(templates.length)];
    }

    public String getName() { return name; }
    public QuestType getType() { return type; }
}
