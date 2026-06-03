package gg.theapex.core.utils;

import org.bukkit.Bukkit;

/**
 * Shared APEX KitPvP messaging: clean indented blocks (no strikethrough rails)
 * and compact action-bar fragments.
 */
public final class ApexTheme {

    private ApexTheme() {}

    /**
     * Global broadcast: blank line, 2-space indented title + body, blank line.
     * Pass raw {@code &} color codes; lines are translated with {@link ChatUtil#color(String)}.
     */
    public static void announce(String titleLine, String... body) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.color("  " + titleLine));
        if (body != null) {
            for (String line : body) {
                if (line != null && !line.isEmpty()) {
                    Bukkit.broadcastMessage(ChatUtil.color("  " + line));
                }
            }
        }
        Bukkit.broadcastMessage("");
    }

    /** One indented chat line (no extra blank lines). */
    public static void line(String rawAmpersandLine) {
        Bukkit.broadcastMessage(ChatUtil.color("  " + rawAmpersandLine));
    }

    /** Warzone boss HUD segment (already translated). */
    public static String barBoss(String detailWithAmpersands) {
        return ChatUtil.color("&6&lAPEX &8| &6&lJuggernaut &8| " + detailWithAmpersands);
    }

    /** Supply drop ticker (already translated). */
    public static String barSupplyTicker(int cratesLeft, long mins, long secs) {
        return ChatUtil.color("&6&lAPEX &8» &7Caches &f" + cratesLeft + " &8| &c"
                + mins + ":" + String.format("%02d", secs));
    }

    /** Raw {@code &} suffix for merging into combat bar (CombatManager translates the full line). */
    public static String envoyCombatSuffixRaw(int cratesLeft, long mins, long secs) {
        return "&6&lAPEX &8» &f" + cratesLeft + " &7caches &8| &c" + mins + ":" + String.format("%02d", secs);
    }

    // ── Season 2 broadcast helpers ────────────────────────────────────────────

    /** {@code &6&l» } prefix + translated body — for inline event/economy messages. */
    public static String prefix(String body) {
        return ChatUtil.color("&6&l» &r" + body);
    }

    /** Broadcast a single {@code &6&l» } prefixed line. */
    public static void broadcast(String body) {
        Bukkit.broadcastMessage(prefix(body));
    }

    /** Boss tier scoreboard segment (already translated). */
    public static String barBossTier(String tierName, String detail) {
        return ChatUtil.color("&6&l" + tierName.toUpperCase() + " &8| " + detail);
    }

    /** Outpost capture bar segment. */
    public static String barOutpost(String outpostName, String capturer, int pct) {
        return ChatUtil.color("&6&lOUTPOST &8| &e" + outpostName + " &8| &7" + capturer + " &8| &c" + pct + "%");
    }

    /** Post-capture lock bar (status may include color codes, e.g. {@code &aDEFEND}). */
    public static String barOutpostLock(String outpostName, String status, String timeLeft) {
        return ChatUtil.color("&6&lOUTPOST &8| &e" + outpostName + " &8| " + status + " &8| &f" + timeLeft);
    }

    /** Solo player in a capture zone without a clan. */
    public static String barOutpostSolo(String outpostName) {
        return ChatUtil.color("&6&lOUTPOST &8| &e" + outpostName + " &8| &7Join a clan to cap");
    }

    /** KoTH capture bar segment. */
    public static String barKoth(String hillName, String capturer, String progress) {
        return ChatUtil.color("&6&lKOTH &8| &e" + hillName + " &8| &7" + capturer + " &8| &c" + progress);
    }

    /** Warzone Target — marked player HUD. */
    public static String barTargetMarked(String timeLeft, String bountyFormatted) {
        return ChatUtil.color("&6&lTARGET &8| &cSurvive &f" + timeLeft + " &8| &6$" + bountyFormatted);
    }

    /** Warzone Target — hunters in the same world. */
    public static String barTargetTrack(String targetName, int distanceMeters, String timeLeft) {
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName
                + " &8| &f" + distanceMeters + "m &8| &7" + timeLeft);
    }

    /** Warzone Target — hunters in another world. */
    public static String barTargetRemote(String targetName, String timeLeft) {
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName + " &8| &7" + timeLeft);
    }

    /** Lottery ticket buy / draw segment. */
    public static String lotteryLine(String detail) {
        return ChatUtil.color("&6&lLOTTERY &8| " + detail);
    }
}
