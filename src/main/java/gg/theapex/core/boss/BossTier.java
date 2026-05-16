package gg.theapex.core.boss;

import org.bukkit.entity.EntityType;

/**
 * Static metadata for each boss tier. No logic — consumed by BossEvent and BossManager.
 */
public enum BossTier {

    TIER_1(
        "tier1",
        "&e&lWarden Scout",
        "Warden Scout",
        "&e",
        EntityType.ZOMBIE,
        1000.0,
        3,
        false
    ),
    TIER_2(
        "tier2",
        "&6&lIron Sovereign",
        "Iron Sovereign",
        "&6",
        EntityType.IRON_GOLEM,
        4000.0,
        5,
        false
    ),
    TIER_3(
        "tier3",
        "&5&lThe APEX Overlord",
        "APEX Overlord",
        "&5",
        EntityType.IRON_GOLEM,
        15000.0,
        5,
        true
    );

    /** Config section key, e.g. {@code boss.tiers.tier1.*} */
    public final String configKey;

    /** Colored display name for broadcasts, action bar, scoreboard. */
    public final String displayName;

    /** Plain name for compact scoreboard lines (no color codes). */
    public final String plainName;

    /** Primary color tag for phase/alert messages, e.g. {@code &e}, {@code &6}, {@code &5}. */
    public final String colorTag;

    /** Entity used as the boss body. */
    public final EntityType entityType;

    /** Default max health — overridable via config. */
    public final double baseHealth;

    /** How many placement ranks receive individual rewards (3 for T1, 5 for T2/T3). */
    public final int topSlots;

    /** Whether this tier drops a death chest on kill. */
    public final boolean hasDeathChest;

    BossTier(String configKey, String displayName, String plainName, String colorTag,
             EntityType entityType, double baseHealth, int topSlots, boolean hasDeathChest) {
        this.configKey    = configKey;
        this.displayName  = displayName;
        this.plainName    = plainName;
        this.colorTag     = colorTag;
        this.entityType   = entityType;
        this.baseHealth   = baseHealth;
        this.topSlots     = topSlots;
        this.hasDeathChest = hasDeathChest;
    }

    /**
     * Parse from the config key string (e.g. "tier1", "tier2", "tier3").
     * Returns null if unrecognised.
     */
    public static BossTier fromKey(String key) {
        if (key == null) return null;
        for (BossTier t : values()) {
            if (t.configKey.equalsIgnoreCase(key)) return t;
        }
        return null;
    }
}
