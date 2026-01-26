package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FishingManager;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;

public class FishingListener implements Listener {

    private final ApexCore plugin;

    public FishingListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onFish(PlayerFishEvent e) {
        Player p = e.getPlayer();
        FishingManager manager = plugin.getFishingManager();

        // 1. CHECK BAN STATUS
        if (manager.isBanned(p)) {
            e.setCancelled(true);
            long seconds = manager.getBanTimeLeft(p);
            p.sendMessage(ChatColor.RED + "You are fishing banned for " + seconds + "s.");
            return;
        }

        // 2. CHECK ACTIVE CAPTCHA
        if (manager.isCaptchaActive(p)) {
            e.setCancelled(true);
            p.sendMessage(ChatColor.RED + "⚠ Type the code in chat to continue fishing! ⚠");
            return;
        }

        // Standard checks
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(e.getCaught() instanceof Item)) return;

        // 3. REGION CHECK
        if (!isInArena(p)) {
            e.setCancelled(true);
            p.sendMessage(ChatColor.RED + "You must be in the fishing area!");
            return;
        }

        Item caught = (Item) e.getCaught();
        caught.remove();

        // 4. GIVE LOOT
        ItemStack loot = manager.getFishingLoot();
        HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(loot);

        // Handle Inventory Full
        if (!leftover.isEmpty()) {
            p.getWorld().dropItem(p.getLocation(), leftover.get(0));
            p.sendMessage(ChatColor.RED + "Inventory full! Fish dropped.");
        }

        // 5. UPDATE PROGRESS & CHECK CAPTCHA THRESHOLD
        manager.getFishingContest().addFish(p);
        manager.handleCatch(p); // Triggers captcha every 10-12 fish

        // Visuals
        p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1.5f);
    }

    private boolean isInArena(Player p) {
        try {
            for (ProtectedRegion r : WGBukkit.getRegionManager(p.getWorld()).getApplicableRegions(p.getLocation())) {
                if (r.getId().equalsIgnoreCase("arena")) {
                    return true;
                }
            }
            return false;
        } catch (NoClassDefFoundError | Exception ex) {
            // Fallback if WorldGuard is missing or error occurs
            return true;
        }
    }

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
        if (e.getEntity() instanceof Villager && e.getEntity().getCustomName() != null) {
            if (ChatColor.stripColor(e.getEntity().getCustomName()).contains("Fish Merchant")) {
                e.setCancelled(true);
            }
        }
    }
}
