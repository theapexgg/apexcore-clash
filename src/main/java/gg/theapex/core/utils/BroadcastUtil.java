package gg.theapex.core.utils;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

/**
 * Minimal, reusable broadcast templates for KitPvP server events.
 *
 * Format convention:
 *   (blank)
 *   (centered bold title line)
 *   (body lines — 2-space indent + &8│ prefix)
 *   (blank)
 *
 * All public methods handle ChatColor translation internally — callers may pass
 * raw & codes or pre-translated strings.
 */
public final class BroadcastUtil {

    private BroadcastUtil() {}

    // ── Core framed broadcast ─────────────────────────────────────────────────

    /**
     * Send a clean event message to all online players.
     *
     * @param titleLine  Bold colored title — e.g. "&c&lTHE JUGGERNAUT"
     * @param bodyLines  0-N additional detail lines shown below the title
     */
    public static void frame(String titleLine, String... bodyLines) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(titleLine)));
        for (String line : bodyLines) {
            if (line != null && !line.isEmpty()) {
                Bukkit.broadcastMessage(ChatUtil.color("  &8│ " + line));
            }
        }
        Bukkit.broadcastMessage("");
    }

    /**
     * Multi-line broadcast with blank spacing only — no framing.
     * Use for win announcements and results where centering stands alone.
     */
    public static void spaced(String titleLine, String... bodyLines) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(titleLine)));
        for (String line : bodyLines) {
            if (line != null && !line.isEmpty()) {
                Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color(line)));
            }
        }
        Bukkit.broadcastMessage("");
    }

    // ── Named-event convenience wrappers ─────────────────────────────────────

    /**
     * Single-line follow-up message (no dividers) — use for inline status updates.
     * Matches core chat branding ({@code &6&lAPEX &8|}).
     */
    public static void inline(String message) {
        Bukkit.broadcastMessage(ChatUtil.channel("APEX") + ChatUtil.color(message));
    }
}
