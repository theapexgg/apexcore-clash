package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.ChatUtil;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.FireworkEffect;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class SupplySignalManager {

    private final ApexCore plugin;
    private final Random random = new Random();
    private final Map<Location, UUID> lockedChests = new HashMap<>();

    public SupplySignalManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isFlare(ItemStack item) {
        return item != null
                && item.getType() == Material.REDSTONE_TORCH_ON
                && item.hasItemMeta()
                && item.getItemMeta().hasDisplayName()
                && ChatColor.stripColor(item.getItemMeta().getDisplayName()).contains("Supply Signal");
    }

    public boolean startSignal(final Location loc, final Player owner) {
        final Location blockLoc = toBlockLocation(loc);
        Bukkit.broadcastMessage(ChatUtil.color("&6&lAPEX &8» &7"
                + owner.getName() + " &7called a &6supply cache &7at &c"
                + blockLoc.getBlockX() + ", " + blockLoc.getBlockZ() + "&7. &e25s&7."));

        new BukkitRunnable() {
            int seconds = 25;
            @Override
            public void run() {
                if (seconds % 10 == 0 || seconds <= 5) {
                    spawnFirework(blockLoc);
                    blockLoc.getWorld().playSound(blockLoc, Sound.NOTE_PLING, 2f, 2f);
                }
                if (seconds == 0) {
                    spawnCrate(blockLoc, owner);
                    cancel();
                }
                seconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
        return true;
    }

    private void spawnCrate(final Location loc, final Player owner) {
        final Location chestLoc = toBlockLocation(loc);
        Block b = chestLoc.getBlock();
        b.setType(Material.CHEST);

        if (!(b.getState() instanceof Chest)) return;
        Chest chest = (Chest) b.getState();
        fillChest(chest.getInventory());
        chest.update();

        lockedChests.put(chestLoc, owner.getUniqueId());
        createSupplyHologram(chestLoc, owner.getName());

        chestLoc.getWorld().strikeLightningEffect(chestLoc);
        Bukkit.broadcastMessage(ChatUtil.color("&6&lAPEX &8» &7Supply cache landed. &f"
                + owner.getName() + " &7has &e7s &7first claim."));

        // Unlock task (7s)
        new BukkitRunnable() {
            @Override public void run() {
                lockedChests.remove(chestLoc);
                updateSupplyHologram(chestLoc);
            }
        }.runTaskLater(plugin, 140L);

        // Despawn task (2m)
        new BukkitRunnable() {
            @Override public void run() {
                lockedChests.remove(chestLoc);
                if (chestLoc.getBlock().getType() == Material.CHEST && chestLoc.getBlock().getState() instanceof Chest) {
                    Chest c = (Chest) chestLoc.getBlock().getState();
                    c.getInventory().clear();
                    chestLoc.getBlock().setType(Material.AIR);
                    chestLoc.getWorld().playEffect(chestLoc, Effect.SMOKE, 0);
                }
                removeSupplyHologram(chestLoc);
            }
        }.runTaskLater(plugin, 20L * 120);
    }

    private void fillChest(Inventory inv) {
        SupplyDropLoot.fillSignalChest(plugin, inv, random);
    }

    // --- HOLOGRAM LOGIC (DHAPI) ---

    private void createSupplyHologram(Location loc, String ownerName) {
        String id = holoId(loc);
        if (DHAPI.getHologram(id) != null) return;

        Location holoLoc = loc.clone().add(0.5, 2.5, 0.5); // Lifted slightly higher for visibility
        List<String> lines = Arrays.asList(
                "&6&lSupply Cache",
                "&7By &f" + ownerName,
                "&e7s &7first claim"
        );
        DHAPI.createHologram(id, holoLoc, true, lines);
    }

    private void updateSupplyHologram(Location loc) {
        String id = holoId(loc);
        Hologram holo = DHAPI.getHologram(id);
        if (holo == null) return;

        List<String> lines = Arrays.asList(
                "&6&lSupply Cache",
                "&aOpen"
        );
        DHAPI.setHologramLines(holo, lines);
    }

    private void removeSupplyHologram(Location loc) {
        String id = holoId(loc);
        Hologram holo = DHAPI.getHologram(id);
        if (holo != null) {
            holo.delete(); // Cleaner than clearing lines
        }
    }

    private String holoId(Location loc) {
        return "supply_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    public boolean isChestLocked(Location chestLoc, Player player) {
        UUID ownerId = lockedChests.get(toBlockLocation(chestLoc));
        return ownerId != null && !ownerId.equals(player.getUniqueId());
    }

    public String getOwnerName(Location chestLoc) {
        UUID ownerId = lockedChests.get(toBlockLocation(chestLoc));
        if (ownerId == null) return "FREE";
        Player owner = Bukkit.getPlayer(ownerId);
        return owner != null ? owner.getName() : "UNKNOWN";
    }

    private Location toBlockLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private void spawnFirework(Location loc) {
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0.5, 1, 0.5), EntityType.FIREWORK);
        FireworkMeta fm = fw.getFireworkMeta();
        FireworkEffect effect = FireworkEffect.builder().withColor(Color.RED).with(FireworkEffect.Type.BALL_LARGE).build();
        fm.addEffect(effect);
        fm.setPower(1);
        fw.setFireworkMeta(fm);
    }
}
