package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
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
                Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                        "&e&lSUPPLY DROP &8» &7Now free for everyone at X:" + chestLoc.getBlockX() + ", Z:" + chestLoc.getBlockZ()));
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

    // --- ⚔️ STRICT ECONOMY LOOT TABLE ---
// --- ⚔️ ULTRA-STRICT KITPVP ECONOMY - EXTREME SCARCITY ---
    private void fillChest(Inventory inv) {
        inv.clear();

        // 1. GUARANTEED LOOT (Bare Minimum)
        int pearls = 2 + random.nextInt(2); // 2-3 pearls
        int xp = 4 + random.nextInt(5);     // 4-8 XP bottles

        inv.setItem(0, createNamedItem(Material.ENDER_PEARL, pearls, 0, "&dEnder Pearl"));
        inv.setItem(1, createNamedItem(Material.EXP_BOTTLE, xp, 0, "&aExperience Bottle"));

        // 2. RNG ROLLS (2 to 3 items max - strict scarcity)
        int rolls = 2 + random.nextInt(2);

        for (int i = 0; i < rolls; i++) {
            int slot = getEmptySlot(inv);
            if (slot == -1) break;

            int roll = random.nextInt(1000) + 1; // 1-1000 for precise percentages

            // --- LOOT DISTRIBUTION (ULTRA RARE) ---
            // 0.5%  : Vote Key (1 in 200)
            // 1%    : Sharp 5 Diamond Sword (1 in 100)
            // 2%    : Strength I Potion (1 in 50)
            // 5%    : Prot 3 Diamond Piece (1 in 20)
            // 12%   : Prot 2 Diamond Piece
            // 20%   : Prot 1 Diamond Piece
            // 10%   : 1 Cobweb (if lucky)
            // 49.5% : NOTHING (empty slot penalty)

            if (roll <= 5) {

                inv.setItem(slot, createPotion(8201, "&cStrength I (3:00)")); // Strength I

            }
            else if (roll <= 15) {
                // JACKPOT: Sharp 5 Diamond Sword (1%)
                ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
                sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
                sword.addEnchantment(Enchantment.DURABILITY, 3);
                sword.addEnchantment(Enchantment.FIRE_ASPECT, 2);

                ItemMeta meta = sword.getItemMeta();
                meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lSharp V Sword"));
                sword.setItemMeta(meta);
                inv.setItem(slot, sword);
            }
            else if (roll <= 35) {
                // VERY RARE: Strength I Potion (2%)
                inv.setItem(slot, createPotion(8201, "&cStrength I (3:00)")); // Strength I
            }
            else if (roll <= 85) {
                // RARE: Prot 3 Diamond Piece (5%)
                inv.setItem(slot, getDiamondPiece(3));
            }
            else if (roll <= 205) {
                // UNCOMMON: Prot 2 Diamond Piece (12%)
                inv.setItem(slot, getDiamondPiece(2));
            }
            else if (roll <= 405) {
                // COMMON: Prot 1 Diamond Piece (20%)
                inv.setItem(slot, getDiamondPiece(1));
            }
            else if (roll <= 505) {
                // TACTICAL: 1 Cobweb (10%)
                inv.setItem(slot, createNamedItem(Material.WEB, 1, 0, "&fCobweb"));
            }
            // ELSE: 49.5% chance of NOTHING (no item added to slot)
        }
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
