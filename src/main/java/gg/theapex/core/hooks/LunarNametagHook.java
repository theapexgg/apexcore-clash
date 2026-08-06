package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Lunar Client (Apollo) integration: renders the team tag on a line
 * <b>above</b> the username for Lunar Client viewers. Players without a
 * team get their nametag reset (vanilla rendering, nothing extra shown).
 *
 * All Apollo API references live in the nested {@link Bridge} class so this
 * hook is a silent no-op when the Apollo-Bukkit plugin is not installed.
 */
public final class LunarNametagHook {

    /** null = not checked yet; TRUE/FALSE cached after first use. */
    private static Boolean apolloPresent;

    private LunarNametagHook() {}

    private static boolean isAvailable() {
        if (apolloPresent == null) {
            apolloPresent = Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit");
        }
        return apolloPresent;
    }

    /** Re-check on reloads / late enables. */
    public static void invalidate() {
        apolloPresent = null;
    }

    /**
     * Pushes the player's team tag (or a reset when {@code clan} is null)
     * to every Lunar Client viewer.
     */
    public static void updateTeamTag(Player player, Clan clan) {
        if (player == null || !isAvailable()) return;
        try {
            Bridge.apply(player, clan);
        } catch (NoClassDefFoundError | Exception ignored) {
            // Apollo missing or API mismatch — never break nametag flow.
        }
    }

    /** Re-broadcasts every online player's team tag (used after joins). */
    public static void refreshAll() {
        if (!isAvailable()) return;
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getClanManager() == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            updateTeamTag(online, plugin.getClanManager().getClanByPlayer(online));
        }
    }

    // ── Apollo API isolation ─────────────────────────────────────────────────

    private static final class Bridge {

        static void apply(Player player, Clan clan) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;

            if (clan == null) {
                // Teamless: fall back to vanilla/TAB rendering (rank prefix and
                // bounty suffix are still visible through the normal nametag).
                module.resetNametag(
                        com.lunarclient.apollo.recipients.Recipients.ofEveryone(),
                        player.getUniqueId());
                return;
            }

            String tag = clan.getTag();
            String display = (tag != null && !tag.isEmpty()) ? tag.toUpperCase() : clan.getName();
            String clanColor = clan.getNametagColorCode() != null
                    ? "\u00A7" + clan.getNametagColorCode()
                    : "\u00A77";

            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

            net.kyori.adventure.text.Component tagLine = legacy.deserialize(
                    "\u00A78[" + clanColor + display + "\u00A78]");

            // Mirror what non-Lunar players see: rank prefix + rank-coloured name
            // + bounty suffix, all on the username line.
            String namePart;
            ApexCore plugin = ApexCore.getInstance();
            if (plugin != null && plugin.getChatTagManager() != null) {
                namePart = plugin.getChatTagManager().getVaultPrefix(player)
                        + plugin.getChatTagManager().getRankColoredName(player);
            } else {
                namePart = player.getName();
            }
            net.kyori.adventure.text.Component nameLine = legacy.deserialize(
                    namePart + NametagHook.getBountySuffix(player));

            java.util.List<net.kyori.adventure.text.Component> lines =
                    new java.util.ArrayList<net.kyori.adventure.text.Component>();
            lines.add(tagLine);
            lines.add(nameLine);

            module.overrideNametag(
                    com.lunarclient.apollo.recipients.Recipients.ofEveryone(),
                    player.getUniqueId(),
                    com.lunarclient.apollo.module.nametag.Nametag.builder()
                            .lines(lines)
                            .build());
        }
    }
}
