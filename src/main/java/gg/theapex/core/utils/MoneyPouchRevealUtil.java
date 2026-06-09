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
 * Factions-style money pouch reveal: intro shuffle, obfuscated digits peeling right-to-left,
 * tension pauses, then a bold green payout total.
 */
public final class MoneyPouchRevealUtil {

    private MoneyPouchRevealUtil() {}

    public static void play(ApexCore plugin, Player player, double amount,
                            MoneyPouchManager.Tier tier, Runnable onComplete) {
        if (player == null || !player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        AnimationConfig config = AnimationConfig.from(plugin);
        List<RevealFrame> frames = buildFrames(plugin, amount, config);
        runFrame(plugin, player, frames, 0, config, onComplete);
    }

    private static void runFrame(ApexCore plugin, Player player, List<RevealFrame> frames,
                                 int index, AnimationConfig config, Runnable onComplete) {
        if (!player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        if (index >= frames.size()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        RevealFrame frame = frames.get(index);
        TitleUtils.sendTitle(
                player,
                frame.title,
                frame.subtitle,
                config.fadeInTicks,
                frame.titleStay,
                config.fadeOutTicks
        );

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
                runFrame(plugin, player, frames, index + 1, config, onComplete);
            }
        }, frame.delayTicks);
    }

    private static List<RevealFrame> buildFrames(ApexCore plugin, double amount, AnimationConfig config) {
        long whole = Math.max(0L, Math.round(amount));
        String digitsOnly = Long.toString(whole);
        int digitCount = digitsOnly.length();

        List<RevealFrame> frames = new ArrayList<>();

        // ── Intro: hold fully hidden, then rapid shuffle ticks (slot-machine feel) ──
        frames.add(new RevealFrame(
                buildHiddenTitle(digitsOnly),
                "&7Rolling...",
                config.introHoldTicks,
                config.titleStayTicks,
                Sound.NOTE_BASS,
                0.45f, 0.55f,
                false
        ));

        for (int i = 0; i < config.introShuffleFrames; i++) {
            float pitch = 0.9f + (i * 0.06f);
            frames.add(new RevealFrame(
                    buildHiddenTitle(digitsOnly),
                    "&8&o???",
                    config.introShuffleDelay,
                    config.titleStayTicks,
                    Sound.NOTE_PLING,
                    0.35f, pitch,
                    false
            ));
        }

        // ── Digit reveal: shuffle tension → peel one digit from the right ──
        for (int revealed = 1; revealed <= digitCount; revealed++) {
            if (revealed < digitCount) {
                for (int s = 0; s < config.betweenDigitShuffleFrames; s++) {
                    float pitch = 1.0f + (revealed * 0.05f) + (s * 0.03f);
                    frames.add(new RevealFrame(
                            buildPartialTitle(digitsOnly, revealed - 1),
                            "&7&o" + revealed + "/" + digitCount,
                            config.betweenDigitShuffleDelay,
                            config.titleStayTicks,
                            Sound.ORB_PICKUP,
                            0.3f, pitch,
                            false
                    ));
                }
            } else if (digitCount > 1) {
                // Brief pause before the last digit — biggest tension beat
                frames.add(new RevealFrame(
                        buildPartialTitle(digitsOnly, revealed - 1),
                        "&6&lAlmost there...",
                        config.preFinalPauseTicks,
                        config.titleStayTicks + 4,
                        Sound.NOTE_PLING,
                        0.5f, 1.6f,
                        false
                ));
            }

            boolean isFinalDigit = revealed == digitCount;
            int delay = digitDelay(revealed, digitCount, config);
            frames.add(new RevealFrame(
                    isFinalDigit
                            ? ChatColor.GREEN + ChatColor.BOLD.toString() + "$"
                            + String.format(Locale.US, "%,d", whole)
                            : buildPartialTitle(digitsOnly, revealed),
                    isFinalDigit ? "&a&lJACKPOT!" : "&eRevealing...",
                    isFinalDigit ? config.finalPauseTicks : delay,
                    isFinalDigit ? config.titleStayTicks + 12 : config.titleStayTicks,
                    isFinalDigit ? null : Sound.NOTE_STICKS,
                    0.55f, 0.9f + (revealed * 0.05f),
                    isFinalDigit
            ));
        }

        return frames;
    }

    /** Fully obfuscated amount — classic §k50000 look. */
    private static String buildHiddenTitle(String digitsOnly) {
        return ChatColor.GREEN + "$" + ChatColor.MAGIC + digitsOnly;
    }

    /** Partial reveal: hidden left digits obfuscated, revealed suffix in green. */
    private static String buildPartialTitle(String digitsOnly, int revealedCount) {
        if (revealedCount <= 0) {
            return buildHiddenTitle(digitsOnly);
        }
        int hiddenLen = digitsOnly.length() - revealedCount;
        String hidden = digitsOnly.substring(0, hiddenLen);
        String revealedPart = formatRevealSuffix(digitsOnly.substring(hiddenLen));
        return ChatColor.MAGIC + hidden + ChatColor.RESET + ChatColor.GREEN + revealedPart;
    }

    /** Last one or two digits linger longer for tension. */
    private static int digitDelay(int revealed, int digitCount, AnimationConfig config) {
        if (revealed >= digitCount) {
            return config.finalPauseTicks;
        }
        if (revealed >= digitCount - 1) {
            return config.tickDelayMax;
        }
        if (revealed == digitCount - 2 && digitCount > 2) {
            return config.tickDelay + ((config.tickDelayMax - config.tickDelay) * 2 / 3);
        }
        return config.tickDelay;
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

    private static final class AnimationConfig {
        final int introHoldTicks;
        final int introShuffleFrames;
        final int introShuffleDelay;
        final int betweenDigitShuffleFrames;
        final int betweenDigitShuffleDelay;
        final int tickDelay;
        final int tickDelayMax;
        final int preFinalPauseTicks;
        final int finalPauseTicks;
        final int titleStayTicks;
        final int fadeInTicks;
        final int fadeOutTicks;

        AnimationConfig(int introHoldTicks, int introShuffleFrames, int introShuffleDelay,
                        int betweenDigitShuffleFrames, int betweenDigitShuffleDelay,
                        int tickDelay, int tickDelayMax, int preFinalPauseTicks, int finalPauseTicks,
                        int titleStayTicks, int fadeInTicks, int fadeOutTicks) {
            this.introHoldTicks = introHoldTicks;
            this.introShuffleFrames = introShuffleFrames;
            this.introShuffleDelay = introShuffleDelay;
            this.betweenDigitShuffleFrames = betweenDigitShuffleFrames;
            this.betweenDigitShuffleDelay = betweenDigitShuffleDelay;
            this.tickDelay = tickDelay;
            this.tickDelayMax = tickDelayMax;
            this.preFinalPauseTicks = preFinalPauseTicks;
            this.finalPauseTicks = finalPauseTicks;
            this.titleStayTicks = titleStayTicks;
            this.fadeInTicks = fadeInTicks;
            this.fadeOutTicks = fadeOutTicks;
        }

        static AnimationConfig from(ApexCore plugin) {
            String base = "money-pouches.animation.";
            return new AnimationConfig(
                    Math.max(4, plugin.getConfig().getInt(base + "intro-hold-ticks", 14)),
                    Math.max(0, plugin.getConfig().getInt(base + "intro-shuffle-frames", 10)),
                    Math.max(2, plugin.getConfig().getInt(base + "intro-shuffle-tick-delay", 4)),
                    Math.max(0, plugin.getConfig().getInt(base + "between-digit-shuffle-frames", 3)),
                    Math.max(2, plugin.getConfig().getInt(base + "between-digit-shuffle-delay", 3)),
                    Math.max(4, plugin.getConfig().getInt(base + "tick-delay", 9)),
                    Math.max(6, plugin.getConfig().getInt(base + "tick-delay-max", 16)),
                    Math.max(6, plugin.getConfig().getInt(base + "pre-final-pause-ticks", 18)),
                    Math.max(8, plugin.getConfig().getInt(base + "final-pause-ticks", 24)),
                    Math.max(8, plugin.getConfig().getInt(base + "title-stay-ticks", 32)),
                    Math.max(0, plugin.getConfig().getInt(base + "title-fade-in-ticks", 4)),
                    Math.max(2, plugin.getConfig().getInt(base + "title-fade-out-ticks", 8))
            );
        }
    }

    private static final class RevealFrame {
        final String title;
        final String subtitle;
        final int delayTicks;
        final int titleStay;
        final Sound sound;
        final float volume;
        final float pitch;
        final boolean finalFrame;

        RevealFrame(String title, String subtitle, int delayTicks, int titleStay, Sound sound,
                    float volume, float pitch, boolean finalFrame) {
            this.title = title;
            this.subtitle = subtitle != null ? ChatUtil.color(subtitle) : "";
            this.delayTicks = delayTicks;
            this.titleStay = titleStay;
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.finalFrame = finalFrame;
        }
    }
}
