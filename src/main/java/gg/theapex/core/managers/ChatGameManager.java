package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.classes.Clan;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public class ChatGameManager implements Listener {

    private final ApexCore plugin;

    // Thread-safe state management
    private final AtomicBoolean activeGame = new AtomicBoolean(false);
    private volatile GameType currentGame = null;
    private volatile List<String> currentAnswers = Collections.emptyList();
    private volatile boolean isCaseSensitive = false;
    private volatile double currentReward = 0;

    private long lastGameTime = System.currentTimeMillis();
    private BukkitTask schedulerTask;
    private BukkitTask timeoutTask;

    // --- DATA POOLS ---
    private final String[] WORDS = {
            "APEX", "Outpost", "Diamond", "Serpent", "Vanguard", "Arsenal", "Sword", "Potion",
            "Golden", "Emerald", "Beacon", "Nether", "Killstreak", "Forge", "Legendary", "Koth",
            "Obsidian", "Critical", "Sharpness", "Protection", "Unbreaking", "Inventory", "Gapple",
            "Souping", "Debuff", "Velocity", "Knockback", "Aggressive", "Tactical", "Trapping"
    };

    private final Map<String, List<String>> TRIVIA_QUESTIONS = new HashMap<String, List<String>>() {{
        // === 1.8 PvP / Mechanics ===
        put("What is the best Minecraft version for PvP?", Arrays.asList("1.8", "1.8.9", "1.8.x"));
        put("How many hotbar slots do you have?", Arrays.asList("9", "nine"));
        put("How many armor pieces can you wear?", Arrays.asList("4", "four"));
        put("What enchant makes armor tankier?", Arrays.asList("unbreaking", "unb"));
        put("What enchant boosts sword damage?", Arrays.asList("sharpness", "sharp"));
        put("What key opens inventory by default?", Arrays.asList("e", "E"));
        put("What item starts combos before sword hits?", Arrays.asList("rod", "fishing rod"));

        // === PotPvP / SoupPvP ===
        put("What item refills health instantly?", Arrays.asList("health potion", "health pot", "splash", "pot"));
        put("What gives you absorption hearts?", Arrays.asList("golden apple", "gapple", "gap"));
        put("What color is vanilla gapple in inventory?", Arrays.asList("gold", "yellow", "golden"));
        put("What item is used in soup PvP?", Arrays.asList("soup", "mushroom stew"));

        // === Server Lingo ===
        put("What do you call a 3-player team?", Arrays.asList("trio"));
        put("What do you call a 2-player team?", Arrays.asList("duo"));
        put("What do you call a 5-player team?", Arrays.asList("stack", "team"));
        put("What is hitting someone into the void?", Arrays.asList("knockoff", "knock off", "void"));

        // === Movement / Tech ===
        put("What is hitting while backing up called?", Arrays.asList("wtap", "w tap", "w-tap"));
        put("What bow technique launches you?", Arrays.asList("bowboost", "bow boost"));
        put("What do players call a long killstreak?", Arrays.asList("streak", "ks", "killstreak"));

        // === Minecraft Quick Facts ===
        put("How many hearts does a player have?", Arrays.asList("10", "ten"));
        put("What mob drops steak?", Arrays.asList("cow"));
        put("What green ore is used for trading?", Arrays.asList("emerald"));
        put("Which dimension has the Ender Dragon?", Arrays.asList("end", "the end"));
        put("Which dimension has Ghasts?", Arrays.asList("nether"));

        // === Competitive Edge ===
        put("What is the default sword attack cooldown?", Arrays.asList("0", "none", "no cooldown")); // 1.8 has no cooldown
        put("What potion effect makes you faster?", Arrays.asList("speed"));
        put("What item is used for bridging?", Arrays.asList("block", "cobblestone", "blocks"));
    }};

    public ChatGameManager(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    private void startScheduler() {
        // Run every minute to check if we should start a game
        this.schedulerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    this.cancel();
                    return;
                }

                if (activeGame.get()) return;

                int online = Bukkit.getOnlinePlayers().size();
                long timeSinceLast = System.currentTimeMillis() - lastGameTime;

                // 15 mins if > 20 players, else 45 mins.
                // Adjust per server activity needs.
                long requiredInterval = (online > 20) ? 900_000 : 2_700_000;

                if (timeSinceLast >= requiredInterval) {
                    startRandomGame();
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // 60 seconds
    }

    public void shutdown() {
        if (schedulerTask != null) {
            try { schedulerTask.cancel(); } catch (Exception ignored) {}
            schedulerTask = null;
        }
        stopGame("Shutdown");
    }

    public void startRandomGame() {
        if (!plugin.isEnabled() || activeGame.get()) return;

        // Reset state
        stopGame("ForceStart");

        GameType[] types = GameType.values();
        this.currentGame = types[ThreadLocalRandom.current().nextInt(types.length)];
        this.currentReward = ThreadLocalRandom.current().nextDouble(150, 400);
        this.isCaseSensitive = false;

        String title = "";
        String instruction = "";

        switch (currentGame) {
            case MATH:
                instruction = generateMathQuestion();
                title = "SOLVE";
                break;
            case UNSCRAMBLE:
                String word = WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
                this.currentAnswers = Collections.singletonList(word);
                instruction = "Unscramble: &e" + shuffleString(word);
                title = "UNSCRAMBLE";
                break;
            case REVERSE:
                String rWord = WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
                this.currentAnswers = Collections.singletonList(new StringBuilder(rWord).reverse().toString());
                instruction = "Reverse: &e" + rWord;
                title = "REVERSE";
                break;
            case TYPE:
                String code = generateRandomString(10);
                this.currentAnswers = Collections.singletonList(code);
                this.isCaseSensitive = true;
                instruction = "Type: &e" + code;
                title = "HOVER";
                break;
            case TRIVIA:
                List<String> keys = new ArrayList<>(TRIVIA_QUESTIONS.keySet());
                String q = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
                this.currentAnswers = TRIVIA_QUESTIONS.get(q);
                instruction = "&e" + q;
                title = "TRIVIA";
                break;
        }

        // Set active AFTER setting up data
        activeGame.set(true);
        this.lastGameTime = System.currentTimeMillis();

        // Broadcast
        String amount = String.format("%,.0f", currentReward);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&6&l" + title + " &7(Win &a$" + amount + "&7)"));
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&f" + instruction));
        Bukkit.broadcastMessage("");

        // Sound (1.8 safe)
        playSoundGlobally(Sound.NOTE_PLING, 1f, 2f);

        // Timeout Task (45 seconds)
        // Fixed: Chained runTaskLater to correctly assign the BukkitTask
        this.timeoutTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled() || !activeGame.get()) return;

                String ans = currentAnswers.isEmpty() ? "?" : currentAnswers.get(0);
                Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&c&lGAME OVER &8» &7Nobody answered in time! Answer: &f" + ans));
                stopGame("Timeout");
            }
        }.runTaskLater(plugin, 900L);
    }

    private String generateMathQuestion() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int mode = r.nextInt(3);
        int a, b;

        if (mode == 2) { // Multiplication
            a = r.nextInt(12) + 2;
            b = r.nextInt(12) + 2;
            this.currentAnswers = Collections.singletonList(String.valueOf(a * b));
            return "&e" + a + " * " + b;
        } else if (mode == 1) { // Subtraction
            a = r.nextInt(100) + 20;
            b = r.nextInt(a); // Ensure positive result
            this.currentAnswers = Collections.singletonList(String.valueOf(a - b));
            return "&e" + a + " - " + b;
        } else { // Addition
            a = r.nextInt(150) + 1;
            b = r.nextInt(150) + 1;
            this.currentAnswers = Collections.singletonList(String.valueOf(a + b));
            return "&e" + a + " + " + b;
        }
    }

    private void stopGame(String reason) {
        activeGame.set(false);
        currentGame = null;
        currentAnswers = Collections.emptyList();

        // Fixed: Removed isCancelled() check and added try/catch safety
        if (timeoutTask != null) {
            try { timeoutTask.cancel(); } catch (Exception ignored) {}
            timeoutTask = null;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!activeGame.get()) return;

        // Optimization: Quick checks before logic
        List<String> answers = currentAnswers; // Local ref for thread safety
        if (answers.isEmpty()) return;

        String message = ChatColor.stripColor(event.getMessage());
        boolean matched = false;

        // Check match
        for (String ans : answers) {
            if (isCaseSensitive) {
                if (message.equals(ans)) { matched = true; break; }
            } else {
                if (message.equalsIgnoreCase(ans)) { matched = true; break; }
            }
        }

        if (matched) {
            event.setCancelled(true); // Hide the answer immediately

            // Sync task to handle reward safely
            Bukkit.getScheduler().runTask(plugin, () -> attemptWin(event.getPlayer()));
        }
    }

    private void attemptWin(Player winner) {
        // Critical: Double-check active state inside sync thread to prevent double-rewards
        if (!activeGame.get()) return;

        // Verify player is still online (edge case)
        if (winner == null || !winner.isOnline()) return;

        stopGame("Won");

        // Logic
        plugin.getEconomyManager().deposit(winner, currentReward);

        String extra = "";
        try {
            Clan clan = plugin.getClanManager().getClanByPlayer(winner);
            if (clan != null) {
                plugin.getClanManager().addCompetitivePoints(clan, 1, true);
                plugin.getClanManager().saveClan(clan);
                extra = " &7(+1 Clan Point)";
            }
        } catch (Exception e) {
            // Swallow clan errors so player still gets money/win
            e.printStackTrace();
        }

        String amount = String.format("%,.0f", currentReward);

        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lWINNER &8» &f" + winner.getName() + " &7won &a$" + amount + extra + "&7!"));
        Bukkit.broadcastMessage("");

        winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
    }

    // --- Utils ---

    private String shuffleString(String input) {
        List<String> letters = Arrays.asList(input.split(""));
        Collections.shuffle(letters);
        StringBuilder result = new StringBuilder();
        for (String s : letters) result.append(s);

        // Prevent shuffling to same string without recursion risk
        // If it's the same, just reverse it to guarantee difference
        if (result.toString().equalsIgnoreCase(input) && input.length() > 1) {
            return new StringBuilder(input).reverse().toString();
        }
        return result.toString();
    }

    private String generateRandomString(int length) {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < length; i++) {
            sb.append(chars.charAt(r.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private void playSoundGlobally(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, volume, pitch);
        }
    }

    private enum GameType {
        MATH, UNSCRAMBLE, TYPE, REVERSE, TRIVIA
    }
}
