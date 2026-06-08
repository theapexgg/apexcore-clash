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
                if (line == null) {
                    Bukkit.broadcastMessage("");
                } else if (!line.isEmpty()) {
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

    /** Outpost capture / contest HUD — {@code OUTPOST »} channel style. */
    public static String barOutpost(String outpostName, String verb, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        return ChatUtil.channel("OUTPOST") + ChatUtil.color(outpostVerbColor(verb) + verb
                + " &f" + outpostName + " &8· &e" + clamped + "%");
    }

    /** Post-capture lock bar — {@code OUTPOST »} channel style. */
    public static String barOutpostLock(String outpostName, boolean owner, String timeLeft) {
        if (owner) {
            return ChatUtil.channel("OUTPOST") + ChatUtil.color("&aHold &f" + outpostName + " &8· &a" + timeLeft);
        }
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&f" + outpostName + " &8· &c&lLocked &7" + timeLeft);
    }

    /** Solo player in a capture zone without a clan. */
    public static String barOutpostSolo(String outpostName) {
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&7Need a clan to cap &e" + outpostName);
    }

    private static String outpostVerbColor(String verb) {
        if (verb == null) return "&7";
        switch (verb) {
            case "Defending":
            case "Securing":
                return "&a";
            case "Capturing":
                return "&e";
            case "Contesting":
            case "Attacking":
            case "Fighting for":
                return "&c";
            default:
                return "&7";
        }
    }

    /** KoTH capture bar segment. */
    public static String barKoth(String hillName, String capturer, String progress) {
        return ChatUtil.color("&6&lKOTH &8| &e" + hillName + " &8| &7" + capturer + " &8| &c" + progress);
    }

    /** Warzone Target — marked player HUD. {@code timeColored} should include its own color codes. */
    public static String barTargetMarked(String timeColored, String bountyFormatted, int clanPoints) {
        return ChatUtil.color("&6&lTARGET &8| &c&lMARKED &8| " + timeColored
                + " &8| &a$" + bountyFormatted + " &8+ &6" + clanPoints + " CP");
    }

    /** Warzone Target — hunters in the same world. {@code timeColored} should include its own color codes. */
    public static String barTargetTrack(String targetName, int distanceMeters, String timeColored, String bountyFormatted) {
        String distColor = distanceMeters <= 30 ? "&c" : (distanceMeters <= 80 ? "&e" : "&f");
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName
                + " &8| " + distColor + distanceMeters + "m"
                + " &8| &a$" + bountyFormatted + " &8| " + timeColored);
    }

    /** Warzone Target — hunters in another world. {@code timeColored} should include its own color codes. */
    public static String barTargetRemote(String targetName, String timeColored, String bountyFormatted) {
        return ChatUtil.color("&6&lTARGET &8| &c" + targetName
                + " &8| &7Warzone &8| &a$" + bountyFormatted + " &8| " + timeColored);
    }

    /** Lottery ticket buy / draw segment. */
    public static String lotteryLine(String detail) {
        return ChatUtil.color("&6&lLOTTERY &8| " + detail);
    }
}
