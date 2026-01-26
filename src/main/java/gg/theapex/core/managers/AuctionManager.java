package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionManager {

    public static final double MAX_PRICE = 1_000_000.0;

    // Thread-safe formatter to reduce GC pressure
    private static final ThreadLocal<DecimalFormat> DECIMAL_FORMAT = ThreadLocal.withInitial(() -> new DecimalFormat("#,##0.00"));
    private static final ThreadLocal<DecimalFormat> INT_FORMAT = ThreadLocal.withInitial(() -> new DecimalFormat("#,##0"));

    private final ApexCore plugin;
    private final List<AuctionItem> activeAuctions = Collections.synchronizedList(new ArrayList<>());
    private final Map<UUID, List<ItemStack>> collectionBin = new ConcurrentHashMap<>();

    private File file;
    private FileConfiguration config;

    public AuctionManager(ApexCore plugin) {
        this.plugin = plugin;
        loadData();
        startExpiryTask();
    }

    public static String formatCurrency(double value) {
        if (value % 1 == 0) {
            return INT_FORMAT.get().format(value);
        }
        return DECIMAL_FORMAT.get().format(value);
    }

    // --- Core Logic ---

    public boolean listItem(Player p, ItemStack item, double price) {
        // Double check safety
        if (Double.isNaN(price) || Double.isInfinite(price) || price > MAX_PRICE) {
            p.sendMessage(ChatColor.RED + "Invalid price detected.");
            return false;
        }

        int limit = getLimit(p);
        long currentListings = activeAuctions.stream().filter(a -> a.getSeller().equals(p.getUniqueId())).count();

        if (currentListings >= limit) {
            p.sendMessage(ChatColor.RED + "You have reached your listing limit of " + limit + ".");
            return false;
        }

        long expiry = System.currentTimeMillis() + 172800000L; // 48 hours
        AuctionItem auction = new AuctionItem(UUID.randomUUID(), p.getUniqueId(), p.getName(), item.clone(), price, expiry);

        activeAuctions.add(0, auction); // Add to top of list
        p.getInventory().removeItem(item);
        p.sendMessage(ChatColor.GREEN + "Item listed for $" + formatCurrency(price) + "!");

        saveDataAsync();
        return true;
    }

    public void buyItem(Player buyer, AuctionItem auction) {
        if (buyer.getUniqueId().equals(auction.getSeller())) {
            buyer.sendMessage(ChatColor.RED + "You cannot buy your own item.");
            return;
        }

        if (!activeAuctions.contains(auction)) {
            buyer.sendMessage(ChatColor.RED + "Item is no longer available.");
            return;
        }

        double balance = plugin.getEconomyManager().getBalance(buyer);
        if (balance < auction.getPrice()) {
            buyer.sendMessage(ChatColor.RED + "Insufficient funds.");
            return;
        }

        plugin.getEconomyManager().withdraw(buyer, auction.getPrice());
        plugin.getEconomyManager().deposit(plugin.getServer().getOfflinePlayer(auction.getSeller()), auction.getPrice());

        if (buyer.getInventory().firstEmpty() != -1) {
            buyer.getInventory().addItem(auction.getItem());
        } else {
            addToCollectionBin(buyer.getUniqueId(), auction.getItem());
            buyer.sendMessage(ChatColor.YELLOW + "Inventory full! Item sent to Collection Bin (/ah bin).");
        }

        activeAuctions.remove(auction);
        buyer.sendMessage(ChatColor.GREEN + "Purchase successful!");

        Player seller = plugin.getServer().getPlayer(auction.getSeller());
        if (seller != null) {
            seller.sendMessage(ChatColor.GREEN + buyer.getName() + " bought your item for $" + formatCurrency(auction.getPrice()));
        }

        saveDataAsync();
    }

    public void expireAuction(AuctionItem auction) {
        activeAuctions.remove(auction);
        addToCollectionBin(auction.getSeller(), auction.getItem());

        Player seller = plugin.getServer().getPlayer(auction.getSeller());
        if (seller != null) {
            seller.sendMessage(ChatColor.YELLOW + "Your listing expired and was moved to the Collection Bin.");
        }
    }

    public void cancelAuction(Player p, AuctionItem auction) {
        if (!auction.getSeller().equals(p.getUniqueId()) && !p.hasPermission("apex.admin")) return;

        activeAuctions.remove(auction);
        addToCollectionBin(auction.getSeller(), auction.getItem());

        p.sendMessage(ChatColor.GREEN + "Listing cancelled. Item moved to Collection Bin.");
        saveDataAsync();
    }

    // --- Collection Bin ---

    public void addToCollectionBin(UUID uuid, ItemStack item) {
        collectionBin.computeIfAbsent(uuid, k -> new ArrayList<>()).add(item);
        saveDataAsync();
    }

    public List<ItemStack> getCollectionItems(UUID uuid) {
        return collectionBin.getOrDefault(uuid, new ArrayList<>());
    }

    public boolean claimItem(Player p, ItemStack guiItem) {
        if (!collectionBin.containsKey(p.getUniqueId())) return false;

        List<ItemStack> bin = collectionBin.get(p.getUniqueId());
        ItemStack found = null;

        for (ItemStack storedItem : bin) {
            if (storedItem.isSimilar(guiItem)) {
                found = storedItem;
                break;
            }
        }

        if (found == null) {
            p.sendMessage(ChatColor.RED + "Item no longer exists.");
            return false;
        }

        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatColor.RED + "Inventory full.");
            return false;
        }

        p.getInventory().addItem(found);
        bin.remove(found);

        if (bin.isEmpty()) collectionBin.remove(p.getUniqueId());

        p.sendMessage(ChatColor.GREEN + "Item claimed!");
        saveDataAsync();
        return true;
    }

    public List<AuctionItem> getActiveAuctions() {
        return activeAuctions; // Already synchronized list
    }

    private int getLimit(Player p) {
        if (p.hasPermission("apex.ah.limit.25")) return 25;
        if (p.hasPermission("apex.ah.limit.20")) return 20;
        if (p.hasPermission("apex.ah.limit.15")) return 15;
        return 10;
    }

    private void startExpiryTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                boolean changed = false;
                // Avoid concurrent modification exception by iterating a copy or using iterator
                Iterator<AuctionItem> it = activeAuctions.iterator();
                while (it.hasNext()) {
                    AuctionItem auction = it.next();
                    if (auction.isExpired()) {
                        it.remove();
                        addToCollectionBin(auction.getSeller(), auction.getItem());
                        changed = true;
                    }
                }
                if (changed) saveDataAsync();
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    // --- Storage ---

    private void loadData() {
        file = new File(plugin.getDataFolder(), "auctions.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (Exception ignored) {}
        }

        config = YamlConfiguration.loadConfiguration(file);
        activeAuctions.clear();

        ConfigurationSection auctionsSec = config.getConfigurationSection("auctions");
        if (auctionsSec != null) {
            for (String key : auctionsSec.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    UUID seller = UUID.fromString(auctionsSec.getString(key + ".seller"));
                    String name = auctionsSec.getString(key + ".name");
                    double price = auctionsSec.getDouble(key + ".price");
                    long expiry = auctionsSec.getLong(key + ".expiry");
                    ItemStack item = auctionsSec.getItemStack(key + ".item");
                    activeAuctions.add(new AuctionItem(id, seller, name, item, price, expiry));
                } catch (Exception e) {
                    plugin.getLogger().warning("Skipped invalid auction: " + key);
                }
            }
        }

        collectionBin.clear();
        ConfigurationSection binSec = config.getConfigurationSection("bin");
        if (binSec != null) {
            for (String key : binSec.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    List<ItemStack> items = (List<ItemStack>) binSec.getList(key);
                    collectionBin.put(uuid, new ArrayList<>(items));
                } catch (Exception e) {
                    plugin.getLogger().warning("Skipped invalid bin: " + key);
                }
            }
        }
    }

    public void saveDataAsync() {
        // Run I/O off the main thread to prevent lag spikes
        new BukkitRunnable() {
            @Override
            public void run() {
                saveDataSync();
            }
        }.runTaskAsynchronously(plugin);
    }

    private synchronized void saveDataSync() {
        config.set("auctions", null);

        // Synchronized block to safely iterate
        synchronized (activeAuctions) {
            for (AuctionItem auction : activeAuctions) {
                String path = "auctions." + auction.getId().toString();
                config.set(path + ".seller", auction.getSeller().toString());
                config.set(path + ".name", auction.getSellerName());
                config.set(path + ".price", auction.getPrice());
                config.set(path + ".expiry", auction.getExpiresAt());
                config.set(path + ".item", auction.getItem());
            }
        }

        config.set("bin", null);
        for (Map.Entry<UUID, List<ItemStack>> entry : collectionBin.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                config.set("bin." + entry.getKey().toString(), entry.getValue());
            }
        }

        try { config.save(file); } catch (Exception e) { e.printStackTrace(); }
    }
}
