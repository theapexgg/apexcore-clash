package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MoneyPouchManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Factions-style money pouch reveal: obfuscated (&k) digits peel away right-to-left,
 * then a green formatted total title is shown.
 */
public final class MoneyPouchRevealUtil {

    private MoneyPouchRevealUtil() {}

    public static void play(ApexCore plugin, Player player, double amount, Runnable onComplete) {
        if (player == null || !player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        int tickDelay = Math.max(1, plugin.getConfig().getInt("money-pouches.animation.tick-delay", 4));
        int titleStay = Math.max(1, plugin.getConfig().getInt("money-pouches.animation.title-stay-ticks", 22));

        List<String> frames = buildFrames(amount);
        runFrame(plugin, player, frames, 0, titleStay, tickDelay, onComplete);
    }

    private static void runFrame(ApexCore plugin, Player player, List<String> frames, int index,
                                   int titleStay, int tickDelay, Runnable onComplete) {
        if (!player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        if (index >= frames.size()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        TitleUtils.sendTitle(player, frames.get(index), "", 0, titleStay, 0);

        if (index == frames.size() - 1) {
            playSound(plugin, player);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (onComplete != null) onComplete.run();
            }, tickDelay);
            return;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () ->
                runFrame(plugin, player, frames, index + 1, titleStay, tickDelay, onComplete), tickDelay);
    }

    private static List<String> buildFrames(double amount) {
        long whole = Math.max(0L, Math.round(amount));
        String digitsOnly = Long.toString(whole);
        List<String> frames = new ArrayList<>();

        for (int revealed = 0; revealed <= digitsOnly.length(); revealed++) {
            if (revealed == 0) {
                frames.add(ChatColor.MAGIC + digitsOnly);
                continue;
            }
            if (revealed == digitsOnly.length()) {
                frames.add(ChatColor.GREEN + "$" + String.format(Locale.US, "%,d", whole));
                continue;
            }

            int hiddenLen = digitsOnly.length() - revealed;
            String hidden = digitsOnly.substring(0, hiddenLen);
            String revealedPart = formatRevealSuffix(digitsOnly.substring(hiddenLen));
            frames.add(ChatColor.MAGIC + hidden + ChatColor.RESET + revealedPart);
        }
        return frames;
    }

    /** Inserts thousands separators once the revealed suffix is long enough (e.g. 0000 -> 0,000). */
    private static String formatRevealSuffix(String suffix) {
        if (suffix.length() <= 3) {
            return suffix;
        }
        int commaPos = suffix.length() - 3;
        return suffix.substring(0, commaPos) + "," + suffix.substring(commaPos);
    }

    private static void playSound(ApexCore plugin, Player player) {
        String soundName = plugin.getConfig().getString("money-pouches.sound", "LEVEL_UP");
        float volume = (float) plugin.getConfig().getDouble("money-pouches.sound-volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("money-pouches.sound-pitch", 0.8);
        try {
            Sound sound = Sound.valueOf(soundName.toUpperCase(Locale.ROOT));
            player.playSound(player.getLocation(), sound, volume, pitch);
        } catch (IllegalArgumentException ignored) {
            player.playSound(player.getLocation(), Sound.LEVEL_UP, volume, pitch);
        }
    }

    public static void sendOpenerMessage(ApexCore plugin, Player player, double amount) {
        String template = plugin.getConfig().getString(
                "money-pouches.chat-message", "&aYou received &l$%amount%&a!");
        player.sendMessage(ChatUtil.color(applyAmount(template, amount)));
    }

    public static void broadcastOpen(ApexCore plugin, MoneyPouchManager.Tier tier,
                                     String playerName, double amount) {
        if (tier == null || !tier.isBroadcast()) {
            return;
        }

        String message = applyPlaceholders(tier.getBroadcastMessage(), playerName, amount, tier);
        if (message == null || message.trim().isEmpty()) {
            return;
        }

        if (tier.isBroadcastFramed()) {
            broadcastFramedChevron(message);
        } else {
            Bukkit.broadcastMessage(ChatUtil.color(message));
        }
    }

    private static void broadcastFramedChevron(String bodyLine) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.center(ChatUtil.color("&6&lLARGE MONEY POUCH OPENED")));
        if (bodyLine != null && !bodyLine.trim().isEmpty()) {
            Bukkit.broadcastMessage(ChatUtil.color("  &8» " + bodyLine));
        }
        Bukkit.broadcastMessage("");
    }

    private static String applyPlaceholders(String template, String playerName, double amount,
                                            MoneyPouchManager.Tier tier) {
        if (template == null) return "";
        String formattedAmount = String.format(Locale.US, "%,.0f", amount);
        return template
                .replace("%player%", playerName)
                .replace("%amount%", formattedAmount)
                .replace("%tier%", ChatColor.stripColor(ChatUtil.color(tier.getDisplayName())));
    }

    private static String applyAmount(String template, double amount) {
        if (template == null) return "";
        return template.replace("%amount%", String.format(Locale.US, "%,.0f", amount));
    }
}
