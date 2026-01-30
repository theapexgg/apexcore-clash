# ApexCore - API Quick Reference

Fast lookup guide for common ApexCore API usage patterns.

---

## Manager API Summary

### Economy & Finance

**EconomyManager**
```java
ApexCore plugin = ApexCore.getInstance();
EconomyManager eco = plugin.getEconomyManager();

// Operations
eco.deposit(player, 1000);                    // Add money
eco.withdraw(player, 500);                    // Remove money
eco.getBalance(player.getUniqueId());         // Query balance
eco.hasEnough(player, amount);                // Check amount
eco.transfer(from, to, amount);               // Player-to-player transfer

// Vault direct access
Economy vault = plugin.getEconomy();
vault.depositPlayer(world, player.getName(), amount);
```

**BountyManager**
```java
BountyManager bounty = plugin.getBountyManager();

// Place bounty (taxes 10%)
bounty.addBounty(setter, target, 5000);      // Setter loses 5000, target gets 4500

// Server bounty (no tax)
bounty.addServerBounty(target, 1000, false); // Silent
bounty.addServerBounty(target, 1000, true);  // Broadcast

// Claim bounty
bounty.claimBounty(killer, victim);           // Killer receives amount

// Query
double amount = bounty.getBounty(player.getUniqueId());
Map<UUID, Double> top = bounty.getTopBounties(); // Top 27
```

### Player Data & Inventory

**PlayerDataManager**
```java
PlayerDataManager pdm = plugin.getPlayerDataManager();

// Get/Create player data
UUID uuid = player.getUniqueId();
PlayerData data = pdm.getData(uuid);

// Modify data
data.setBalance(5000);
data.setLastLocation(location);
data.addBountyClaimedCount();
data.addBountyEarned(amount);
data.setOwnedTags(tagsList);

// Persistence
pdm.saveInventoryToData(player);   // Snapshot inventory
pdm.saveData(uuid, data);          // Save single player
pdm.saveAll();                     // Save all players

// Backups
pdm.createBackup(player);          // Async backup
pdm.restoreFromBackup(player, slot); // Restore from slot
pdm.cleanOldBackups();             // Keep only last 5

// Cached locations
ApexCore.getInstance().getCachedLastLocs(); // Map<UUID, Location>
ApexCore.getInstance().cacheLastLoc(uuid, loc);
```

**InventoryManager**
```java
InventoryManager inv = plugin.getInventoryManager();

// Save/restore
inv.saveInventory(player);         // Store in memory
inv.restoreInventory(player);      // Restore from memory
inv.clearInventory(player);
```

### Clans & Teams

**ClanManager**
```java
ClanManager clans = plugin.getClanManager();

// Create/manage clans
Clan clan = clans.createClan("MyClans", founder);
clans.addMember(clan, member);
clans.removeMember(clan, member);
clans.deleteClan(clan);

// Points/leveling
clans.addPoints(clan, 25);         // Add competitive points
clans.addCompetitivePoints(clan, 1, true); // Add + broadcast
clan.levelUp();

// Queries
Clan playerClan = clans.getClanByPlayer(player);
List<Clan> allClans = clans.getClans();
int memberCount = clan.getMembers().size();

// Persistence
clans.saveClan(clan);
clans.saveAll();
clans.loadAll();
```

### PvP & Combat

**CombatManager**
```java
CombatManager cm = plugin.getCombatManager();

// Combat tagging
cm.tagPlayer(attacker, victim, 15); // Tag for 15 seconds

// Queries
if (cm.isTagged(player)) {
    // Player in combat, can't log out/teleport
}

long tagDuration = cm.getTagDuration(player); // Remaining seconds

// Cleanup
cm.shutdown();
```

**DuelManager**
```java
DuelManager dm = plugin.getDuelManager();

// Check status
if (dm.isInDuel(player)) {
    player.sendMessage("Already in duel!");
    return;
}

// Get active duel
Duel duel = dm.getDuel(player);
if (duel != null) {
    duel.getChallenger();
    duel.getDefender();
    duel.getWinner();
}

// End duel
dm.endDuel(player, winner, loser);
dm.cancelDuel(player);
```

**CooldownManager**
```java
CooldownManager cd = plugin.getCooldownManager();

// Set cooldown
cd.applyCooldown(player, "ability_name", 30); // 30 seconds

// Check cooldown
if (cd.isOnCooldown(player, "ability_name")) {
    long remaining = cd.getRemainingCooldown(player, "ability_name");
    player.sendMessage("Wait " + remaining + " seconds");
    return;
}

// Clear cooldown
cd.removeCooldown(player, "ability_name");
```

### Events & Tournaments

**EventManager**
```java
EventManager em = plugin.getEventManager();

// Register event
em.registerEvent(new KothEventThisPlugin());
em.registerEvent(new MyCustomEvent(plugin));

// Control events
em.startEvent("KoTH");
em.stopEvent("KoTH");
em.cancelAll();

// Queries
List<String> eventNames = em.getEventNames();
boolean isRunning = em.isEventRunning("KoTH");
```

**TournamentManager**
```java
TournamentManager tm = plugin.getTournamentManager();

// Check status
if (tm.isActive()) {
    player.sendMessage("Tournament running!");
}

// Get brackets
List<String> brackets = tm.getBrackets();

// Advance rounds
tm.advanceRound();
tm.eliminatePlayer(player);

// End tournament
tm.endTournament();
```

**KothManager**
```java
KothManager koth = plugin.getKothManager();

// Check active
if (koth.isActive()) {
    Player leader = koth.getCurrentLeader();
    long secondsLeft = koth.getTimeRemaining();
}

// Manual control
koth.start();
koth.stop();
koth.reset();
```

### Fishing & Mini-Games

**FishingManager**
```java
FishingManager fish = plugin.getFishingManager();

// Get contest
FishingContest contest = fish.getFishingContest();
if (contest.isActive()) {
    Player winner = contest.getWinnerIfOver();
    int playerCaught = contest.getFishCount(player);
}

// Direct access
fish.resetStreak(player);
fish.getFishStreak(player);
fish.captchaImmune.add(player.getUniqueId());
```

**ChatGameManager**
```java
ChatGameManager cg = plugin.getChatGameManager();

// Check active game
if (cg.isGameActive()) {
    // Game running, intercept chat
    String answer = cg.getCurrentAnswer();
    double reward = cg.getCurrentReward();
}

// Manual control
cg.startRandomGame();
cg.stopGame("timeout");
cg.shutdown();
```

### Shops & Trading

**ShopManager**
```java
ShopManager shop = plugin.getShopManager();

// Buy/sell items
shop.buyItem(player, itemId, quantity);
shop.sellItem(player, itemId, quantity);

// Query prices
double buyPrice = shop.getBuyPrice(itemId);
double sellPrice = shop.getSellPrice(itemId);
```

**AuctionManager**
```java
AuctionManager ah = plugin.getAuctionManager();

// Create listing
ah.createListing(seller, item, price, durationMinutes);

// Buy
ah.purchaseListing(buyer, listingId);

// Query
List<AuctionListing> listings = ah.getActiveListings();
```

**TradeManager**
```java
TradeManager trade = plugin.getTradeManager();

// Initiate trade
trade.initiateTrade(player1, player2);

// Accept items
trade.addItem(player, itemStack);
trade.removeItem(player, itemStack);

// Confirm/cancel
trade.confirmTrade(player);
trade.cancelTrade(player);

// Check status
if (trade.isTrading(player)) {
    Player other = trade.getTradePartner(player);
}
```

### Merchants & Shops (NPCs)

**HeadMerchantManager**
```java
HeadMerchantManager hm = plugin.getHeadMerchantManager();

// Manage merchant
hm.setMerchantLocation(location);
hm.spawnMerchant(location);
hm.despawnMerchant();

// Sell to merchant
hm.sellHeads(player); // Finds player heads in inventory

// Save/load
hm.saveMerchant();
hm.loadMerchant();
```

**StarMerchantManager**
```java
StarMerchantManager sm = plugin.getStarMerchantManager();

// Similar to HeadMerchantManager
// Manages special merchant NPC
sm.setMerchantLocation(location);
sm.spawnMerchant(location);
```

### Enchants & Items

**EnchantManager**
```java
EnchantManager em = plugin.getEnchantManager();

// Apply enchant
em.applyEnchant(player, itemStack, enchantId);

// Get enchant level
int level = em.getEnchantLevel(itemStack, "sharpness");

// Check if enchanted
if (em.isEnchanted(itemStack, "sharpness")) {
    // Item has custom enchant
}

// List player's enchants
List<Enchant> owned = em.getOwnedEnchants(player);
```

**ItemManager**
```java
ItemManager im = plugin.getItemManager();

// Create special items
ItemStack head = im.createHead("PlayerName");
ItemStack pass = im.createApexPass();
ItemStack banknote = im.createBankNote(5000);
ItemStack xpBottle = im.createXPBottle(50);

// Get constant items
ItemStack supply = im.getSupplySignal();
ItemStack combatWeb = im.getCombatWeb(1);
ItemStack flare = im.getKothFlare();
ItemStack token = im.getRenameToken();
```

### Chat & Social

**ChatFilterManager**
```java
ChatFilterManager cf = plugin.getChatFilterManager();

// Process message
ChatFilterManager.FilterResult result = 
    cf.process(player, message);

if (result.isBlocked()) {
    player.sendMessage(ChatColor.RED + result.getReason());
} else {
    broadcastMessage(result.getFilteredMessage());
}

// Admin controls
cf.setSlowChat(5);          // Slow to 5 seconds
cf.setSlowChat(0);          // Disable slow mode
cf.setChatLocked(true);     // Lock chat
cf.isChatLocked();

// Reload
cf.reload();
```

**ChatTagManager**
```java
ChatTagManager ct = plugin.getChatTagManager();

// Get player's tags
List<String> ownedTags = ct.getOwnedTags(player);
String activeTag = ct.getActiveTag(player.getUniqueId());

// Set active tag
ct.setActiveTag(player, "apex");

// Grant tag
ct.grantTag(player, "apex");

// Get tag data
ChatTag tag = ct.getTag("apex");
String displayName = tag.getDisplayName();
```

### Utilities

**CrateManager**
```java
CrateManager crate = plugin.getCrateManager();

// Open crate
crate.openCrate(player, crateKey);

// Get rewards
List<ItemStack> possibleRewards = crate.getRewards("common");

// Save/load
crate.saveAll();
```

**ParkourManager**
```java
ParkourManager parkour = plugin.getParkourManager();

// Check in parkour
if (parkour.isInParkour(player)) {
    // Handle parkour mechanics
}

// Get time
long startTime = parkour.getStartTime(player);

// Finish
parkour.finishParkour(player);
```

**GrindingMobManager**
```java
GrindingMobManager gmm = plugin.getGrindingMobManager();

// Start grinder
Location min = new Location(world, -1031, 50, -1031);
Location max = new Location(world, -967, 51, -969);
gmm.startGrinding(min, max);

// Stop safely
gmm.stopGrinding();

// Check active
if (gmm.isActive()) {
    int mobCount = gmm.getActiveMobCount();
}
```

### Leaderboards & Stats

**LeaderboardManager**
```java
LeaderboardManager lb = plugin.getLeaderboardManager();

// Get leaderboards
List<String> topBalances = lb.getTopBalance(10);
List<String> topKills = lb.getTopKills(10);
List<String> topPlaytime = lb.getTopPlaytime(10);

// Update (automatic, but can force)
lb.refreshLeaderboards();
```

**BalanceTopManager**
```java
BalanceTopManager btop = plugin.getBalanceTopManager();

// Get top players
List<String> top = btop.getTop(10);

// Update
btop.recalculate();
```

---

## Common Code Patterns

### Safe Async Player Operations

```java
// Async task that needs player
UUID playerUUID = player.getUniqueId();
String playerName = player.getName();

Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
    // Heavy I/O here
    String data = loadFromDatabase(playerName);
    
    // Back to sync for Bukkit operations
    Bukkit.getScheduler().runTask(plugin, () -> {
        Player p = Bukkit.getPlayer(playerUUID);
        if (p != null && p.isOnline()) {
            p.sendMessage(data);  // Now safe
        }
    });
});
```

### Broadcast Message

```java
String msg = ChatColor.GOLD + "Server Message";
Bukkit.broadcastMessage(msg);

// Color-coded
Bukkit.broadcastMessage(
    ChatColor.translateAlternateColorCodes('&', 
    "&6Gold &cRed &aGreen")
);
```

### Check Permission

```java
if (!player.hasPermission("apex.admin")) {
    player.sendMessage(ChatColor.RED + "No permission!");
    return true;  // Prevent "Unknown command" message
}
```

### Get Player Safely

```java
UUID uuid = UUID.fromString(uuidString);
Player p = Bukkit.getPlayer(uuid);

if (p == null || !p.isOnline()) {
    sender.sendMessage("Player not online");
    return true;
}

// Safe to use p
p.sendMessage("Hello!");
```

### Schedule Recurring Task

```java
// Every 20 ticks (1 second)
BukkitTask task = new BukkitRunnable() {
    @Override
    public void run() {
        // Execute repeatedly
        doSomething();
    }
}.runTaskTimer(plugin, 0L, 20L);

// Later: cancel task
task.cancel();
```

---

## Error Handling Examples

### Try-Catch with Logging

```java
try {
    // Risky operation
    savePlayerData(player);
} catch (IOException e) {
    plugin.getLogger().severe(
        "Failed to save player " + player.getName() + ": " + e.getMessage()
    );
    player.sendMessage(ChatColor.RED + "Data save failed!");
}
```

### Null Checks

```java
// Safe null checks
PlayerData data = pdm.getData(uuid);
if (data == null) {
    player.sendMessage("Data not found!");
    return true;
}

// Chained null safety
if (player.getInventory() != null && 
    player.getInventory().getItemInHand() != null &&
    player.getInventory().getItemInHand().hasItemMeta()) {
    // Safe to use itemMeta
}
```

### Conditional Execution

```java
// Only run if plugin enabled
if (!plugin.isEnabled()) {
    return;
}

// Only run if manager exists
if (plugin.getClanManager() == null) {
    plugin.getLogger().warning("ClanManager not initialized!");
    return;
}

// Only run if player online
if (!player.isOnline()) {
    return;
}
```

---

## Dependency Injection

All managers depend on `ApexCore` instance:

```java
public class MyManager {
    private final ApexCore plugin;
    
    public MyManager(ApexCore plugin) {
        this.plugin = plugin;
        // Can now use: plugin.getEconomyManager(), etc.
    }
}
```

This enables:
- Unit testing with mock plugin
- Loose coupling between managers
- Centralized lifecycle management

---

## Performance Tips

1. **Cache frequently accessed data**
   ```java
   private Map<UUID, CachedData> cache = new ConcurrentHashMap<>();
   ```

2. **Avoid O(n) operations in loops**
   ```java
   // Bad: O(n²)
   for (Player p1 : players) {
       for (Player p2 : players) {
           // ...
       }
   }
   ```

3. **Use async for I/O**
   ```java
   Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
       // File/DB operations here
   });
   ```

4. **Reduce task frequency**
   ```java
   // Not every tick
   .runTaskTimer(plugin, 0, 1)
   
   // But every 10 ticks (0.5s)
   .runTaskTimer(plugin, 0, 10)
   ```

---

**Last Updated:** January 29, 2026
