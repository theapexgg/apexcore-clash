package gg.theapex.core.utils;

import org.bukkit.entity.Player;

public class ExperienceManager {
    public static int getTotalExperience(Player player) {
        int level = player.getLevel();
        int xpAtLevel = getXpForLevel(level);
        float progress = player.getExp();
        int xpForNextLevel = getXpForNextLevel(level);
        return xpAtLevel + (int) (progress * xpForNextLevel);
    }

    public static void setTotalExperience(Player player, int amount) {
        player.setExp(0.0f);
        player.setLevel(0);
        player.giveExp(amount);
    }

    private static int getXpForLevel(int level) {
        if (level <= 16) return level * level + 6 * level;
        if (level <= 31) return (int) (2.5 * level * level - 40.5 * level + 360);
        return (int) (4.5 * level * level - 162.5 * level + 2220);
    }

    private static int getXpForNextLevel(int level) {
        if (level <= 15) return 2 * level + 7;
        if (level <= 30) return 5 * level - 38;
        return 9 * level - 158;
    }
}
