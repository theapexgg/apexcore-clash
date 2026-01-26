package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

public class HeadMerchantManager implements Listener {

    private final ApexCore plugin;
    private Villager merchant;
    private Location merchantLoc;

    // Configurable constants
    private static final int HEAD_PRICE = 50;
    private static final String MERCHANT_NAME = ChatColor.translateAlternateColorCodes('&', "&6&lHead Merchant");

    public HeadMerchantManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Load location from config if it exists
        if (plugin.getConfig().contains("locations.head-merchant")) {
            this.merchantLoc = (Location) plugin.getConfig().get("locations.head-merchant");
            spawnMerchant(this.merchantLoc);
        }
    }

    public void setMerchantLocation(Location loc) {
        this.merchantLoc = loc;
        plugin.getConfig().set("locations.head-merchant", loc);
        plugin.saveConfig();
        spawnMerchant(loc);
    }

    public void spawnMerchant(Location loc) {
        if (loc == null) return;

        despawnMerchant(); // Clear existing

        this.merchantLoc = loc;
        World world = loc.getWorld();

        // Ensure chunk is loaded
        if (!world.isChunkLoaded(loc.getChunk())) {
            world.loadChunk(loc.getChunk());
        }

        merchant = (Villager) world.spawnEntity(loc, EntityType.VILLAGER);
        merchant.setCustomName(MERCHANT_NAME);
        merchant.setCustomNameVisible(true);
        merchant.setRemoveWhenFarAway(false);
        merchant.setProfession(Villager.Profession.LIBRARIAN);

        // 1.8 Stats & Effects
        merchant.setMaxHealth(2048);
        merchant.setHealth(2048);
        merchant.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, Integer.MAX_VALUE, 255, false, false));
        merchant.addPotionEffect(new PotionEffect(PotionEffectType.JUMP, Integer.MAX_VALUE, 200, false, false));

        // Disable AI (Reflection for 1.8 compatibility)
        disableAI(merchant);

        // Hard lock position task
        new BukkitRunnable() {
            @Override
            public void run() {
                if (merchant == null || merchant.isDead()) {
                    this.cancel();
                    return;
                }

                // Teleport back if pushed
                if (merchant.getLocation().distanceSquared(merchantLoc) > 0.05) {
                    Location target = merchantLoc.clone();
                    target.setYaw(merchantLoc.getYaw()); // Keep original rotation
                    target.setPitch(merchantLoc.getPitch());
                    merchant.teleport(target);
                    merchant.setVelocity(new Vector(0,0,0));
                }

                // Force Profession Persistence
                if (merchant.getProfession() != Villager.Profession.LIBRARIAN) {
                    merchant.setProfession(Villager.Profession.LIBRARIAN);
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

    /**
     * NMS Reflection to disable AI in 1.8.8
     * This prevents looking around, moving, or interacting.
     */
    private void disableAI(Entity entity) {
        try {
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            Class<?> nbtTagClass = Class.forName("net.minecraft.server." + getNMSVersion() + ".NBTTagCompound");
            Object nbtTag = nbtTagClass.newInstance();

            // Get current NBT
            Method c = nmsEntity.getClass().getMethod("c", nbtTagClass);
            c.invoke(nmsEntity, nbtTag);

            // Set NoAI
            Method setInt = nbtTagClass.getMethod("setInt", String.class, int.class);
            setInt.invoke(nbtTag, "NoAI", 1);
            setInt.invoke(nbtTag, "Silent", 1); // Also silence them

            // Write back
            Method f = nmsEntity.getClass().getMethod("f", nbtTagClass);
            f.invoke(nmsEntity, nbtTag);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String getNMSVersion() {
        return Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
    }

    // --- Events & Protection ---

    @EventHandler
    public void onMerchantDamage(EntityDamageEvent event) {
        if (merchant != null && event.getEntity().getUniqueId().equals(merchant.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMerchantInteract(PlayerInteractEntityEvent event) {
        if (merchant != null && event.getRightClicked().getUniqueId().equals(merchant.getUniqueId())) {
            event.setCancelled(true); // Stop trading UI
            sellHeads(event.getPlayer());
        }
    }

    // Chunk Persistence: Respawn if chunk reloads to avoid "ghost" entities
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (merchantLoc == null) return;

        Chunk c = event.getChunk();
        if (c.getX() == merchantLoc.getChunk().getX() && c.getZ() == merchantLoc.getChunk().getZ()) {
            // Delay slightly to ensure world is ready
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                // Remove duplicates in the chunk if any exist
                for (Entity e : c.getEntities()) {
                    if (e.getType() == EntityType.VILLAGER && e.getCustomName() != null && e.getCustomName().equals(MERCHANT_NAME)) {
                        e.remove();
                    }
                }
                spawnMerchant(merchantLoc);
            }, 10L);
        }
    }

    // --- Logic ---

    public boolean isHeadMerchant(Entity entity) {
        return merchant != null && entity.getUniqueId().equals(merchant.getUniqueId());
    }

    public void sellHeads(Player player) {
        Inventory inv = player.getInventory();
        int headsSold = 0;

        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);

            if (isValidHead(item)) {
                headsSold += item.getAmount();
                inv.setItem(i, null);
            }
        }

        if (headsSold > 0) {
            double totalValue = headsSold * HEAD_PRICE;
            plugin.getEconomyManager().deposit(player, totalValue);

            player.sendMessage(ChatColor.GREEN + "You sold " + ChatColor.WHITE + headsSold +
                    ChatColor.GREEN + " heads for " + ChatColor.GOLD + "$" + (int)totalValue + "!");
            player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1f);
        } else {
            player.sendMessage(ChatColor.RED + "You don't have any valid heads to sell.");
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        }
    }

    private boolean isValidHead(ItemStack item) {
        if (item == null || item.getType() != Material.SKULL_ITEM) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;

        List<String> lore = item.getItemMeta().getLore();
        for (String line : lore) {
            if (line.contains("$50")) return true;
        }
        return false;
    }
}
