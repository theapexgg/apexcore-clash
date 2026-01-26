package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.util.List;

public class StarMerchantManager implements Listener {

    private final ApexCore plugin;
    private Villager merchant;
    private Location merchantLoc;

    // --- CONFIG ---
    // UPDATED: $95 Price for Smooth Economy
    private static final int STAR_PRICE = 45;
    private static final String MERCHANT_NAME = ChatColor.translateAlternateColorCodes('&', "&e&lStar Merchant");

    public StarMerchantManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);

        if (plugin.getConfig().contains("locations.star-merchant")) {
            this.merchantLoc = (Location) plugin.getConfig().get("locations.star-merchant");
            spawnMerchant(this.merchantLoc);
        }
    }

    public void setMerchantLocation(Location loc) {
        this.merchantLoc = loc;
        plugin.getConfig().set("locations.star-merchant", loc);
        plugin.saveConfig();
        spawnMerchant(loc);
    }

    public void spawnMerchant(Location loc) {
        if (loc == null) return;
        despawnMerchant();

        this.merchantLoc = loc;
        World world = loc.getWorld();

        if (!world.isChunkLoaded(loc.getChunk())) {
            world.loadChunk(loc.getChunk());
        }

        merchant = (Villager) world.spawnEntity(loc, EntityType.VILLAGER);
        merchant.setCustomName(MERCHANT_NAME);
        merchant.setCustomNameVisible(true);
        merchant.setRemoveWhenFarAway(false);
        merchant.setProfession(Villager.Profession.PRIEST); // Purple robe fits "Mystical/Star" theme

        // Stats
        merchant.setMaxHealth(2048);
        merchant.setHealth(2048);
        merchant.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, Integer.MAX_VALUE, 255, false, false));
        merchant.addPotionEffect(new PotionEffect(PotionEffectType.JUMP, Integer.MAX_VALUE, 200, false, false));

        disableAI(merchant);

        // Position Lock Task
        new BukkitRunnable() {
            @Override
            public void run() {
                if (merchant == null || merchant.isDead()) {
                    this.cancel();
                    return;
                }
                if (merchant.getLocation().distanceSquared(merchantLoc) > 0.05) {
                    Location target = merchantLoc.clone();
                    target.setYaw(merchantLoc.getYaw());
                    target.setPitch(merchantLoc.getPitch());
                    merchant.teleport(target);
                    merchant.setVelocity(new Vector(0,0,0));
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void despawnMerchant() {
        if (merchant != null && !merchant.isDead()) {
            merchant.remove();
        }
        merchant = null;
    }

    // --- INTERACTION ---
    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (merchant != null && event.getRightClicked().getUniqueId().equals(merchant.getUniqueId())) {
            event.setCancelled(true);
            sellStars(event.getPlayer());
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (merchant != null && event.getEntity().getUniqueId().equals(merchant.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    public void sellStars(Player player) {
        Inventory inv = player.getInventory();
        int starsSold = 0;

        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (isValidStar(item)) {
                starsSold += item.getAmount();
                inv.setItem(i, null);
            }
        }

        if (starsSold > 0) {
            double total = starsSold * STAR_PRICE;
            plugin.getEconomyManager().deposit(player, total);
            player.sendMessage(ChatColor.GREEN + "You sold " + ChatColor.WHITE + starsSold +
                    ChatColor.GREEN + " Nether Stars for " + ChatColor.GOLD + "$" + (int)total + "!");
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        } else {
            player.sendMessage(ChatColor.RED + "You don't have any valid Nether Stars to sell");
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        }
    }

    private boolean isValidStar(ItemStack item) {
        if (item == null || item.getType() != Material.NETHER_STAR) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;

        // Strict check: only buys stars with "Star Merchant" in lore
        // This allows you to have other special stars (like Event Stars) that can't be sold here
        for (String line : item.getItemMeta().getLore()) {
            if (ChatColor.stripColor(line).contains("Star Merchant")) return true;
        }
        return false;
    }

    // --- UTILS ---
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (merchantLoc == null) return;
        Chunk c = event.getChunk();
        if (c.getX() == merchantLoc.getChunk().getX() && c.getZ() == merchantLoc.getChunk().getZ()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Entity e : c.getEntities()) {
                    if (e.getType() == EntityType.VILLAGER && e.getCustomName() != null && e.getCustomName().equals(MERCHANT_NAME)) {
                        e.remove();
                    }
                }
                spawnMerchant(merchantLoc);
            }, 10L);
        }
    }

    private void disableAI(Entity entity) {
        try {
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            Class<?> nbtTagClass = Class.forName("net.minecraft.server." + getNMSVersion() + ".NBTTagCompound");
            Object nbtTag = nbtTagClass.newInstance();
            Method c = nmsEntity.getClass().getMethod("c", nbtTagClass);
            c.invoke(nmsEntity, nbtTag);
            Method setInt = nbtTagClass.getMethod("setInt", String.class, int.class);
            setInt.invoke(nbtTag, "NoAI", 1);
            setInt.invoke(nbtTag, "Silent", 1);
            Method f = nmsEntity.getClass().getMethod("f", nbtTagClass);
            f.invoke(nmsEntity, nbtTag);
        } catch (Exception ignored) {}
    }

    private String getNMSVersion() {
        return Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
    }
}
