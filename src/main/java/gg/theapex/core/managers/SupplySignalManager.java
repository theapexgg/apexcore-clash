package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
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
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.FireworkEffect;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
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
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&c&lSUPPLY DROP &8» &7" + owner.getName() + " has signaled a drop at &4X:" +
                        blockLoc.getBlockX() + ", Z:" + blockLoc.getBlockZ() + "! &7Landing in 25s..."));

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
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&a&lSUPPLY DROP HAS LANDED! &7(" + owner.getName() + " has &c7s&7 exclusive access)"));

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

    // --- Supply flare chest: strong mid-fight loot (keys, notes, books, gear) ---
    private void fillChest(Inventory inv) {
        inv.clear();

        int pearls = 8 + random.nextInt(9);
        int xp = 20 + random.nextInt(17);

        inv.setItem(0, createNamedItem(Material.ENDER_PEARL, pearls, 0, "&dEnder Pearl"));
        inv.setItem(1, createNamedItem(Material.EXP_BOTTLE, xp, 0, "&aExperience Bottle"));

        int rolls = 6 + random.nextInt(4);

        for (int i = 0; i < rolls; i++) {
            int slot = getEmptySlot(inv);
            if (slot == -1) break;

            int roll = random.nextInt(1000) + 1;

            if (roll <= 40) {
                setCrateKey(inv, slot, "vote", 1);
            } else if (roll <= 70) {
                setCrateKey(inv, slot, "event", 1);
            } else if (roll <= 180) {
                inv.setItem(slot, plugin.getItemManager().createBankNote(55 + random.nextInt(96)));
            } else if (roll <= 260) {
                inv.setItem(slot, createPotion(8201, "&cStrength I (3:00)"));
            } else if (roll <= 300) {
                ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
                sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
                sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
                sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 2);
                ItemMeta meta = sword.getItemMeta();
                meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lSharp V Sword"));
                sword.setItemMeta(meta);
                inv.setItem(slot, sword);
            } else if (roll <= 420) {
                inv.setItem(slot, getDiamondPiece(3));
            } else if (roll <= 560) {
                inv.setItem(slot, getDiamondPiece(2));
            } else if (roll <= 700) {
                inv.setItem(slot, getDiamondPiece(1));
            } else if (roll <= 780) {
                inv.setItem(slot, plugin.getItemManager().getCombatWeb(4));
            } else if (roll <= 860) {
                inv.setItem(slot, plugin.getItemManager().getMysteryBook("Common"));
            } else if (roll <= 930) {
                inv.setItem(slot, plugin.getItemManager().getMysteryBook("Rare"));
            } else if (roll <= 970) {
                inv.setItem(slot, plugin.getItemManager().getMysteryBook("Legendary"));
            } else {
                inv.setItem(slot, new ItemStack(Material.GOLDEN_APPLE, 6 + random.nextInt(7)));
            }
        }
    }

    private void setCrateKey(Inventory inv, int slot, String crateId, int amount) {
        if (plugin.getCrateManager() == null) return;
        Crate c = plugin.getCrateManager().getCrate(crateId);
        if (c == null) return;
        ItemStack k = c.getKeyItem().clone();
        k.setAmount(amount);
        inv.setItem(slot, k);
    }

    // --- HELPER: DIAMOND ARMOR PIECE ---
    private ItemStack getDiamondPiece(int protLevel) {
        Material[] armor = {
                Material.DIAMOND_HELMET,
                Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_BOOTS
        };

        ItemStack piece = new ItemStack(armor[random.nextInt(armor.length)]);
        piece.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, protLevel);
        piece.addEnchantment(Enchantment.DURABILITY, 3); // Always Unb 3

        ItemMeta meta = piece.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                "&9Prot " + protLevel + " " + piece.getType().name().replace("DIAMOND_", "").replace("_", " ")));
        piece.setItemMeta(meta);

        return piece;
    }


    // --- HELPER METHODS ---

    private ItemStack createNamedItem(Material mat, int amount, int data, String name) {
        ItemStack item = new ItemStack(mat, amount, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPotion(int durability, String name) {
        ItemStack pot = new ItemStack(Material.POTION, 1, (short) durability);
        ItemMeta meta = pot.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        pot.setItemMeta(meta);
        return pot;
    }

    private ItemStack getRandomBook() {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();

        // Strict: Sharp 5 is IMPOSSIBLE here. Max Sharp 3.
        // Players must trade/combine to get God sets.
        if (random.nextInt(100) < 50) {
            meta.addStoredEnchant(Enchantment.DAMAGE_ALL, 1 + random.nextInt(3), true); // Sharp 1-3
        } else {
            meta.addStoredEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, 1 + random.nextInt(2), true); // Prot 1-2
        }

        book.setItemMeta(meta);
        return book;
    }

    private ItemStack getRandomGear() {
        Material[] gear = {
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS, Material.DIAMOND_SWORD
        };
        ItemStack item = new ItemStack(gear[random.nextInt(gear.length)]);

        // Strict: No God Gear. Unbreaking only guaranteed.
        // Prot/Sharp is 50/50 chance.
        item.addEnchantment(Enchantment.DURABILITY, 1 + random.nextInt(2)); // Unb 1-2

        if (random.nextBoolean()) {
            if (item.getType().toString().contains("SWORD")) {
                item.addEnchantment(Enchantment.DAMAGE_ALL, 1 + random.nextInt(2)); // Sharp 1-2
            } else {
                item.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 1); // Prot 1 only
            }
        }
        return item;
    }

    private int getEmptySlot(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null || inv.getItem(i).getType() == Material.AIR) return i;
        }
        return -1;
    }

    // --- HOLOGRAM LOGIC (DHAPI) ---

    private void createSupplyHologram(Location loc, String ownerName) {
        String id = holoId(loc);
        if (DHAPI.getHologram(id) != null) return;

        Location holoLoc = loc.clone().add(0.5, 2.5, 0.5); // Lifted slightly higher for visibility
        List<String> lines = Arrays.asList(
                "&c&lSUPPLY DROP",
                "&7Requested by &f" + ownerName,
                "&eUnlocks soon..."
        );
        DHAPI.createHologram(id, holoLoc, true, lines);
    }

    private void updateSupplyHologram(Location loc) {
        String id = holoId(loc);
        Hologram holo = DHAPI.getHologram(id);
        if (holo == null) return;

        List<String> lines = Arrays.asList(
                "&c&lSUPPLY DROP",
                "&a&lUNLOCKED"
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
