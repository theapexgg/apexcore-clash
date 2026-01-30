# ApexCore 🎯

**A comprehensive, feature-rich Bukkit/Spigot plugin** for managing competitive Minecraft servers. ApexCore provides economy management, PvP mechanics, tournaments, events, clans, and extensive gameplay features built for **Minecraft 1.8.8**.

---

## 📋 Table of Contents

1. [Overview](#overview)
2. [Features](#features)
3. [Quick Start](#quick-start)
4. [Architecture](#architecture)
5. [Core Managers](#core-managers)
6. [Configuration](#configuration)
7. [Developers Guide](#developers-guide)
8. [Commands Reference](#commands-reference)
9. [Troubleshooting](#troubleshooting)

---

## Overview

ApexCore is a modular plugin that unifies server-wide functionality into a single, well-organized codebase. It manages everything from player spawns and economy to complex events like King of the Hill (KoTH), Duels, Tournaments, and special boss encounters.

**Current Version:** 1.0-SNAPSHOT  
**Target Version:** Minecraft 1.8.8 (Spigot/Bukkit)  
**Language:** Java 8+  
**Build Tool:** Maven

---

## Features

### 🎮 Core Gameplay
- **Economy System** - Vault-based currency management with player walances
- **Kits** - Configurable loadout system for players
- **Shops & Merchants** - In-game trading with NPCs (Head Merchant, Star Merchant, etc.)
- **Auction House** - Player-to-player trading system
- **Inventory Management** - Backup, save, and restore player inventories
- **Vaults** - Private chest storage with Vault integration

### ⚔️ PvP & Combat
- **Combat Tag** - Prevent logout during combat
- **Duels** - 1v1 and team duel system with customizable rules
- **Combat Web** - Special item preventing knockback during fights
- **Enchant Manager** - Custom enchant system with visual effects
- **Bounty System** - Place bounties on players, claim rewards

### 🏆 Events & Tournaments
- **King of the Hill (KoTH)** - Territory control events
- **Death to Boss (DTB)** - Boss spawn events (Gorlock system)
- **Tournaments** - Competitive tournament bracket system
- **Fishing Contest** - Community fishing competitions with rewards
- **Chat Games** - Trivia, math, unscramble mini-games with prizes

### 👥 Social & Community
- **Clans** - Guild/team system with competitive points
- **Leaderboards** - Real-time ranking system for stats
- **Chat Tags** - Customizable player identification
- **Chat Filter** - Spam/toxicity prevention with auto-mute
- **Daily/Retention Rewards** - Engagement tracking and rewards

### 🎮 Special Features
- **Parkour** - Custom parkour track system
- **Crates** - Loot crate system with random rewards
- **Lottery** - Server-wide drawing system
- **Grinding Mobs** - Silvermite mob spawner for economy
- **Supply Signals** - Emergency supply drops
- **Quests** - Daily/repeatable quest system
- **Apex Pass** - Battle pass system with unlockables

---

## Quick Start

### Installation

1. **Download & Build**
   ```bash
   git clone <your-repo>
   cd ApexCore
   mvn clean package
   ```

2. **Deploy Plugin**
   - Copy `target/ApexCore-1.0-SNAPSHOT.jar` to your server's `plugins/` folder
   - Restart server: `./start.sh` or equivalent

3. **Verify Load**
   ```
   [INFO] [ApexCore] THE APEX CORE - ENABLED
   [INFO] [ApexCore] Season 1 - Winter Update
   [INFO] [ApexCore] DTB Boss Events - READY
   ```

### Initial Setup

ApexCore auto-generates configuration files on first run:

```
plugins/ApexCore/
├── config.yml              # Main configuration
├── tags.yml                # Chat tags
├── warps.yml               # Warp locations
├── bounties.json           # Bounty data
├── lastlocs.yml            # Last login locations
└── (auto-generated dirs)   # Player data, backups, etc.
```

### Minimal Config (config.yml)

```yaml
# Economy
economy:
  initial-balance: 1000

# Events
events:
  koth:
    duration: 300  # 5 minutes
  lottery:
    enabled: true

# Gorlock (Boss)
gorlock:
  spawn:
    world: world
    x: -1772
    y: 37
    z: 377
  times:  # Scheduled spawns (24-hour format)
    - "12:00"
    - "18:00"
    - "23:59"

# Grinding Mobs (Silvermite)
grindingmobs:
  enabled: true
  world: world_the_end
```

---

## Architecture

### Package Structure

```
gg.theapex.core/
├── ApexCore.java                  # Main plugin class
│
├── commands/                       # Command executors
│   ├── TradeCommand
│   ├── DuelCommand
│   ├── ShopCommand
│   └── ... (40+ commands)
│
├── managers/                       # Business logic (50+ managers)
│   ├── PlayerDataManager           # Player data persistence
│   ├── EconomyManager              # Currency operations
│   ├── ClanManager                 # Guild system
│   ├── CombatManager               # PvP mechanics
│   ├── EventManager                # Event coordination
│   ├── DuelManager                 # 1v1 dueling
│   ├── TournamentManager           # Tournament brackets
│   ├── GrindingMobManager          # Silvermite spawner
│   ├── ChatGameManager             # Mini-games
│   ├── KothManager                 # King of the Hill
│   ├── AuctionManager              # Trading system
│   ├── ChatFilterManager           # Chat moderation
│   └── ... (40+ additional managers)
│
├── listeners/                      # Event handlers
│   ├── JoinListener
│   ├── ChatListener
│   ├── DuelListener
│   ├── FishingListener
│   ├── CombatMechanicsListener
│   └── ... (25+ listeners)
│
├── events/                         # Custom events
│   ├── KothEvent
│   ├── DTBEvent
│   └── ...
│
├── gui/                            # Inventory GUI displays
│   ├── WarpGUI
│   ├── LeaderboardGUI
│   ├── RetentionGUI
│   └── ...
│
├── classes/                        # Data models
│   ├── Clan
│   ├── PlayerData
│   ├── BossEntity
│   ├── ChatTag
│   └── ...
│
├── data/                           # Serialization
│   └── (Data classes for persistence)
│
├── hooks/                          # Third-party integrations
│   └── PlaceholderAPI expansion
│
└── menus/                          # Custom menu systems
    └── (GUI interaction handlers)
```

### Manager Lifecycle

**Initialization Order** (in `onEnable()`):

1. **Dependency Check** - Vault, PlaceholderAPI
2. **Manager Instantiation** - 50+ managers initialized in parallel-safe order
3. **Config Loading** - YAML files parsed
4. **Data Loading** - Player data hydrated
5. **Task Scheduling** - Recurring tasks started
6. **Listener Registration** - 25+ event listeners registered
7. **Command Registration** - 40+ commands registered

**Shutdown Order** (in `onDisable()`):

1. Cancel all tasks
2. Save clan data
3. Stop active mechanics (trades, duels, events)
4. Persist player data
5. Cleanup resources

---

## Core Managers

### Economy System

**EconomyManager** - Handles all currency operations

```java
// Access
ApexCore plugin = ApexCore.getInstance();
EconomyManager economy = plugin.getEconomyManager();

// Operations
economy.deposit(player, 1000);        // Add currency
economy.withdraw(player, 500);        // Remove currency
economy.getBalance(player.getUniqueId()); // Query balance

// Vault Integration
Economy vault = plugin.getEconomy();  // Direct Vault access
```

### Player Data

**PlayerDataManager** - Persistent player data storage

```java
PlayerDataManager pdm = plugin.getPlayerDataManager();

// Get/Create player data
PlayerData data = pdm.getData(uuid);
data.setBalance(5000);
data.setLastLocation(loc);

// Inventory management
pdm.saveInventoryToData(player);
pdm.createBackup(player);            // Async backup
pdm.restoreFromBackup(player, slot);

// Batch save
pdm.saveAll();
```

### PvP & Duels

**DuelManager** - Manage 1v1/team duels

```java
DuelManager dm = plugin.getDuelManager();

// Check if in duel
if (dm.isInDuel(player)) {
    player.sendMessage("Already in a duel!");
}

// Get active duel
Duel duel = dm.getDuel(player);
if (duel != null) {
    duel.end(winner);
}
```

**CombatManager** - Global combat tracking

```java
CombatManager cm = plugin.getCombatManager();

// Tag player in combat (prevent logout)
cm.tagPlayer(attacker, victim, 15);  // 15 second tag

// Check combat status
if (cm.isTagged(player)) {
    // Can't log out, teleport, etc.
}
```

### Events & Tournament

**EventManager** - Coordinates server events

```java
EventManager em = plugin.getEventManager();

// Register custom event
em.registerEvent(new MyCustomEvent(plugin));

// Control event lifecycle
em.startEvent(eventId);
em.stopEvent(eventId);
em.cancelAll();
```

**TournamentManager** - Tournament brackets

```java
TournamentManager tm = plugin.getTournamentManager();

// Check active tournament
if (tm.isActive()) {
    tm.advanceRound();
}

// Get standings
List<String> brackets = tm.getBrackets();
```

### Clans

**ClanManager** - Guild/clan system

```java
ClanManager cm = plugin.getClanManager();

// Clan operations
Clan clan = cm.createClan("MyClans", founder);
cm.addMember(clan, member);
cm.addPoints(clan, 25);

// Persistence
cm.saveClan(clan);
cm.saveAll();
```

### Chat Filtering

**ChatFilterManager** - Anti-spam, toxicity, advertising

```java
ChatFilterManager cf = plugin.getChatFilterManager();

// Process message
ChatFilterManager.FilterResult result = 
    cf.processPlayer(player, message);

if (result.isBlocked()) {
    player.sendMessage(result.getReason());
} else {
    sendMessageToChat(result.getFilteredMessage());
}
```

### Merchants & Items

**ItemManager** - Reusable item creation

```java
ItemManager im = plugin.getItemManager();

// Create special items
ItemStack head = im.createHead("Notch");
ItemStack pass = im.createApexPass();
ItemStack nametag = im.createRankNametag("apex");

// Custom items
ItemStack supply = im.getSupplySignal();
ItemStack combatWeb = im.getCombatWeb(1);
```

### Mob Grinder

**GrindingMobManager** - Silvermite spawner system

```java
GrindingMobManager gm = plugin.getGrindingMobManager();

// Control spawning
Location min = new Location(world, -1031, 50, -1031);
Location max = new Location(world, -967, 51, -969);
gm.startGrinding(min, max);  // Async spawning

// Stop safely
gm.stopGrinding();
```

---

## Configuration

### config.yml Structure

```yaml
# Economy
economy:
  initial-balance: 1000.0

# Spawn locations
spawn:
  world: world
  x: 0
  y: 64
  z: 0

# Event settings
events:
  koth:
    enabled: true
    duration: 300
    rewards:
      winner: 5000
      
  lottery:
    enabled: true
    draw-interval-minutes: 60
    
  dtb:
    enabled: true

# Boss (Gorlock)
gorlock:
  spawn:
    world: world
    x: -1772
    y: 37
    z: 377
  times:
    - "12:00"
    - "18:00"

# Chat filter
filter:
  blacklist:
    - offensive_word1
    - offensive_word2
  whitelist-domains:
    - youtube.com
    - imgur.com
  message-cooldown-ms: 300
  spam-threshold: 6
  mute-default-minutes: 1
  chat-locked: false

# Clans
clans:
  max-members: 50
  level-cap: 100
  point-multiplier: 1.0
```

---

## Developers Guide

### Building the Project

**Requirements:**
- Java 8+
- Maven 3.6+
- Spigot/Bukkit 1.8.8 (in your local Maven repo or via BuildTools)

**Build:**
```bash
mvn clean package
```

**Output:** `target/ApexCore-1.0-SNAPSHOT.jar`

**JAR includes:** All dependencies (PacketEvents, etc.) are shaded by Maven shade plugin.

### Adding a New Manager

1. **Create manager class** in `src/main/java/gg/theapex/core/managers/`:

```java
package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;

public class MyNewManager {
    private final ApexCore plugin;
    
    public MyNewManager(ApexCore plugin) {
        this.plugin = plugin;
        load();
    }
    
    private void load() {
        // Initialize state
    }
    
    public void doSomething(Player player) {
        // Business logic
    }
    
    public void shutdown() {
        // Cleanup
    }
}
```

2. **Register in ApexCore.java**:

```java
// In field declarations
private MyNewManager myNewManager;

// In initializeManagers()
this.myNewManager = new MyNewManager(this);

// Add getter
public MyNewManager getMyNewManager() {
    return myNewManager;
}

// In onDisable()
if (myNewManager != null) {
    myNewManager.shutdown();
}
```

3. **Access from anywhere:**

```java
ApexCore plugin = ApexCore.getInstance();
plugin.getMyNewManager().doSomething(player);
```

### Adding a New Command

1. **Create command class** in `src/main/java/gg/theapex/core/commands/`:

```java
package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MyCommand implements CommandExecutor {
    private final ApexCore plugin;
    
    public MyCommand(ApexCore plugin) {
        this.plugin = plugin;
    }
    
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, 
                            String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Players only!");
            return true;
        }
        
        Player player = (Player) sender;
        
        if (args.length == 0) {
            player.sendMessage("/mycommand <arg>");
            return true;
        }
        
        // Command logic
        return true;
    }
}
```

2. **Register in ApexCore.registerCommands()**:

```java
cmd("mycommand", new MyCommand(this));
```

3. **Add to plugin.yml:**

```yaml
commands:
  mycommand:
    description: "My command description"
    usage: "/mycommand <arg>"
    aliases:
      - mycmd
```

### Adding a New Event Listener

1. **Create listener** in `src/main/java/gg/theapex/core/listeners/`:

```java
package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public class MyListener implements Listener {
    private final ApexCore plugin;
    
    public MyListener(ApexCore plugin) {
        this.plugin = plugin;
    }
    
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Handle event
    }
}
```

2. **Register in registerListeners()**:

```java
registerEvents(new MyListener(this));
```

### Best Practices

✅ **DO:**
- Use `ApexCore.getInstance()` for cross-manager access
- Implement `Listener` for event handlers
- Use `ConcurrentHashMap` for multi-threaded data
- Persist critical data in `onDisable()`
- Use async tasks for I/O operations
- Log important events with `plugin.getLogger()`

❌ **DON'T:**
- Hold direct references to `Player` objects (use UUID instead)
- Block the main thread with I/O
- Create infinite loops in sync tasks
- Assume plugins are always loaded
- Ignore exceptions silently

### Testing

```bash
# Run tests (if configured)
mvn test

# Test locally with Spigot server
# 1. Build plugin: mvn clean package
# 2. Copy JAR to test server plugins/
# 3. Start server and check console output
```

---

## Commands Reference

| Command | Usage | Permission | Description |
|---------|-------|-----------|-------------|
| `/spawn` | `/spawn` | - | Teleport to spawn |
| `/setspawn` | `/setspawn` | `apex.admin` | Set spawn location |
| `/warp` | `/warp [name]` | - | List/go to warp |
| `/setwarp` | `/setwarp <name>` | `apex.admin` | Create warp |
| `/shop` | `/shop` | - | Open shop GUI |
| `/ah` | `/ah` | - | Open auction house |
| `/duel` | `/duel <player>` | - | Challenge to duel |
| `/clan` | `/clan [create\|join]` | - | Clan management |
| `/koth` | `/koth` | `apex.admin` | Start KoTH event |
| `/tournament` | `/tournament start` | `apex.admin` | Start tournament |
| `/quest` | `/quest` | - | View quests |
| `/stats` | `/stats [player]` | - | View player stats |
| `/balancetop` | `/balancetop` | - | Top richest players |
| `/lottery` | `/lottery` | - | View lottery |
| `/help` | `/help` | - | Command guide |

**Full list:** See `src/main/java/gg/theapex/core/commands/` directory (40+ commands)

---

## Troubleshooting

### Plugin Won't Start

**Error:** `Vault not found!`
- **Solution:** Install Vault plugin before ApexCore
- **Check:** `/plugins` should show Vault

**Error:** `No Economy provider!`
- **Solution:** Vault is installed but no economy plugin found
- **Install:** EssentialsX, PermissionsEx, or another economy provider
- **Check:** `/vault-info` should show a provider

### Players Losing Inventory

**Issue:** Inventory disappears after disconnect
- **Check:** `PlayerDataManager` is saving in `onDisable()`
- **Solution:** Ensure `config.yml` has proper `data-folder` path
- **Debug:** Check logs for "Saved X players" message

### Events Not Triggering

**Issue:** KoTH/DTB not starting
- **Check:** Config has `events.koth.enabled: true`
- **Check:** Spawn location is valid and loaded
- **Solution:** Verify world name in config matches actual world

### Chat Filter Too Aggressive

**Issue:** Legitimate messages blocked
- **Adjust:** `filter.message-cooldown-ms` (increase to >300ms)
- **Adjust:** `filter.spam-threshold` (increase from default 6)
- **Whitelist:** Add domains to `filter.whitelist-domains`

### Database/File Corruption

**Issue:** Data won't load
- **Backup:** Copy `plugins/ApexCore/` before attempting fix
- **Clear:** Delete problematic JSON/YML files (will regenerate)
- **Restore:** Use PlayerData backups in `data/backups/`

### High CPU Usage

**Issue:** Server lagging
- **Check:** `grindingmobs` spawn rate and count
- **Check:** Event frequency in `config.yml`
- **Solution:** Reduce `MAXMOBS` in `GrindingMobManager` (default: 40)
- **Solution:** Increase event intervals in config

---

## Support & Contribution

**Issues:** Found a bug? [Open an issue on GitHub]

**Contributing:**
1. Fork repository
2. Create feature branch: `git checkout -b feature/my-feature`
3. Commit changes: `git commit -m 'Add my feature'`
4. Push to branch: `git push origin feature/my-feature`
5. Submit pull request

---

## License

ApexCore is proprietary software. All rights reserved.

---

**Questions?** Check the [FAQ](#) or open a GitHub discussion.

**Last Updated:** January 29, 2026  
**Maintained by:** The Apex Team
