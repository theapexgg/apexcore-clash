package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class DTBManager implements Listener {

    private final ApexCore plugin;
    private final DecimalFormat df = new DecimalFormat("#,##0.0");

    private LivingEntity bossEntity;
    private boolean active = false;
    private String bossName;
    private Location spawnLocation;
    private BukkitTask bossTask;

    // Track damage: UUID -> Damage Dealt
    private final Map<UUID, Double> damageTracker = new HashMap<>();

    // Boss State
    private double maxHealth = 2048.0;
    private BossPhase currentPhase = BossPhase.PHASE_1;
    private long lastAbilityTime = 0;

    // Center Chat Utilities
    private final static int CENTER_PX = 154;

    private enum BossPhase {
        PHASE_1(1.0),   // 100% - 75%
        PHASE_2(0.75),  // 75% - 50% (Agitated)
        PHASE_3(0.50),  // 50% - 25% (Minions)
        PHASE_4(0.20);  // 20% - 0%  (Berserk)

        final double threshold;
        BossPhase(double threshold) { this.threshold = threshold; }
    }

    public DTBManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // --- START LOGIC ---

    public void startDTB(Location location, String name) {
        if (active) {
            plugin.getLogger().warning("DTB Boss already active!");
            return;
        }
        if (location == null || location.getWorld() == null) {
            plugin.getLogger().severe("DTB Cannot start boss: Invalid location!");
            return;
        }

        this.bossName = ChatColor.translateAlternateColorCodes('&', name);
        this.spawnLocation = location.clone();
        this.active = true;
        this.damageTracker.clear();
        this.currentPhase = BossPhase.PHASE_1;

        // Ensure chunk is loaded
        if (!spawnLocation.getChunk().isLoaded()) {
            spawnLocation.getChunk().load(true);
        }

        spawnBoss();
        startBossLogic();
        broadcastStart();
    }

    private void spawnBoss() {
        World world = spawnLocation.getWorld();

        // Remove old entities to prevent dupes
        for (Entity e : world.getNearbyEntities(spawnLocation, 5, 5, 5)) {
            if (e.getType() == EntityType.PIG_ZOMBIE && e.getCustomName() != null && e.getCustomName().contains(bossName)) {
                e.remove();
            }
        }

        bossEntity = (LivingEntity) world.spawnEntity(spawnLocation, EntityType.PIG_ZOMBIE);

        // Stats & Attributes
        bossEntity.setMaxHealth(maxHealth);
        bossEntity.setHealth(maxHealth);
        bossEntity.setRemoveWhenFarAway(false);
        bossEntity.setCanPickupItems(false);

        // Equipment (Visuals) - Full Protection Diamond
        bossEntity.getEquipment().setItemInHand(new ItemStack(Material.DIAMOND_SWORD));
        bossEntity.getEquipment().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        bossEntity.getEquipment().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
        bossEntity.getEquipment().setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
        bossEntity.getEquipment().setBoots(new ItemStack(Material.DIAMOND_BOOTS));

        // Effects
        bossEntity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1)); // Speed II
        bossEntity.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0));

        if (bossEntity instanceof PigZombie) {
            PigZombie pz = (PigZombie) bossEntity;
            pz.setAngry(true);
            pz.setBaby(false);
        }

        updateNameTag();
    }

    private void startBossLogic() {
        bossTask = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!active || bossEntity == null || bossEntity.isDead()) {
                    cancel();
                    return;
                }

                ticks++;

                // 1. Visuals & Targeting (Every 5 ticks)
                if (ticks % 5 == 0) {
                    updateNameTag();
                    handleTargeting();
                }

                // 2. Anti-Glitch (Every 1s)
                if (ticks % 20 == 0) {
                    validatePosition();
                }

                // 3. Abilities & Phase Management (Every 2s)
                if (ticks % 40 == 0) {
                    checkPhase();
                    runAbilities();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // --- PHASE & ABILITY SYSTEM ---

    private void checkPhase() {
        double hpPercent = bossEntity.getHealth() / bossEntity.getMaxHealth();

        if (currentPhase == BossPhase.PHASE_1 && hpPercent <= BossPhase.PHASE_2.threshold) {
            transitionPhase(BossPhase.PHASE_2, ChatColor.YELLOW + bossName + " is getting AGITATED!");
        }
        else if (currentPhase == BossPhase.PHASE_2 && hpPercent <= BossPhase.PHASE_3.threshold) {
            transitionPhase(BossPhase.PHASE_3, ChatColor.GOLD + bossName + " calls for MINIONS!");
            spawnMinions(4);
        }
        else if (currentPhase == BossPhase.PHASE_3 && hpPercent <= BossPhase.PHASE_4.threshold) {
            transitionPhase(BossPhase.PHASE_4, ChatColor.DARK_RED + "☠ " + bossName + " HAS GONE BERSERK!");
            bossEntity.addPotionEffect(new PotionEffect(PotionEffectType.INCREASE_DAMAGE, Integer.MAX_VALUE, 1)); // Strength II
            bossEntity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 3)); // Speed IV
            playSound(Sound.ENDERDRAGON_GROWL, 0.5f);

            // Visuals
            bossEntity.getWorld().strikeLightningEffect(bossEntity.getLocation());
        }
    }

    private void transitionPhase(BossPhase next, String message) {
        this.currentPhase = next;
        Bukkit.broadcastMessage(centerText(message));
        playSound(Sound.WITHER_SPAWN, 1.2f);
    }

    private void runAbilities() {
        if (System.currentTimeMillis() - lastAbilityTime < 8000) return; // 8s global ability cooldown
        lastAbilityTime = System.currentTimeMillis();

        List<Player> nearby = getNearbyPlayers(15);
        if (nearby.isEmpty()) return;

        int roll = ThreadLocalRandom.current().nextInt(100);

        // Ability 1: Lightning Strike (All Phases)
        if (roll < 30) {
            Player target = nearby.get(ThreadLocalRandom.current().nextInt(nearby.size()));
            target.getWorld().strikeLightningEffect(target.getLocation());
            target.damage(4.0);
            target.sendMessage(ChatColor.RED + "You were struck by " + bossName + "!");
        }


        // Ability 2: Gravity Pull (Phase 2+)
        else if (roll < 60 && currentPhase != BossPhase.PHASE_1) {
            for (Player p : nearby) {
                if (p.getLocation().distance(bossEntity.getLocation()) > 8) {
                    Vector dir = bossEntity.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.5);
                    p.setVelocity(dir.setY(0.5));
                }
            }
            bossEntity.getWorld().playSound(bossEntity.getLocation(), Sound.ENDERMAN_TELEPORT, 1f, 0.5f);
            sendMessageToNearby(ChatColor.LIGHT_PURPLE + bossName + " pulls you closer!");
        }

        // Ability 3: Ground Slam (Phase 4 Only)
        else if (currentPhase == BossPhase.PHASE_4) {
            for (Entity e : bossEntity.getNearbyEntities(6, 4, 6)) {
                if (e instanceof Player) {
                    Player p = (Player) e;
                    p.damage(6.0, bossEntity);
                    p.setVelocity(p.getLocation().toVector().subtract(bossEntity.getLocation().toVector()).normalize().multiply(2.0).setY(0.8));
                    p.playSound(p.getLocation(), Sound.EXPLODE, 1f, 1f);
                }
            }
            bossEntity.getWorld().playEffect(bossEntity.getLocation(), Effect.EXPLOSION_HUGE, 1);
        }
    }

    private void spawnMinions(int count) {
        for (int i = 0; i < count; i++) {
            Zombie z = (Zombie) bossEntity.getWorld().spawnEntity(bossEntity.getLocation(), EntityType.ZOMBIE);
            z.setBaby(true);
            z.setCustomName(ChatColor.RED + "Minion");
            z.setCustomNameVisible(true);
            z.getEquipment().setHelmet(new ItemStack(Material.GOLD_HELMET));
            z.getEquipment().setItemInHand(new ItemStack(Material.IRON_SWORD));
            z.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 2));
        }
    }

    // --- UTILS & LOGIC ---


    private void handleTargeting() {
        if (!(bossEntity instanceof Creature)) return;
        Creature c = (Creature) bossEntity;

        LivingEntity target = c.getTarget();

        // Fix: Check if target is null, invalid, in a DIFFERENT WORLD, or too far away
        boolean invalidTarget = target == null
                || !target.isValid()
                || !target.getWorld().equals(bossEntity.getWorld()) // <--- VITAL FIX
                || target.getLocation().distanceSquared(bossEntity.getLocation()) > 400; // 20 blocks squared

        if (invalidTarget) {
            Player nearest = getNearestPlayer();
            if (nearest != null) {
                c.setTarget(nearest);
            }
        }
    }


    private void validatePosition() {
        if (bossEntity.getLocation().getY() < 0 || bossEntity.getLocation().getBlock().getType().isSolid()) {
            bossEntity.teleport(spawnLocation);
        }
    }

    private void updateNameTag() {
        if (bossEntity == null) return;
        double hp = Math.max(0, bossEntity.getHealth());
        double max = bossEntity.getMaxHealth();
        int percent = (int) ((hp / max) * 100);

        // Bar Style: [||||||||||]
        int bars = 15;
        int filled = (int) ((hp / max) * bars);
        StringBuilder bar = new StringBuilder(ChatColor.DARK_RED + "[");
        for (int i = 0; i < bars; i++) {
            if (i < filled) bar.append(ChatColor.GREEN + "|");
            else bar.append(ChatColor.GRAY + "|");
        }
        bar.append(ChatColor.DARK_RED + "]");

        bossEntity.setCustomName(ChatColor.translateAlternateColorCodes('&', bossName) + " " + bar.toString() + " " + ChatColor.RESET + ChatColor.RED + (int)hp + "❤");
        bossEntity.setCustomNameVisible(true);
    }

    // --- EVENTS ---

    @EventHandler
    public void onBossDamage(EntityDamageByEntityEvent e) {
        if (!active || bossEntity == null || !e.getEntity().equals(bossEntity)) return;

        // KB Resistance (Heavy Boss)
        new BukkitRunnable() {
            @Override
            public void run() {
                if (bossEntity != null && !bossEntity.isDead()) {
                    bossEntity.setVelocity(bossEntity.getVelocity().multiply(0.3)); // 70% KB reduction
                }
            }
        }.runTaskLater(plugin, 1L);

        Player damager = null;
        if (e.getDamager() instanceof Player) {
            damager = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Projectile) {
            if (((Projectile) e.getDamager()).getShooter() instanceof Player) {
                damager = (Player) ((Projectile) e.getDamager()).getShooter();
            }
        }

        if (damager != null) {
            double dmg = e.getFinalDamage();
            damageTracker.put(damager.getUniqueId(), damageTracker.getOrDefault(damager.getUniqueId(), 0.0) + dmg);

            // Action Bar
            String msg = ChatColor.RED + "-" + df.format(dmg) + ChatColor.GRAY + " (" + ChatColor.RED + df.format(damageTracker.get(damager.getUniqueId())) + " Total" + ChatColor.GRAY + ")";
            TitleUtils.sendActionBar(damager, msg);
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (!active || bossEntity == null || !e.getEntity().equals(bossEntity)) return;

        e.getDrops().clear();
        e.setDroppedExp(0);

        handleRewards();
        endEvent(true);
    }

    @EventHandler
    public void onEnvironmentalDamage(EntityDamageEvent e) {
        if (!active || bossEntity == null || !e.getEntity().equals(bossEntity)) return;

        // Prevent cheese
        if (e.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION || e.getCause() == EntityDamageEvent.DamageCause.VOID) {
            e.setCancelled(true);
            bossEntity.teleport(spawnLocation);
        }
    }

    // --- REWARDS LOGIC ---

    private void handleRewards() {
        List<Map.Entry<UUID, Double>> sortedDamagers = damageTracker.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .limit(3)
                .collect(Collectors.toList());

        if (sortedDamagers.isEmpty()) {
            Bukkit.broadcastMessage(ChatColor.RED + "The boss died, but no one dealt damage!");
            return;
        }

        String bar = ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "---------------------------------------------";
        Bukkit.broadcastMessage(bar);
        Bukkit.broadcastMessage(centerText(ChatColor.RED + "" + ChatColor.BOLD + bossName.toUpperCase() + " DEFEATED"));
        Bukkit.broadcastMessage("");

        int rank = 1;
        for (Map.Entry<UUID, Double> entry : sortedDamagers) {
            Player p = Bukkit.getPlayer(entry.getKey());
            double damage = entry.getValue();

            if (p != null) {
                giveRankReward(p, rank, damage);

                String medal = (rank == 1 ? "🥇" : (rank == 2 ? "🥈" : "🥉"));
                String color = (rank == 1 ? "&e" : (rank == 2 ? "&7" : "&6"));

                Bukkit.broadcastMessage(centerText(ChatColor.translateAlternateColorCodes('&', color + medal + " &f" + p.getName() + " &7- &c" + df.format(damage) + " DMG")));
            }
            rank++;
        }
        Bukkit.broadcastMessage(bar);

        playSound(Sound.WITHER_DEATH, 1f);
    }

    private void giveRankReward(Player p, int rank, double damage) {
        int keys = 0;
        int clanPoints = 0;
        double money = 0;

        // Buffed Rewards Logic
        switch (rank) {
            case 1:
                keys = 3;
                money = 3000;
                clanPoints = 500;
                break;
            case 2:
                keys = 2;
                money = 2000;
                clanPoints = 400;
                break;
            case 3:
                keys = 1;
                money = 1000;
                clanPoints = 300;
                break;
        }

        if (plugin.getCrateManager() != null && keys > 0) {
            plugin.getCrateManager().giveKey(p, "event", keys);
        }
        if (plugin.getEconomyManager() != null && money > 0) {
            plugin.getEconomyManager().deposit(p, money);
        }
        if (plugin.getClanManager() != null && clanPoints > 0) {
            plugin.getClanManager().addCompetitivePoints(plugin.getClanManager().getClanByPlayer(p), clanPoints, true);
        }

        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "TOP DAMAGER #" + rank + "!");
        p.sendMessage(ChatColor.GRAY + "» " + ChatColor.GREEN + "$" + df.format(money));
        p.sendMessage(ChatColor.GRAY + "» " + ChatColor.AQUA + clanPoints + " Clan Points");
        p.sendMessage(ChatColor.GRAY + "» " + ChatColor.LIGHT_PURPLE + keys + " Event Keys");

        float pitch = (rank == 1 ? 2.0f : rank == 2 ? 1.5f : 1.0f);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, pitch);
        p.getWorld().spigot().playEffect(p.getLocation().add(0, 2, 0), Effect.FIREWORKS_SPARK, 0, 0, 0.5f, 0.5f, 0.5f, 0.1f, 20, 30);
    }

    // --- UTILITIES ---

    private void broadcastStart() {
        String bar = ChatColor.DARK_RED + "" + ChatColor.STRIKETHROUGH + "---------------------------------------------";
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(bar);
            p.sendMessage(centerText(ChatColor.RED + "" + ChatColor.BOLD + "BOSS " + bossName.toUpperCase() + " HAS SPAWNED ☠"));
            p.sendMessage("");
            p.sendMessage(centerText(ChatColor.YELLOW + "Location: " + ChatColor.WHITE + spawnLocation.getBlockX() + ", " + spawnLocation.getBlockY() + ", " + spawnLocation.getBlockZ()));
            p.sendMessage("");
            p.sendMessage(centerText(ChatColor.GOLD + "" + ChatColor.BOLD + "TOP DAMAGE REWARDS"));
            p.sendMessage(centerText(ChatColor.LIGHT_PURPLE + "3x Event Keys " + ChatColor.GRAY + "• " + ChatColor.AQUA + "500 Clan Points " + ChatColor.GRAY + "• " + ChatColor.GREEN + "$2,000"));
            p.sendMessage("");
            p.sendMessage(centerText(ChatColor.GRAY + "(Top 2 & 3 also receive rewards!)"));
            p.sendMessage(bar);
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1.0f, 0.5f);
        }
    }

    public void endEvent(boolean natural) {
        if (!active) return;
        active = false;

        if (bossTask != null) {
            bossTask.cancel();
            bossTask = null;
        }
        if (bossEntity != null && !bossEntity.isDead()) {
            bossEntity.remove();
            bossEntity = null;
        }

        damageTracker.clear();

        if (!natural) {
            Bukkit.broadcastMessage(ChatColor.YELLOW + "The boss event has been cancelled.");
        }
    }

    private Player getNearestPlayer() {
        if (bossEntity == null) return null;
        double closestDist = Double.MAX_VALUE;
        Player closest = null;
        for (Entity e : bossEntity.getNearbyEntities(20, 20, 20)) {
            if (e instanceof Player && ((Player)e).getGameMode() == GameMode.SURVIVAL) {
                double dist = e.getLocation().distance(bossEntity.getLocation());
                if (dist < closestDist) {
                    closestDist = dist;
                    closest = (Player) e;
                }
            }
        }
        return closest;
    }

    private List<Player> getNearbyPlayers(double range) {
        List<Player> list = new ArrayList<>();
        if (bossEntity == null) return list;
        for (Entity e : bossEntity.getNearbyEntities(range, range, range)) {
            if (e instanceof Player && ((Player)e).getGameMode() == GameMode.SURVIVAL) {
                list.add((Player) e);
            }
        }
        return list;
    }

    private void sendMessageToNearby(String msg) {
        for (Player p : getNearbyPlayers(20)) {
            p.sendMessage(msg);
        }
    }

    private void playSound(Sound sound, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 1f, pitch);
        }
    }

    // Manual centering method since ChatColor.CENTER doesn't exist in 1.8 API
    private String centerText(String message) {
        if (message == null || message.equals("")) return "";
        message = ChatColor.translateAlternateColorCodes('&', message);

        int messagePxSize = 0;
        boolean previousCode = false;
        boolean isBold = false;

        for (char c : message.toCharArray()) {
            if (c == '§') {
                previousCode = true;
                continue;
            } else if (previousCode) {
                previousCode = false;
                if (c == 'l' || c == 'L') {
                    isBold = true;
                    continue;
                } else isBold = false;
            } else {
                DefaultFontInfo dFI = DefaultFontInfo.getDefaultFontInfo(c);
                messagePxSize += isBold ? dFI.getBoldLength() : dFI.getLength();
                messagePxSize++;
            }
        }

        int halvedMessageSize = messagePxSize / 2;
        int toCompensate = CENTER_PX - halvedMessageSize;
        int spaceLength = DefaultFontInfo.SPACE.getLength() + 1;
        int compensated = 0;
        StringBuilder sb = new StringBuilder();
        while (compensated < toCompensate) {
            sb.append(" ");
            compensated += spaceLength;
        }
        return sb.toString() + message;
    }

    public void forceStop() { endEvent(false); }
    public boolean isActive() { return active; }
    public LivingEntity getBossEntity() { return bossEntity; }

    // Font Info Enum for centering
    public enum DefaultFontInfo {
        A('A', 5), a('a', 5), B('B', 5), b('b', 5), C('C', 5), c('c', 5),
        D('D', 5), d('d', 5), E('E', 5), e('e', 5), F('F', 5), f('f', 4),
        G('G', 5), g('g', 5), H('H', 5), h('h', 5), I('I', 3), i('i', 1),
        J('J', 5), j('j', 5), K('K', 5), k('k', 5), L('L', 5), l('l', 1),
        M('M', 5), m('m', 5), N('N', 5), n('n', 5), O('O', 5), o('o', 5),
        P('P', 5), p('p', 5), Q('Q', 5), q('q', 5), R('R', 5), r('r', 5),
        S('S', 5), s('s', 5), T('T', 5), t('t', 4), U('U', 5), u('u', 5),
        V('V', 5), v('v', 5), W('W', 5), w('w', 5), X('X', 5), x('x', 5),
        Y('Y', 5), y('y', 5), Z('Z', 5), z('z', 5),
        NUM_1('1', 5), NUM_2('2', 5), NUM_3('3', 5), NUM_4('4', 5),
        NUM_5('5', 5), NUM_6('6', 5), NUM_7('7', 5), NUM_8('8', 5),
        NUM_9('9', 5), NUM_0('0', 5),
        EXCLAMATION_POINT('!', 1), AT_SYMBOL('@', 6), NUM_SIGN('#', 5),
        DOLLAR_SIGN('$', 5), PERCENT('%', 5), UP_ARROW('^', 5),
        AMPERSAND('&', 5), ASTERISK('*', 5), LEFT_PARENTHESIS('(', 4),
        RIGHT_PARENTHESIS(')', 4), MINUS('-', 5), UNDERSCORE('_', 5),
        PLUS_SIGN('+', 5), EQUALS_SIGN('=', 5), LEFT_CURLY_BRACE('{', 4),
        RIGHT_CURLY_BRACE('}', 4), LEFT_BRACKET('[', 3),
        RIGHT_BRACKET(']', 3), COLON(':', 1), SEMI_COLON(';', 1),
        DOUBLE_QUOTE('"', 3), SINGLE_QUOTE('\'', 1), LEFT_ARROW('<', 4),
        RIGHT_ARROW('>', 4), QUESTION_MARK('?', 5), SLASH('/', 5),
        BACK_SLASH('\\', 5), LINE('|', 1), TILDE('~', 5),
        TICK('`', 2), PERIOD('.', 1), COMMA(',', 1), SPACE(' ', 3),
        DEFAULT('a', 4);

        private char character;
        private int length;

        DefaultFontInfo(char character, int length) {
            this.character = character;
            this.length = length;
        }

        public char getCharacter() { return this.character; }
        public int getLength() { return this.length; }
        public int getBoldLength() {
            if (this == SPACE) return this.getLength();
            return this.length + 1;
        }

        public static DefaultFontInfo getDefaultFontInfo(char c) {
            for (DefaultFontInfo dFI : DefaultFontInfo.values()) {
                if (dFI.getCharacter() == c) return dFI;
            }
            return DefaultFontInfo.DEFAULT;
        }
    }
}
