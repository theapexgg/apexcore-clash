package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MoneyPouchManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Factions-style money pouch reveal: ender-chest open feel, obfuscated digits peel away
 * right-to-left with escalating tension, then a green formatted total.
 */
public final class MoneyPouchRevealUtil {

    private MoneyPouchRevealUtil() {}

    public static void play(ApexCore plugin, Player player, double amount,
                            MoneyPouchManager.Tier tier, Runnable onComplete) {
        if (player == null || !player.isOnline()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        int titleStay = Math.max(1, plugin.getConfig().getInt("money-pouches.animation.title-stay-ticks", 40));
        List<RevealFrame> frames = buildFrames(plugin, amount, tier, titleStay);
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
        TitleUtils.sendTitle(player, frame.title, frame.subtitle, 0, frame.titleStay, 8);

        if (frame.actionBar != null) {
            ActionBar.send(player, frame.actionBar);
        }

        playFrameSound(player, frame);
        if (frame.particles) {
            spawnRevealParticles(player);
        }
        if (frame.celebration) {
            playCelebration(plugin, player);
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

    private static List<RevealFrame> buildFrames(ApexCore plugin, double amount,
                                                 MoneyPouchManager.Tier tier, int titleStay) {
        long whole = Math.max(0L, Math.round(amount));
        String digitsOnly = Long.toString(whole);
        int digitCount = Math.max(1, digitsOnly.length());

        int baseDelay = Math.max(2, plugin.getConfig().getInt("money-pouches.animation.tick-delay", 8));
        int maxDelay = Math.max(baseDelay, plugin.getConfig().getInt("money-pouches.animation.tick-delay-max", 18));
        int shimmerFrames = Math.max(0, plugin.getConfig().getInt("money-pouches.animation.shimmer-frames", 6));
        int shimmerDelay = Math.max(2, plugin.getConfig().getInt("money-pouches.animation.shimmer-delay", 8));
        int finalPause = Math.max(4, plugin.getConfig().getInt("money-pouches.animation.final-pause-ticks", 35));

        TierStyle style = TierStyle.from(tier);
        shimmerFrames += style.extraShimmer;
        finalPause += style.extraFinalPause;

        String tierLabel = tier != null ? ChatUtil.color(tier.getDisplayName()) : "&6&lMoney Pouch";
        List<RevealFrame> frames = new ArrayList<>();

        frames.add(new RevealFrame(
                ChatColor.DARK_GRAY + "$" + ChatColor.MAGIC + repeat('?', digitCount + 2),
                tierLabel,
                null,
                baseDelay + 6,
                titleStay,
                Sound.ENDERMAN_TELEPORT,
                0.7f, 0.85f,
                false, false
        ));

        for (int i = 0; i < shimmerFrames; i++) {
            float pitch = 0.7f + (i * 0.08f);
            frames.add(new RevealFrame(
                    style.accent + "$" + ChatColor.MAGIC + randomDigits(digitCount),
                    "&e&lREVEALING...",
                    buildProgressBar(i + 1, shimmerFrames + digitCount + 2, style.accentRaw),
                    shimmerDelay,
                    titleStay,
                    Sound.NOTE_PLING,
                    0.55f, pitch,
                    true, false
            ));
        }

        int progressBase = shimmerFrames;
        for (int revealed = 0; revealed <= digitCount; revealed++) {
            int progressIndex = progressBase + revealed + 1;
            int totalSteps = shimmerFrames + digitCount + 2;

            if (revealed == 0) {
                frames.add(new RevealFrame(
                        style.accent + "$" + ChatColor.MAGIC + digitsOnly,
                        "&e&lREVEALING...",
                        buildProgressBar(progressIndex, totalSteps, style.accentRaw),
                        baseDelay + 2,
                        titleStay,
                        Sound.NOTE_BASS,
                        0.65f, 0.9f,
                        true, false
                ));
                continue;
            }

            int delay = escalatingDelay(revealed, digitCount, baseDelay, maxDelay, style.delayBonus);
            boolean lastDigit = revealed == digitCount;

            if (lastDigit) {
                frames.add(new RevealFrame(
                        ChatColor.GOLD + ChatColor.BOLD.toString() + "$"
                                + ChatColor.MAGIC + digitsOnly.substring(0, Math.max(0, digitCount - 1))
                                + ChatColor.RESET + ChatColor.GOLD + ChatColor.BOLD
                                + digitsOnly.substring(Math.max(0, digitCount - 1)),
                        "&6&l◆ &e&lJACKPOT &6&l◆",
                        buildProgressBar(totalSteps - 1, totalSteps, style.accentRaw),
                        delay + 4,
                        titleStay + 10,
                        Sound.NOTE_PLING,
                        1.0f, 1.8f,
                        true, false
                ));

                frames.add(new RevealFrame(
                        ChatColor.GREEN + ChatColor.BOLD.toString() + "$"
                                + String.format(Locale.US, "%,d", whole),
                        style.accent + ChatColor.BOLD + "POUCH OPENED!",
                        "&a&l+" + String.format(Locale.US, "%,d", whole) + " &7deposited",
                        finalPause,
                        titleStay + 25,
                        null,
                        0f, 0f,
                        true, true
                ));
                continue;
            }

            int hiddenLen = digitCount - revealed;
            String hidden = digitsOnly.substring(0, hiddenLen);
            String revealedPart = formatRevealSuffix(digitsOnly.substring(hiddenLen));
            frames.add(new RevealFrame(
                    ChatColor.MAGIC + hidden + ChatColor.RESET + style.accent + revealedPart,
                    "&e&lREVEALING...",
                    buildProgressBar(progressIndex, totalSteps, style.accentRaw),
                    delay,
                    titleStay,
                    Sound.NOTE_STICKS,
                    0.75f, 0.95f + (revealed * 0.06f),
                    true, false
            ));
        }

        return frames;
    }

    private static int escalatingDelay(int revealed, int digitCount, int baseDelay, int maxDelay, int bonus) {
        if (digitCount <= 1) {
            return baseDelay + bonus;
        }
        float progress = revealed / (float) digitCount;
        float eased = progress * progress;
        return Math.min(maxDelay + bonus, baseDelay + bonus + Math.round(eased * (maxDelay - baseDelay)));
    }

    private static String buildProgressBar(int step, int total, String accent) {
        int width = 20;
        int filled = Math.max(0, Math.min(width, Math.round((step / (float) total) * width)));
        StringBuilder bar = new StringBuilder("&8[");
        for (int i = 0; i < width; i++) {
            bar.append(i < filled ? accent + "|" : "&7|");
        }
        bar.append("&8]");
        return bar.toString();
    }

    private static String randomDigits(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ThreadLocalRandom.current().nextInt(10));
        }
        return sb.toString();
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    /** Inserts thousands separators once the revealed suffix is long enough (e.g. 0000 -> 0,000). */
    private static String formatRevealSuffix(String suffix) {
        if (suffix.length() <= 3) {
            return suffix;
        }
        int commaPos = suffix.length() - 3;
        return suffix.substring(0, commaPos) + "," + suffix.substring(commaPos);
    }

    private static void playFrameSound(Player player, RevealFrame frame) {
        if (frame.sound == null) return;
        player.playSound(player.getLocation(), frame.sound, frame.volume, frame.pitch);
    }

    private static void playCelebration(ApexCore plugin, Player player) {
        Location loc = player.getLocation();
        player.playSound(loc, Sound.LEVEL_UP, 1.0f, 1.0f);
        player.playSound(loc, Sound.FIREWORK_BLAST, 0.85f, 1.2f);
        player.playSound(loc, Sound.ORB_PICKUP, 0.9f, 1.4f);

        String soundName = plugin.getConfig().getString("money-pouches.sound", "LEVEL_UP");
        float volume = (float) plugin.getConfig().getDouble("money-pouches.sound-volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("money-pouches.sound-pitch", 1.0);
        try {
            Sound configured = Sound.valueOf(soundName.toUpperCase(Locale.ROOT));
            if (configured != Sound.LEVEL_UP) {
                player.playSound(loc, configured, volume, pitch);
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static void spawnRevealParticles(Player player) {
        Location eye = player.getEyeLocation();
        player.getWorld().spigot().playEffect(
                eye.clone().add(0, -0.2, 0),
                Effect.HAPPY_VILLAGER, 0, 0,
                0.35f, 0.25f, 0.35f, 0.02f,
                2, 24
        );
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
        final String subtitle;
        final String actionBar;
        final int delayTicks;
        final int titleStay;
        final Sound sound;
        final float volume;
        final float pitch;
        final boolean particles;
        final boolean celebration;

        RevealFrame(String title, String subtitle, String actionBar, int delayTicks, int titleStay,
                    Sound sound, float volume, float pitch, boolean particles, boolean celebration) {
            this.title = title;
            this.subtitle = subtitle != null ? ChatUtil.color(subtitle) : "";
            this.actionBar = actionBar != null ? ChatUtil.color(actionBar) : null;
            this.delayTicks = delayTicks;
            this.titleStay = titleStay;
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.particles = particles;
            this.celebration = celebration;
        }
    }

    private static final class TierStyle {
        final String accent;
        final String accentRaw;
        final int extraShimmer;
        final int extraFinalPause;
        final int delayBonus;

        private TierStyle(String accent, String accentRaw, int extraShimmer, int extraFinalPause, int delayBonus) {
            this.accent = accent;
            this.accentRaw = accentRaw;
            this.extraShimmer = extraShimmer;
            this.extraFinalPause = extraFinalPause;
            this.delayBonus = delayBonus;
        }

        static TierStyle from(MoneyPouchManager.Tier tier) {
            if (tier == null) {
                return new TierStyle(ChatColor.GOLD.toString(), "&6", 0, 0, 0);
            }
            switch (tier.getId()) {
                case "medium":
                    return new TierStyle(ChatColor.YELLOW.toString(), "&e", 2, 8, 2);
                case "large":
                    return new TierStyle(ChatColor.GOLD + "" + ChatColor.BOLD, "&6&l", 5, 18, 4);
                default:
                    return new TierStyle(ChatColor.GREEN.toString(), "&a", 0, 0, 0);
            }
        }
    }
}
