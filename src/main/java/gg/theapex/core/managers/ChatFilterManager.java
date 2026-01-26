package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ApexCore ChatFilterManager
 * Optimized for 1.8.8 Competitive PvP
 */
public class ChatFilterManager {

    private final ApexCore plugin;

    // --- REGEX PATTERNS ---
    private Pattern IP_REGEX;
    private Pattern URL_REGEX;

    // --- CACHE ---
    private final Map<UUID, Long> lastMessageTime = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastNormMessage = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> spamCount = new ConcurrentHashMap<>();

    // Slow chat specific cache (Separate from anti-spam rate limit)
    private final Map<UUID, Long> slowChatCooldowns = new ConcurrentHashMap<>();

    // --- CONFIG ---
    private List<String> blacklistedWords;
    private List<String> whitelistedDomains;
    private boolean blockCaps;
    private int maxCapsPercent;
    private int messageCooldownMs; // Anti-spam (fast typing)
    private int spamThreshold;
    private int muteDefaultMinutes;
    private boolean chatLocked;

    // --- RUNTIME STATE ---
    private volatile long slowChatDelayMs = 0; // 0 = Disabled

    public ChatFilterManager(ApexCore plugin) {
        this.plugin = plugin;
        loadPatterns();
        loadConfig();
        startCacheDecay();
    }

    private void loadPatterns() {
        IP_REGEX = Pattern.compile(
                "^(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$"
        );
        URL_REGEX = Pattern.compile(
                "(?i)(https?://|www\\.[a-z0-9.-]+\\.(?:com|net|org|io|me|gg|li|co|uk))"
        );
    }

    public void loadConfig() {
        FileConfiguration cfg = plugin.getConfig();

        // Defaults
        cfg.addDefault("filter.blacklist", Arrays.asList("nigger", "faggot", "retard", "hitler", "kys", "dox", "kill your self"));
        cfg.addDefault("filter.whitelist-domains", Arrays.asList("youtube.com", "youtu.be", "imgur.com", "prnt.sc"));
        cfg.addDefault("filter.block-caps", true);
        cfg.addDefault("filter.max-caps-percent", 60);

        // OPTIMIZED DEFAULTS FOR PVP
        // 1000ms is too slow for "gf", "ez", "lol" combos. 300ms is humanly fast but blocks macros.
        cfg.addDefault("filter.message-cooldown-ms", 300);
        // Increased threshold so one burst doesn't instant-mute
        cfg.addDefault("filter.spam-threshold", 6);
        // Reduced to 1 minute as requested
        cfg.addDefault("filter.mute-default-minutes", 1);

        cfg.addDefault("filter.chat-locked", false);

        cfg.options().copyDefaults(true);
        plugin.saveConfig();

        blacklistedWords = cfg.getStringList("filter.blacklist").stream()
                .map(String::toLowerCase).collect(Collectors.toList());
        whitelistedDomains = cfg.getStringList("filter.whitelist-domains").stream()
                .map(String::toLowerCase).collect(Collectors.toList());
        blockCaps = cfg.getBoolean("filter.block-caps");
        maxCapsPercent = cfg.getInt("filter.max-caps-percent");
        messageCooldownMs = cfg.getInt("filter.message-cooldown-ms");
        spamThreshold = cfg.getInt("filter.spam-threshold");
        muteDefaultMinutes = cfg.getInt("filter.mute-default-minutes");
        chatLocked = cfg.getBoolean("filter.chat-locked");
    }

    public void reload() {
        plugin.reloadConfig();
        loadConfig();
        loadPatterns();
        plugin.getLogger().info("[ChatFilter] Reloaded config and patterns.");
    }

    private String normalize(String msg) {
        return msg.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "")
                .trim();
    }

    private double similarity(String s1, String s2) {
        if (s1.equals(s2)) return 1.0;
        if (Math.abs(s1.length() - s2.length()) > (Math.max(s1.length(), s2.length()) * 0.3)) {
            return 0.0;
        }

        int[][] dp = new int[s1.length() + 1][s2.length() + 1];

        for (int i = 0; i <= s1.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= s2.length(); j++) dp[0][j] = j;

        for (int i = 1; i <= s1.length(); i++) {
            for (int j = 1; j <= s2.length(); j++) {
                int cost = s1.charAt(i - 1) == s2.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
            }
        }

        return 1.0 - (double) dp[s1.length()][s2.length()] / Math.max(s1.length(), s2.length());
    }

    public FilterResult process(Player p, String message) {
        UUID uuid = p.getUniqueId();
        long now = System.currentTimeMillis();

        // 1. Bypass Permissions
        if (p.hasPermission("apex.chat.bypass")) {
            return new FilterResult(false, message, null);
        }

        // 2. Global Chat Lock
        if (chatLocked && !p.hasPermission("apex.chat.lock.bypass")) {
            return new FilterResult(true, null, "&c&lGlobal Chat is currently locked.");
        }

        // 3. Length Sanity Check
        if (message.length() > 256 || message.length() < 1) {
            return new FilterResult(true, null, "&cInvalid message length.");
        }

        // 4. Slow Mode Check
        if (slowChatDelayMs > 0 && !p.hasPermission("apex.chat.slow.bypass")) {
            long lastSlow = slowChatCooldowns.getOrDefault(uuid, 0L);
            long diff = now - lastSlow;
            if (diff < slowChatDelayMs) {
                double wait = (slowChatDelayMs - diff) / 1000.0;
                return new FilterResult(true, null, String.format("&cChat is slowed. Wait %.1fs.", wait));
            }
            slowChatCooldowns.put(uuid, now);
        }

        String norm = normalize(message);
        String lastNorm = lastNormMessage.getOrDefault(uuid, "");

        // 5. Rate Limit (Fast Typing / Spam)
        Long lastTime = lastMessageTime.getOrDefault(uuid, 0L);
        if (now - lastTime < messageCooldownMs) {
            incrementSpam(uuid, p);
            return new FilterResult(true, null, "&cYou are typing too fast.");
        }

        // 6. Anti-Duplicate / Similarity
        if (norm.length() > 5 && (norm.equals(lastNorm) || similarity(norm, lastNorm) > 0.85)) {
            incrementSpam(uuid, p);
            return new FilterResult(true, null, "&cPlease do not repeat the same message.");
        }

        // 7. Anti-Advertising (IPs)
        if (IP_REGEX.matcher(message).find()) {
            staffAlertAsync(p, message, "IP Advertising");
            executeLiteBansMute(p, "(Auto Mute)", "30d");
            return new FilterResult(true, null, "&cAdvertising is not allowed.");
        }

        // 8. Blacklist Check
        for (String bad : blacklistedWords) {
            if (norm.contains(bad)) {
                staffAlertAsync(p, message, "Prohibited Word (" + bad + ")");
                // Uses the new 1 minute default
                executeLiteBansMute(p, "Toxicity/Slurs (Auto)", muteDefaultMinutes + "m");
                return new FilterResult(true, null, "&cThat word is not allowed.");
            }
        }

        // 9. Caps Filter
        String filtered = message;
        if (blockCaps && message.length() > 6) {
            int totalLetters = (int) message.chars().filter(Character::isLetter).count();
            int caps = (int) message.chars().filter(Character::isUpperCase).count();

            if (totalLetters > 0 && ((double) caps / totalLetters * 100) > maxCapsPercent) {
                filtered = message.toLowerCase();
            }
        }

        // Update caches
        lastMessageTime.put(uuid, now);
        lastNormMessage.put(uuid, norm);

        return new FilterResult(false, filtered, null);
    }

    private void incrementSpam(UUID uuid, Player p) {
        int newCount = spamCount.merge(uuid, 1, Integer::sum);
        if (newCount >= spamThreshold) {
            executeLiteBansMute(p, "Spamming (Auto)", muteDefaultMinutes + "m");
            spamCount.remove(uuid);
        }
    }

    private void executeLiteBansMute(Player p, String reason, String duration) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "tempmute " + p.getName() + " " + duration + " " + reason + " -s");
        });
        plugin.getLogger().info("[Filter] Auto-muted " + p.getName() + " for " + reason);
    }

    private void staffAlertAsync(final Player offender, final String msg, final String reason) {
        new BukkitRunnable() {
            @Override
            public void run() {
                String alert = ChatColor.translateAlternateColorCodes('&',
                        "&8[&4&lFilter&8] &c" + offender.getName() + " &7flagged: &c" + reason + "\n&7Message: &f" + msg);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.hasPermission("apex.staff")) {
                        p.sendMessage(alert);
                    }
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    // --- UTILS ---

    public void clearChat() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.staff")) {
                p.sendMessage(ChatColor.GRAY + "Chat was cleared (Bypassed due to permissions).");
                continue;
            }
            for (int i = 0; i < 300; i++) {
                p.sendMessage(" ");
            }
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&aChat has been cleared by a staff member."));
        }
    }

    public void setSlowChat(int seconds) {
        this.slowChatDelayMs = seconds * 1000L;
        if (seconds > 0) {
            Bukkit.broadcastMessage(ChatColor.YELLOW + "Chat has been slowed to " + seconds + " seconds.");
        } else {
            Bukkit.broadcastMessage(ChatColor.GREEN + "Chat is no longer slowed.");
        }
    }

    public void setChatLocked(boolean locked) {
        this.chatLocked = locked;
        plugin.getConfig().set("filter.chat-locked", locked);
        plugin.saveConfig();

        String msg = locked
                ? "&c&lChat has been locked by a staff member."
                : "&a&lChat has been unlocked.";
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    public boolean isChatLocked() {
        return chatLocked;
    }

    private void startCacheDecay() {
        new BukkitRunnable() {
            @Override
            public void run() {
                // Decay spam counter faster (10s) to prevent accumulating accidental triggers
                long spamCutoff = System.currentTimeMillis() - 10000;

                // Decay last message time normally (30s)
                long msgCutoff = System.currentTimeMillis() - 30000;

                lastMessageTime.entrySet().removeIf(e -> e.getValue() < msgCutoff);

                // Remove spam counts for players who haven't spammed in the last 10s
                spamCount.entrySet().removeIf(e -> {
                    Long last = lastMessageTime.get(e.getKey());
                    return last == null || last < spamCutoff;
                });

                lastNormMessage.keySet().removeIf(uuid -> !lastMessageTime.containsKey(uuid));

                long slowCutoff = System.currentTimeMillis() - 600000; // 10 mins
                slowChatCooldowns.entrySet().removeIf(e -> e.getValue() < slowCutoff);
            }
        }.runTaskTimerAsynchronously(plugin, 100L, 100L);
    }

    public static class FilterResult {
        private final boolean blocked;
        private final String filteredMessage;
        private final String reason;

        public FilterResult(boolean blocked, String filteredMessage, String reason) {
            this.blocked = blocked;
            this.filteredMessage = filteredMessage;
            this.reason = reason;
        }

        public boolean isBlocked() { return blocked; }
        public String getFilteredMessage() { return filteredMessage; }
        public String getReason() { return reason; }
    }
}
