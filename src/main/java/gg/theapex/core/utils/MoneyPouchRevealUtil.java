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
 * Factions-style money pouch reveal: obfuscated digits peel away right-to-left,
 * then a green formatted total.
 */
public final class MoneyPouchRevealUtil {

    private MoneyPouchRevealUtil() {}

    public static void play(ApexCore plugin, Player player, double amount,
                            MoneyPouchManager.Tier tier, Runnable onComplete) {
        if (player == null || !player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        int titleStay = Math.max(1, plugin.getConfig().getInt("money-pouches.animation.title-stay-ticks", 25));
        List<RevealFrame> frames = buildFrames(plugin, amount, titleStay);
        runFrame(plugin, player, frames, 0, onComplete);
    }

    private static void runFrame(ApexCore plugin, Player player, List<RevealFrame> frames,
                                   int index, Runnable onComplete) {
        if (!player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        if (index >= frames.size()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        RevealFrame frame = frames.get(index);
        TitleUtils.sendTitle(player, frame.title, "", 0, frame.titleStay, 5);

        if (frame.sound != null) {
            player.playSound(player.getLocation(), frame.sound, frame.volume, frame.pitch);
        }
        if (frame.finalFrame) {
            playFinalSound(plugin, player);
        }

        boolean last = index == frames.size() - 1;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (last) {
                if (onComplete != null) onComplete.run();
            } else {
                runFrame(plugin, player, frames, index + 1, onComplete);
            }
        }, frame.delayTicks);
    }

    private static List<RevealFrame> buildFrames(ApexCore plugin, double amount, int titleStay) {
        long whole = Math.max(0L, Math.round(amount));
        String digitsOnly = Long.toString(whole);
        int digitCount = digitsOnly.length();

        int baseDelay = Math.max(2, plugin.getConfig().getInt("money-pouches.animation.tick-delay", 6));
        int maxDelay = Math.max(baseDelay, plugin.getConfig().getInt("money-pouches.animation.tick-delay-max", 10));
        int finalPause = Math.max(2, plugin.getConfig().getInt("money-pouches.animation.final-pause-ticks", 14));

        List<RevealFrame> frames = new ArrayList<>();

        for (int revealed = 0; revealed <= digitCount; revealed++) {
            if (revealed == 0) {
                frames.add(new RevealFrame(
                        ChatColor.GREEN + "$" + ChatColor.MAGIC + digitsOnly,
                        baseDelay,
                        titleStay,
                        Sound.NOTE_PLING,
                        0.5f, 0.8f,
                        false
                ));
                continue;
            }

            if (revealed == digitCount) {
                frames.add(new RevealFrame(
                        ChatColor.GREEN + ChatColor.BOLD.toString() + "$"
                                + String.format(Locale.US, "%,d", whole),
                        finalPause,
                        titleStay + 8,
                        null,
                        0f, 0f,
                        true
                ));
                continue;
            }

            int hiddenLen = digitCount - revealed;
            String hidden = digitsOnly.substring(0, hiddenLen);
            String revealedPart = formatRevealSuffix(digitsOnly.substring(hiddenLen));
            int delay = digitDelay(revealed, digitCount, baseDelay, maxDelay);

            frames.add(new RevealFrame(
                    ChatColor.MAGIC + hidden + ChatColor.RESET + ChatColor.GREEN + revealedPart,
                    delay,
                    titleStay,
                    Sound.NOTE_STICKS,
                    0.55f, 0.85f + (revealed * 0.04f),
                    false
            ));
        }

        return frames;
    }

    /** Last one or two digits tick a little slower for tension without dragging the whole thing out. */
    private static int digitDelay(int revealed, int digitCount, int baseDelay, int maxDelay) {
        if (revealed >= digitCount - 1) {
            return maxDelay;
        }
        if (revealed == digitCount - 2 && digitCount > 2) {
            return baseDelay + ((maxDelay - baseDelay) / 2);
        }
        return baseDelay;
    }

    /** Inserts thousands separators once the revealed suffix is long enough (e.g. 0000 -> 0,000). */
    private static String formatRevealSuffix(String suffix) {
        if (suffix.length() <= 3) {
            return suffix;
        }
        int commaPos = suffix.length() - 3;
        return suffix.substring(0, commaPos) + "," + suffix.substring(commaPos);
    }

    private static void playFinalSound(ApexCore plugin, Player player) {
        String soundName = plugin.getConfig().getString("money-pouches.sound", "LEVEL_UP");
        float volume = (float) plugin.getConfig().getDouble("money-pouches.sound-volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("money-pouches.sound-pitch", 1.0);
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

    private static final class RevealFrame {
        final String title;
        final int delayTicks;
        final int titleStay;
        final Sound sound;
        final float volume;
        final float pitch;
        final boolean finalFrame;

        RevealFrame(String title, int delayTicks, int titleStay, Sound sound,
                    float volume, float pitch, boolean finalFrame) {
            this.title = title;
            this.delayTicks = delayTicks;
            this.titleStay = titleStay;
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.finalFrame = finalFrame;
        }
    }
}
