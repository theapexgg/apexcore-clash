package gg.theapex.core.pets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.util.PetUseRegionUtil;
import gg.theapex.core.utils.AbsorptionUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PetManager implements Listener {

    /**
     * 1.9+ dual wield: {@link Player#getItemInHand()} is main-hand only. Pet clicks must read the
     * interacting hand (or fall back to the other hand) or right-click pets silently do nothing.
     */
    private static final Method INTERACT_GET_HAND;
    private static final Method INV_GET_OFF_HAND;
    private static final Method INV_SET_OFF_HAND;

    static {
        Method gh = null, go = null, so = null;
        try {
            gh = PlayerInteractEvent.class.getMethod("getHand");
        } catch (Throwable ignored) {
        }
        try {
            go = org.bukkit.inventory.PlayerInventory.class.getMethod("getItemInOffHand");
            so = org.bukkit.inventory.PlayerInventory.class.getMethod("setItemInOffHand", ItemStack.class);
        } catch (Throwable ignored) {
        }
        INTERACT_GET_HAND = gh;
        INV_GET_OFF_HAND = go;
        INV_SET_OFF_HAND = so;
    }

    private static boolean isOffHandInteract(PlayerInteractEvent event) {
        if (INTERACT_GET_HAND == null) return false;
        try {
            Object h = INTERACT_GET_HAND.invoke(event);
            return h != null && "OFF_HAND".equals(h.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static ItemStack getOffHandItem(Player p) {
        if (INV_GET_OFF_HAND == null) return null;
        try {
            return (ItemStack) INV_GET_OFF_HAND.invoke(p.getInventory());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Stack for the hand this interact targets (1.8: always main). */
    private static ItemStack primaryInteractStack(PlayerInteractEvent event, Player p) {
        if (isOffHandInteract(event)) {
            ItemStack off = getOffHandItem(p);
            // Do not fall through to main hand: that would mis-tag the slot as off-hand and corrupt items.
            if (off == null || off.getType() == Material.AIR) {
                return new ItemStack(Material.AIR);
            }
            return off;
        }
        return p.getItemInHand();
    }

    /** Find a combat pet in either hand; {@code offHand} is where to write durability back. */
    private static HeldPet findHeldPet(PlayerInteractEvent event, Player p) {
        boolean offPrimary = isOffHandInteract(event);
        ItemStack a = primaryInteractStack(event, p);
        if (isPetStack(a)) return new HeldPet(a, offPrimary);

        ItemStack b = offPrimary ? p.getItemInHand() : getOffHandItem(p);
        if (isPetStack(b)) return new HeldPet(b, !offPrimary);
        return null;
    }

    private static void setPetSlot(Player p, boolean offHand, ItemStack stack) {
        if (offHand && INV_SET_OFF_HAND != null) {
            try {
                INV_SET_OFF_HAND.invoke(p.getInventory(), stack);
                return;
            } catch (Throwable ignored) {
            }
        }
        p.setItemInHand(stack);
    }

    private static boolean isPetStack(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        try {
            return new NBTItem(stack).hasKey("apex_pet");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final class HeldPet {
        final ItemStack stack;
        final boolean offHand;

        HeldPet(ItemStack stack, boolean offHand) {
            this.stack = stack;
            this.offHand = offHand;
        }
    }

    private final ApexCore plugin;

    private final Map<UUID, Map<PetType, Long>> cooldowns   = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveCage>          activeCages = new ConcurrentHashMap<>();

    private final Map<UUID, UUID> lastHitTargets = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHitTimes   = new ConcurrentHashMap<>();

    private static final long   LAST_HIT_EXPIRY_MS       = 30_000L;
    private static final double CAGE_RANGE_BLOCKS         = 20.0;
    /** Cage footprint is 5×5×5; centers within this block gap share space. */
    private static final int    CAGE_BOX_HALF_EXTENT      = 2;
    private static final int    CAGE_BOX_HEIGHT           = 4;
    private static final double DURABILITY_WARN_THRESHOLD = 0.25;

    public PetManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // ── Item generation ───────────────────────────────────────────────────────

    public ItemStack createPetItem(PetType type, int level) {
        return createPetItem(type, level, type.getMaxUses(level));
    }

    @SuppressWarnings("deprecation")
    public ItemStack createPetItem(PetType type, int level, int uses) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta  = (SkullMeta) skull.getItemMeta();
        meta.setOwner(type.getSkullOwner());
        meta.setDisplayName(ChatUtil.color(
                type.getDisplayColor() + "&l" + type.name() + " Pet &8| &7Lvl " + level));
        meta.setLore(buildLore(type, level, uses));
        skull.setItemMeta(meta);

        NBTItem nbt = new NBTItem(skull);
        nbt.setString("apex_pet", type.name());
        nbt.setInteger("apex_pet_lvl", level);
        nbt.setInteger("apex_pet_uses", uses);
        nbt.setInteger("apex_pet_max_uses", type.getMaxUses(level));
        return nbt.getItem();
    }

    private List<String> buildLore(PetType type, int level, int uses) {
        int maxUses = type.getMaxUses(level);
        boolean broken = (uses <= 0);

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Combat Pet"));
        lore.add("");
        lore.add(ChatUtil.color("&7Level: &f" + level + " &8/ 3"));
        lore.add(ChatUtil.color(type.getDescription(level)));
        lore.add(ChatUtil.color("&7Cooldown: &f" + type.getCooldownSeconds(level) + "s"));
        lore.add("");

        if (broken) {
            lore.add(ChatUtil.color("&c&lBROKEN &8- &7Repair: &6$" + String.format("%,d", type.getRepairCost(level))));
        } else {
            String durColor = uses <= (int)(maxUses * 0.25) ? "&c"
                    : uses <= (int)(maxUses * 0.50) ? "&e"
                    : "&a";
            lore.add(ChatUtil.color("&7Durability: " + durColor + uses + " &8/ &f" + maxUses));
        }

        lore.add("");

        if (broken) {
            lore.add(ChatUtil.color("&c&lBROKEN &8- Use &e/pet repair &cto fix."));
        } else {
            lore.add(ChatUtil.color("&eRight-Click to activate!"));
        }

        if (level < 3) {
            lore.add(ChatUtil.color("&7Use &e/pet upgrade &7to level up."));
        } else {
            lore.add(ChatUtil.color("&a&lMAX LEVEL"));
        }

        return lore;
    }

    // ── Upgrade ───────────────────────────────────────────────────────────────

    public boolean upgradePetInHand(Player player) {
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cHold your pet item to upgrade it."));
            return false;
        }
        NBTItem nbt = new NBTItem(hand);
        if (!nbt.hasKey("apex_pet")) {
            player.sendMessage(ChatUtil.color("&cThat is not a pet item."));
            return false;
        }
        int level = nbt.getInteger("apex_pet_lvl");
        if (level >= 3) {
            player.sendMessage(ChatUtil.color("&cYour pet is already max level!"));
            return false;
        }
        PetType type = PetType.valueOf(nbt.getString("apex_pet"));
        int newLevel = level + 1;
        player.setItemInHand(createPetItem(type, newLevel));
        player.sendMessage(ChatUtil.color(
                "&6&lPET &8» &aYour &l" + type.name() + " Pet &aupgraded to &eLvl " + newLevel
                        + " &8(Durability reset to &f" + type.getMaxUses(newLevel) + "&8)"));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        return true;
    }

    // ── Pet repair ────────────────────────────────────────────────────────────

    public void openRepairGUI(Player player) {
        plugin.getPetRepairGUI().open(player);
    }

    // ── Activation ────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPetUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        HeldPet held = findHeldPet(event, player);
        if (held == null) return;

        NBTItem nbt = new NBTItem(held.stack);
        if (!nbt.hasKey("apex_pet")) return;

        if (!player.hasPermission("apex.pet.useanywhere")
                && PetUseRegionUtil.checkAndNotifyBlocked(plugin, player)) {
            event.setCancelled(true);
            return;
        }

        event.setCancelled(true);

        PetType type  = PetType.valueOf(nbt.getString("apex_pet"));
        int     level = nbt.getInteger("apex_pet_lvl");
        int     uses  = nbt.hasKey("apex_pet_uses")
                ? nbt.getInteger("apex_pet_uses")
                : type.getMaxUses(level);

        if (uses <= 0) {
            String petDisplayName = type.name().charAt(0) + type.name().substring(1).toLowerCase();
            TitleUtils.sendActionBar(player, ChatUtil.color(
                    "&c&l✗ " + petDisplayName + " Pet is broken &8— &7Use &e/pet repair &7to fix"));
            player.sendMessage(ChatUtil.color("&c&lBROKEN &8» &7Your &c" + petDisplayName
                    + " Pet&7 is out of uses. Run &e/pet repair &7to restore it."));
            player.sendMessage(ChatUtil.color("&7Repair cost: &6$"
                    + String.format("%,d", type.getRepairCost(level))));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }

        if (isOnCooldown(player, type)) {
            long left = getCooldownLeft(player, type);
            player.sendMessage(ChatUtil.color(
                    "&8[&c!&8] &c" + type.name() + " pet on cooldown: &l" + left + "s"));
            return;
        }

        boolean success;
        switch (type) {
            case CAGE:  success = executeCagePet(player, level);       break;
            case RHINO: success = executeRhinoPet(player, level);      break;
            default:    success = executeBuffPet(player, type, level); break;
        }

        if (success) {
            setCooldown(player, type, type.getCooldownSeconds(level));
            consumeUse(player, type, level, uses - 1, held.offHand);
            player.sendMessage(ChatUtil.color(
                    "&6&lPET &8» &aActivated &l" + type.name() + " &apet!"));
            player.playSound(player.getLocation(), Sound.BAT_TAKEOFF, 1f, 1.2f);
        }
    }

    private void consumeUse(Player player, PetType type, int level, int newUses, boolean petInOffHand) {
        int maxUses = type.getMaxUses(level);
        setPetSlot(player, petInOffHand, createPetItem(type, level, newUses));

        if (newUses <= 0) {
            player.sendMessage(ChatUtil.color(
                    "&c&lPET &8» &cYour &l" + type.name() + " Pet &cis now &lBROKEN&c! Use &e/pet repair&c."));
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 1f, 1f);
        } else if (newUses <= (int)(maxUses * DURABILITY_WARN_THRESHOLD)) {
            player.sendMessage(ChatUtil.color(
                    "&e&lPET &8» &eWarning: &f" + newUses + " &euses remaining on your &l"
                            + type.name() + " Pet&e!"));
        }
    }

    /**
     * Executes a buff pet (Lion = Strength, Cheetah = Speed).
     *
     * FIX: After the pet effect expires, re-apply the Bard passive for that
     * effect type if the player is still an active Bard. This prevents Lion
     * from permanently removing Bard Strength and Cheetah from removing
     * Bard Speed II.
     */
    private boolean executeBuffPet(Player player, PetType type, int level) {
        int durationTicks        = type.getDurationSeconds(level) * 20;
        PotionEffectType effectType = type.getEffectType();

        // ── Snapshot whatever is currently active for this effect type ──────────
        // This captures Speed II from a potion, Bard Speed, EnchantTask Speed, etc.
        PotionEffect previousEffect = getActiveEffect(player, effectType);

        // Only skip if the player already has a STRICTLY stronger tier (e.g. Speed IV vs Cheetah III).
        // Equal tier (kit Strength II + Lion II) should still refresh / apply the pet window.
        if (previousEffect != null
                && previousEffect.getAmplifier() > type.getAmplifier(level)) {
            player.sendMessage(ChatUtil.color(
                    "&e&lPET &8» &eYou already have a stronger " + effectType.getName() + " effect active!"));
            return false;
        }

        // Apply pet effect — stronger, so it overrides
        player.removePotionEffect(effectType);
        player.addPotionEffect(
                new PotionEffect(effectType, durationTicks, type.getAmplifier(level), false, true),
                true);

        // ── Restore previous effect (or Bard passive) when pet expires ──────────
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) return;

                // Check what's currently active — if something stronger was applied
                // during the pet's duration (e.g. another pot), don't touch it
                PotionEffect current = getActiveEffect(player, effectType);
                if (current != null && current.getAmplifier() > type.getAmplifier(level)) return;

                // Remove the pet's effect
                player.removePotionEffect(effectType);

                // ── Priority 1: restore the pre-pet effect if it still has time left ──
                if (previousEffect != null) {
                    // Recalculate remaining duration: subtract how long the pet ran
                    int remainingTicks = previousEffect.getDuration() - durationTicks;
                    if (remainingTicks > 0) {
                        player.addPotionEffect(
                                new PotionEffect(
                                        effectType,
                                        remainingTicks,
                                        previousEffect.getAmplifier(),
                                        previousEffect.isAmbient(),
                                        previousEffect.hasParticles()
                                ), true);
                        return; // restored the original — done
                    }
                    // If remainingTicks <= 0, the potion would have expired naturally anyway
                }

                // ── Priority 2: fallback to Bard passive if applicable ──────────────
                if (plugin.getBardManager().isActiveBard(player)) {
                    int bardAmp = plugin.getBardManager().getBardPassiveAmplifier(effectType);
                    if (bardAmp >= 0) {
                        player.addPotionEffect(
                                new PotionEffect(effectType, Integer.MAX_VALUE, bardAmp, true, false),
                                true);
                    }
                }

                // ── Priority 3: EnchantTask passives (AutoSpeed/JumpBoost) ─────────
                // These are re-applied automatically every second by EnchantTask,
                // so no explicit restore needed here — they'll kick back in within 1s.
            }
        }.runTaskLater(plugin, durationTicks + 2L);

        return true;
    }

    /**
     * Returns the currently active PotionEffect of the given type, or null.
     */
    private PotionEffect getActiveEffect(Player player, PotionEffectType type) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().equals(type)) return effect;
        }
        return null;
    }

    private boolean executeRhinoPet(Player player, int level) {
        int ticks = PetType.RHINO.getDurationSeconds(level) * 20;
        float absorptionHp = rhinoAbsorptionHp(level);

        // Apply absorption via NMS only — the Absorption potion effect leaves stale HP in 1.8.9
        // when removed, which causes normal gapples to restore Rhino-tier hearts afterward.
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        AbsorptionUtil.clearAbsorptionHearts(player);
        AbsorptionUtil.setAbsorptionHearts(player, absorptionHp);

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                AbsorptionUtil.clearAbsorptionHearts(player);
            }
        }.runTaskLater(plugin, ticks + 1L);
        return true;
    }

    /** Matches PetType descriptions: 3 / 4 / 5 golden hearts at levels 1 / 2 / 3. */
    private static float rhinoAbsorptionHp(int level) {
        switch (level) {
            case 1:  return 6.0F;
            case 2:  return 8.0F;
            default: return 10.0F;
        }
    }

    // ── Last-hit tracking ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        if (!(event.getEntity()  instanceof Player)) return;
        Player attacker = (Player) event.getDamager();
        Player victim   = (Player) event.getEntity();
        if (attacker.equals(victim)) return;
        lastHitTargets.put(attacker.getUniqueId(), victim.getUniqueId());
        lastHitTimes.put(attacker.getUniqueId(), System.currentTimeMillis());
    }

    private Player getCageTarget(Player user) {
        UUID targetUUID = lastHitTargets.get(user.getUniqueId());
        if (targetUUID != null) {
            Long hitTime = lastHitTimes.get(user.getUniqueId());
            if (hitTime != null && System.currentTimeMillis() - hitTime <= LAST_HIT_EXPIRY_MS) {
                Player lastHit = Bukkit.getPlayer(targetUUID);
                if (lastHit != null && lastHit.isOnline()
                        && lastHit.getWorld().equals(user.getWorld())
                        && lastHit.getLocation().distance(user.getLocation()) <= CAGE_RANGE_BLOCKS) {
                    return lastHit;
                }
            }
        }

        Player nearest = null;
        double nearestDist = CAGE_RANGE_BLOCKS;
        for (Entity e : user.getNearbyEntities(CAGE_RANGE_BLOCKS, CAGE_RANGE_BLOCKS, CAGE_RANGE_BLOCKS)) {
            if (!(e instanceof Player) || e.equals(user)) continue;
            Player candidate = (Player) e;
            double dist = candidate.getLocation().distance(user.getLocation());
            if (dist < nearestDist && getCageInvolvingPlayer(candidate.getUniqueId()) == null) {
                nearestDist = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }

    // ── Cage pet ──────────────────────────────────────────────────────────────

    private boolean executeCagePet(Player user, int level) {
        if (activeCages.containsKey(user.getUniqueId())) {
            user.sendMessage(ChatUtil.color("&cYou already have an active cage!"));
            return false;
        }

        if (getCageInvolvingPlayer(user.getUniqueId()) != null) {
            user.sendMessage(ChatUtil.color("&cYou cannot use a cage while inside an active cage!"));
            return false;
        }

        Player target = getCageTarget(user);
        if (target == null) {
            user.sendMessage(ChatUtil.color("&cNo valid target found within &f"
                    + (int) CAGE_RANGE_BLOCKS + " blocks&c. Hit an enemy first!"));
            return false;
        }

        if (getCageInvolvingPlayer(target.getUniqueId()) != null) {
            user.sendMessage(ChatUtil.color("&cThat player is already trapped in a cage!"));
            return false;
        }

        if (!user.hasPermission("apex.pet.useanywhere")
                && PetUseRegionUtil.isActivationBlocked(plugin, target.getLocation())) {
            user.sendMessage(ChatUtil.color(
                    "&c&lPET &8» &7You cannot cage players in &fspawn &7or other safe zones."));
            return false;
        }

        Block floorBlock = target.getLocation().clone().subtract(0, 0.01, 0).getBlock();
        int floorY = floorBlock.getY();

        Location center = target.getLocation().clone();
        center.setY(floorY);
        World world = center.getWorld();

        if (wouldOverlapActiveCage(center)) {
            user.sendMessage(ChatUtil.color(
                    "&c&lCAGE &8» &7Another cage is already active too close — wait for it to expire."));
            return false;
        }

        double cx = center.getBlockX() + 0.5;
        double cy = floorY + 1.05;
        double cz = center.getBlockZ() + 0.5;

        Location userDest = new Location(world, cx + 1.0, cy, cz, user.getLocation().getYaw(), 0);
        Location targetDest = new Location(world, cx - 1.0, cy, cz, target.getLocation().getYaw(), 0);

        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.allowNextTeleport(user);
        }
        user.teleport(userDest);
        if (combat != null) {
            combat.allowNextTeleport(target);
        }
        target.teleport(targetDest);

        List<BlockState> savedStates = new ArrayList<>();
        List<Block>      toPlace     = new ArrayList<>();

        for (int y = 0; y <= 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    Material mat = getMaterialForPos(x, y, z);
                    if (mat == null) continue;
                    Block b = world.getBlockAt(
                            center.getBlockX() + x,
                            center.getBlockY() + y,
                            center.getBlockZ() + z);
                    if (b.getType() == Material.BEDROCK) continue;
                    savedStates.add(b.getState());
                    toPlace.add(b);
                }
            }
        }

        for (Block b : toPlace) {
            b.setType(getMaterialForPos(
                    b.getX() - center.getBlockX(),
                    b.getY() - center.getBlockY(),
                    b.getZ() - center.getBlockZ()
            ));
        }

        world.playSound(center.clone().add(0.5, 1, 0.5), Sound.ANVIL_LAND, 1f, 0.8f);
        world.playEffect(center.clone().add(0, 2, 0), Effect.SMOKE, 4);

        user.sendMessage(ChatUtil.color(
                "&6&lCAGE &8» &aYou trapped &f" + target.getName() + " &ain a cage!"));
        target.sendMessage(ChatUtil.color(
                "&6&lCAGE &8» &c" + user.getName() + " &chas trapped you in a cage!"));

        ActiveCage cage = new ActiveCage(user.getUniqueId(), target.getUniqueId(),
                savedStates, center, PetType.CAGE.getCageDurationTicks(level));
        activeCages.put(user.getUniqueId(), cage);

        new BukkitRunnable() {
            @Override public void run() {
                if (cage.restored) { cancel(); return; }

                cage.ticksLeft -= 20;
                int left = cage.ticksLeft / 20;

                // FIX: Removed chat countdown messages — sounds only
                if (left == 10 || (left <= 5 && left > 0)) {
                    world.playSound(center, Sound.NOTE_PLING, 0.5f, left <= 5 ? 1.5f : 1.0f);
                }

                if (cage.ticksLeft <= 0) {
                    cancel();
                    destroyCage(user, target, cage);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        return true;
    }

    @SuppressWarnings("deprecation")
    private Material getMaterialForPos(int x, int y, int z) {
        boolean isFloor   = (y == 0);
        boolean isCeiling = (y == 4);
        boolean isOuter   = (Math.abs(x) == 2 || Math.abs(z) == 2);

        if (isFloor || isCeiling) return Material.OBSIDIAN;
        if (isOuter)              return Material.IRON_FENCE;
        return null;
    }

    // ── Cage pearl containment ────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCagedPearlInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) return;

        Player player = event.getPlayer();
        if (getCageInvolvingPlayer(player.getUniqueId()) == null) return;

        event.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCagedPearlLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof EnderPearl)) return;
        if (!(event.getEntity().getShooter() instanceof Player)) return;

        Player shooter = (Player) event.getEntity().getShooter();
        if (getCageInvolvingPlayer(shooter.getUniqueId()) == null) return;

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCagedPearlTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;

        Player player = event.getPlayer();
        ActiveCage cage = getCageInvolvingPlayer(player.getUniqueId());
        if (cage == null) return;
        if (isInsideCageBounds(event.getTo(), cage)) return;

        event.setCancelled(true);
    }

    private static boolean isInsideCageBounds(Location loc, ActiveCage cage) {
        if (loc == null || loc.getWorld() == null || cage.center.getWorld() == null) return false;
        if (!loc.getWorld().equals(cage.center.getWorld())) return false;

        int cx = cage.center.getBlockX();
        int cy = cage.center.getBlockY();
        int cz = cage.center.getBlockZ();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        return x >= cx - CAGE_BOX_HALF_EXTENT && x <= cx + CAGE_BOX_HALF_EXTENT
                && z >= cz - CAGE_BOX_HALF_EXTENT && z <= cz + CAGE_BOX_HALF_EXTENT
                && y >= cy && y <= cy + CAGE_BOX_HEIGHT;
    }

    private void destroyCage(Player user, Player target, ActiveCage cage) {
        cage.restore();
        activeCages.remove(cage.ownerId);

        World world = cage.center.getWorld();
        if (world != null) {
            world.playSound(cage.center, Sound.EXPLODE, 0.6f, 1.5f);
            world.playEffect(cage.center.clone().add(0, 2, 0), Effect.SMOKE, 8);
        }
        if (user   != null && user.isOnline())
            user.sendMessage(ChatUtil.color("&6&lCAGE &8» &7Your cage has expired."));
        if (target != null && target.isOnline())
            target.sendMessage(ChatUtil.color("&6&lCAGE &8» &7The cage has been removed."));
    }

    public void cleanupAllCages() {
        for (ActiveCage cage : activeCages.values()) cage.restore();
        activeCages.clear();
    }

    /** Owner or victim of any non-expired cage. */
    private ActiveCage getCageInvolvingPlayer(UUID playerId) {
        for (ActiveCage cage : activeCages.values()) {
            if (cage.restored) continue;
            if (cage.ownerId.equals(playerId) || cage.targetId.equals(playerId)) return cage;
        }
        return null;
    }

    /** True if a new 5×5×5 cage at {@code center} would intersect an existing cage's blocks. */
    private boolean wouldOverlapActiveCage(Location center) {
        if (center.getWorld() == null) return false;
        for (ActiveCage existing : activeCages.values()) {
            if (existing.restored) continue;
            if (!existing.center.getWorld().equals(center.getWorld())) continue;
            if (cageBoxesOverlap(center, existing.center)) return true;
        }
        return false;
    }

    private static boolean cageBoxesOverlap(Location a, Location b) {
        int dx = Math.abs(a.getBlockX() - b.getBlockX());
        int dy = Math.abs(a.getBlockY() - b.getBlockY());
        int dz = Math.abs(a.getBlockZ() - b.getBlockZ());
        return dx <= CAGE_BOX_HALF_EXTENT * 2
                && dy <= CAGE_BOX_HEIGHT
                && dz <= CAGE_BOX_HALF_EXTENT * 2;
    }

    // ── ActiveCage ────────────────────────────────────────────────────────────

    private static class ActiveCage {
        final UUID             ownerId;
        final UUID             targetId;
        final List<BlockState> savedStates;
        final Location         center;
        int                    ticksLeft;
        volatile boolean       restored = false;

        ActiveCage(UUID ownerId, UUID targetId,
                   List<BlockState> savedStates, Location center, int ticksLeft) {
            this.ownerId     = ownerId;
            this.targetId    = targetId;
            this.savedStates = savedStates;
            this.center      = center;
            this.ticksLeft   = ticksLeft;
        }

        synchronized void restore() {
            if (restored) return;
            restored = true;
            for (BlockState state : savedStates) state.update(true, false);
        }
    }

    // ── Cooldowns ─────────────────────────────────────────────────────────────

    private static boolean isPetCooldownBypassed(Player player) {
        return player != null
                && (player.hasPermission("apex.staff") || player.hasPermission("apex.admin"));
    }

    public boolean isOnCooldown(Player player, PetType type) {
        if (isPetCooldownBypassed(player)) return false;
        Map<PetType, Long> pMap = cooldowns.get(player.getUniqueId());
        if (pMap == null) return false;
        Long expiry = pMap.get(type);
        return expiry != null && System.currentTimeMillis() < expiry;
    }

    public long getCooldownLeft(Player player, PetType type) {
        if (isPetCooldownBypassed(player)) return 0;
        Map<PetType, Long> pMap = cooldowns.get(player.getUniqueId());
        if (pMap == null) return 0;
        Long expiry = pMap.get(type);
        return expiry == null ? 0 : Math.max(0L, (expiry - System.currentTimeMillis()) / 1000L);
    }

    public void setCooldown(Player player, PetType type, int seconds) {
        if (isPetCooldownBypassed(player)) return;
        cooldowns.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(type, System.currentTimeMillis() + (seconds * 1000L));
    }

    public void clearCooldowns(Player player) {
        cooldowns.remove(player.getUniqueId());
    }
}
