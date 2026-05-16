package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.utils.ChatUtil;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Field;
import java.util.concurrent.ThreadLocalRandom;

public class FishingListener implements Listener {

    private static final String PREFIX = ChatUtil.color("&b&lFISHING &8» &f");

    private final ApexCore plugin;

    public FishingListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        Player        p       = e.getPlayer();
        FishingManager manager = plugin.getFishingManager();

        // ── Anti-AFK checks ───────────────────────────────────────────────────
        if (manager.isBanned(p)) {
            e.setCancelled(true);
            long seconds = manager.getBanTimeLeft(p) / 1000L;
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cYou are fishing-banned for &f" + seconds + "s&c."));
            return;
        }

        if (manager.isCaptchaActive(p)) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cType the captcha code in chat before fishing!"));
            return;
        }

        // ── QUICK_BITE: reduce hook wait time on cast ─────────────────────────
        if (e.getState() == PlayerFishEvent.State.FISHING && e.getHook() != null) {
            ItemStack rod      = p.getItemInHand();
            int quickBite      = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.QUICK_BITE);
            if (quickBite > 0) {
                double reduction = ApexEnchant.QUICK_BITE.getValue(quickBite);
                int minWait      = Math.max(20,  (int) Math.round(100 * (1.0 - reduction)));
                int maxWait      = Math.max(minWait + 20, (int) Math.round(600 * (1.0 - reduction)));
                setHookWaitTime(e.getHook(), ThreadLocalRandom.current().nextInt(minWait, maxWait));
            }
            return; // FISHING state — nothing else to process
        }

        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(e.getCaught() instanceof Item)) return;

        // ── Region check ──────────────────────────────────────────────────────
        if (!isInFishingArena(p)) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cYou must be inside the fishing area to catch fish!"));
            return;
        }

        // ── Inventory space check ─────────────────────────────────────────────
        if (p.getInventory().firstEmpty() == -1) {
            e.setCancelled(true);
            p.sendMessage(PREFIX + ChatUtil.color(
                    "&cYour inventory is full — make space before fishing!"));
            return;
        }

        Item caught    = (Item) e.getCaught();
        ItemStack rod  = p.getItemInHand();

        // ── Roll catch (regular fish table + rare special table) ─────────────
        int looter = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.LOOTER);
        ItemStack loot = manager.rollFishingCatch(p, looter);
        if (loot != null) {
            caught.setItemStack(loot);
            p.getInventory().addItem(loot);
        }
        caught.remove();

        p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1.5f);
        manager.handleCatch(p);

        // ── MULTI_CATCH: extra fish ───────────────────────────────────────────
        int multiCatch = plugin.getCombatEnchantListener().getEnchantLevel(rod, ApexEnchant.MULTI_CATCH);
        if (multiCatch > 0) {
            int extras = (int) ApexEnchant.MULTI_CATCH.getValue(multiCatch);
            int given  = 0;
            for (int i = 0; i < extras; i++) {
                ItemStack bonus = manager.getRegularFishLoot(looter);
                if (p.getInventory().firstEmpty() != -1) {
                    p.getInventory().addItem(bonus);
                    given++;
                } else {
                    p.getWorld().dropItemNaturally(p.getLocation(), bonus);
                    given++;
                }
            }
            if (given > 0) {
                if (plugin.getStatsManager() != null) {
                    plugin.getStatsManager().addStat(p.getUniqueId(), "fish_caught", given);
                }
                p.sendMessage(PREFIX + ChatUtil.color(
                        "&aMulti-Catch! &f+" + given + " extra fish caught."));
            }
        }
    }

    // ── Fish Merchant ─────────────────────────────────────────────────────────

    @EventHandler
    public void onMerchantClick(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Villager)) return;
        Villager v = (Villager) e.getRightClicked();
        if (v.getCustomName() == null) return;
        if (ChatColor.stripColor(v.getCustomName()).contains("Fish Merchant")) {
            e.setCancelled(true);
            plugin.getFishingManager().sellFish(e.getPlayer());
        }
    }

    @EventHandler
    public void onMerchantDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Villager)) return;
        Villager v = (Villager) e.getEntity();
        if (v.getCustomName() != null
                && ChatColor.stripColor(v.getCustomName()).contains("Fish Merchant")) {
            e.setCancelled(true);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Reduces hook wait time via NMS reflection.
     * On 1.8.9 the countdown field is named 'e' in EntityFishingHook.
     * Silently degrades — fishing still works without wait time reduction.
     */
    private void setHookWaitTime(org.bukkit.entity.Fish hook, int ticks) {
        try {
            Object nmsHook = hook.getClass().getMethod("getHandle").invoke(hook);
            Field waitField = nmsHook.getClass().getDeclaredField("e");
            waitField.setAccessible(true);
            waitField.setInt(nmsHook, ticks);
        } catch (Exception ex) {
            plugin.getLogger().fine("[QuickBite] setHookWaitTime failed: " + ex.getMessage());
        }
    }

    /**
     * Checks whether the player is inside the configured fishing region.
     *
     * Config key: fishing.region (default: "arena")
     *
     * Fail-open behavior:
     * - If WorldGuard is unavailable, fishing is allowed.
     * - If the configured region id does not exist in this world, fishing is allowed.
     *   (Prevents accidental hard-lock when region names are changed on prod.)
     */
    private boolean isInFishingArena(Player p) {
        try {
            if (WGBukkit.getRegionManager(p.getWorld()) == null) return true;

            String regionId = plugin.getConfig().getString("fishing.region", "arena");
            if (regionId == null) regionId = "arena";
            regionId = regionId.trim();
            if (regionId.isEmpty()) return true;

            // If admins renamed or deleted the configured region, do not brick fishing.
            if (WGBukkit.getRegionManager(p.getWorld()).getRegion(regionId) == null) {
                return true;
            }

            for (ProtectedRegion r : WGBukkit.getRegionManager(p.getWorld())
                    .getApplicableRegions(p.getLocation())) {
                if (r.getId().equalsIgnoreCase(regionId)) return true;
            }
            return false;
        } catch (NoClassDefFoundError | Exception ex) {
            return true;
        }
    }
}
