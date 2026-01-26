package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

/**
 * NametagHook - Production Ready
 * Handles visual suffixes above player heads (Nametags).
 *
 * 1.8 LIMIT: 16 Characters max for suffix.
 * LOGIC:
 * Priority 1: Target Event Bounty
 * Priority 2: Class Tag (Bard/Archer)
 * Priority 3: Server Bounty (Player Head Bounty)
 * Priority 4: Clan Tag
 */
public class NametagHook {

    public static void update(Player player, Clan clan) {
        update(player, clan, null);
    }

    public static void update(Player player, String customSuffix) {
        update(player, null, customSuffix);
    }

    /**
     * Master Update Method
     */
    public static void update(Player player, Clan clan, String customSuffix) {
        try {
            // 1. Safety Checks
            if (TabAPI.getInstance() == null) return;
            if (ApexCore.getInstance() == null) return;

            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(player.getUniqueId());
            if (tabPlayer == null) return;

            String finalSuffix;

            // --- PRIORITY 2: CLASS TAG ---
            if (customSuffix != null && !customSuffix.isEmpty()) {
                finalSuffix = customSuffix;
            }
            // --- PRIORITY 3: SERVER BOUNTY ---
            else if (ApexCore.getInstance().getPlayerDataManager().getData(player).getBounty() > 0) {
                double bountyVal = ApexCore.getInstance().getPlayerDataManager().getData(player).getBounty();

                // INVADED STYLE LOGIC
                if (bountyVal >= 1000) {
                    // Over 1k: Bold Gold + Shortened (e.g., " &6&l$1.5k")
                    finalSuffix = ChatColor.translateAlternateColorCodes('&', " &6&l$" + formatShort(bountyVal));
                } else {
                    // Under 1k: Normal Gold + Full Number (e.g., " &6$500")
                    finalSuffix = ChatColor.translateAlternateColorCodes('&', " &6$" + (int) bountyVal);
                }
            }
            // --- PRIORITY 4: CLAN TAG ---
            else if (clan != null) {
                finalSuffix = " §8[§7" + clan.getName() + "§8]";
            }
            // --- EMPTY ---
            else {
                finalSuffix = "";
            }

            // 3. Apply to NAMETAG (Above Head)
            if (TabAPI.getInstance().getNameTagManager() != null) {
                // Enforce the 16-char limit check strictly
                if (finalSuffix.length() > 16) {
                    finalSuffix = finalSuffix.substring(0, 16);
                }
                TabAPI.getInstance().getNameTagManager().setSuffix(tabPlayer, finalSuffix);
            }

        } catch (NoClassDefFoundError | Exception ignored) {
            // Gracefully handle TAB plugin reloading or missing API
        }
    }

    // Helper to compress numbers for 16-char limit
    private static String formatShort(double value) {
        if (value >= 1000) {
            return String.format("%.1fk", value / 1000.0);
        }
        return String.valueOf((int) value);
    }
}
