# ApexCore - Developer Setup & Architecture Deep Dive

A detailed technical reference for developers working on or extending ApexCore.

---

## Development Environment Setup

### Prerequisites

- **Java Development Kit (JDK) 8+**
  ```bash
  # Verify installation
  java -version
  javac -version
  ```

- **Apache Maven 3.6+**
  ```bash
  # Verify installation
  mvn --version
  ```

- **Git** (for cloning repository)
  ```bash
  git --version
  ```

- **IDE Recommendations:**
  - IntelliJ IDEA (Community or Ultimate)
  - Eclipse IDE
  - VS Code + Extension Pack for Java

### Environment Variables

```bash
# Set JAVA_HOME (macOS example)
export JAVA_HOME=$(/usr/libexec/java_home -v 1.8)

# Windows
setx JAVA_HOME "C:\Program Files\Java\jdk1.8.0_291"
```

---

## Project Structure Deep Dive

### Core Package Breakdown

#### `gg.theapex.core` - Main Plugin Class

**ApexCore.java** - Entry point and dependency injection container

```java
public class ApexCore extends JavaPlugin {
    
    // Single instance pattern
    private static ApexCore instance;
    
    // Manager aggregation (50+ managers)
    private PlayerDataManager playerDataManager;
    private EconomyManager economyManager;
    // ... etc
    
    @Override
    public void onEnable() {
        // 1. Dependency checks
        // 2. Manager initialization
        // 3. Config loading
        // 4. Task scheduling
        // 5. Listener/command registration
    }
    
    @Override
    public void onDisable() {
        // Graceful shutdown with data persistence
    }
}
```

**Key Responsibilities:**
- Lifecycle management (enable/disable)
- Dependency injection
- Singleton accessor (`getInstance()`)
- Configuration loading/saving
- Task scheduling

#### `gg.theapex.core.managers` - Business Logic (50+ classes)

**Manager Interface Pattern** (implicit):

```
Manager {
    + load()           // Initialize from config/data
    + save()           // Persist to storage
    + shutdown()       // Cleanup resources
    + get/set methods  // State accessors
}
```

**Key Managers:**

| Manager | Purpose | Dependencies |
|---------|---------|--------------|
| `PlayerDataManager` | Player data persistence | File I/O, GSON |
| `EconomyManager` | Currency operations | Vault API |
| `ClanManager` | Guild system | PlayerDataManager |
| `CombatManager` | PvP mechanics | PlayerDataManager |
| `EventManager` | Event coordination | All gameplay managers |
| `DuelManager` | 1v1/team duels | CombatManager |
| `TournamentManager` | Tournament brackets | DuelManager |
| `ChatFilterManager` | Chat moderation | Pattern matching |
| `GrindingMobManager` | Mob spawning | Bukkit scheduler |
| `KothManager` | King of the Hill | EventManager |

**Initialization Dependencies:**

```
PlayerDataManager (no deps)
    ↓
EconomyManager → (uses PlayerDataManager)
    ↓
ClanManager → (uses PlayerDataManager, EconomyManager)
    ↓
CombatManager → (uses all above)
    ↓
EventManager → (coordinates all)
```

#### `gg.theapex.core.commands` - Command Executors (40+ classes)

**Command Structure:**

```java
public class MyCommand implements CommandExecutor {
    
    @Override
    public boolean onCommand(CommandSender sender, Command cmd,
                            String label, String[] args) {
        // Type checking
        if (!(sender instanceof Player)) return true;
        
        Player player = (Player) sender;
        
        // Permission checking
        if (!player.hasPermission("apex.my.permission")) {
            player.sendMessage("No permission!");
            return true;
        }
        
        // Argument validation
        if (args.length < 1) {
            player.sendMessage("Usage: /mycommand <arg>");
            return true;
        }
        
        // Business logic
        // Return true to prevent "Unknown command" message
        return true;
    }
}
```

**Registration Pattern:**

```java
// In ApexCore.registerCommands()
private void cmd(String name, CommandExecutor executor) {
    PluginCommand cmd = getCommand(name);
    if (cmd != null) {
        cmd.setExecutor(executor);
    }
}

// Called as:
cmd("mycommand", new MyCommand(this));
```

#### `gg.theapex.core.listeners` - Event Handlers (25+ classes)

**Listener Structure:**

```java
public class MyListener implements Listener {
    private final ApexCore plugin;
    
    public MyListener(ApexCore plugin) {
        this.plugin = plugin;
    }
    
    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Handle event
    }
    
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        // Critical damage modification
    }
}
```

**Event Priorities (execution order):**
1. LOWEST
2. LOW
3. NORMAL (default)
4. HIGH
5. HIGHEST
6. MONITOR (logging only, don't modify)

#### `gg.theapex.core.data` - Data Models

**Player Data Persistence:**

```java
public class PlayerData {
    private UUID uuid;
    private String name;
    private double balance;
    private Location lastLocation;
    private List<String> ownedTags;
    private double bounty;
    private long lastLogin;
    // ... 20+ fields
    
    // Getters/setters
}
```

**Serialization Format:** JSON (via GSON)

```json
{
  "uuid": "550e8400-e29b-41d4-a716-446655440000",
  "name": "PlayerName",
  "balance": 5000.0,
  "lastLocation": "world:100:64:200",
  "ownedTags": ["default", "player"],
  "bounty": 0.0
}
```

#### `gg.theapex.core.classes` - Custom Classes

**Example: Clan**

```java
public class Clan {
    private UUID id;
    private String name;
    private UUID founder;
    private List<UUID> members;
    private int level;
    private int points;
    private Map<UUID, String> roles; // member -> role
    
    public void addMember(UUID member) { ... }
    public void removeMember(UUID member) { ... }
    public void addPoints(int pts) { ... }
    public void levelUp() { ... }
}
```

---

## Build & Deployment

### Maven POM Structure

**Key Dependencies:**

```xml
<dependency>
    <groupId>org.spigotmc</groupId>
    <artifactId>spigot-api</artifactId>
    <version>1.8.8-R0.1-SNAPSHOT</version>
    <scope>provided</scope>
</dependency>

<dependency>
    <groupId>com.github.MilkBowl</groupId>
    <artifactId>VaultAPI</artifactId>
    <version>1.7</version>
    <scope>provided</scope>
</dependency>

<dependency>
    <groupId>com.github.retrooper</groupId>
    <artifactId>packetevents-spigot</artifactId>
    <version>2.10.1</version>
    <scope>compile</scope>  <!-- Shaded into JAR -->
</dependency>
```

**Scope Meanings:**
- `provided` - Available at compile time, but NOT bundled (server provides)
- `compile` - Bundled into final JAR (shaded plugin)
- `test` - Only for testing, excluded from JAR

### Maven Shade Plugin

Bundles dependencies into single JAR:

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-shade-plugin</artifactId>
    <version>3.4.1</version>
    <executions>
        <execution>
            <phase>package</phase>
            <goals>
                <goal>shade</goal>
            </goals>
            <configuration>
                <relocations>
                    <!-- Rename packages to avoid conflicts -->
                    <relocation>
                        <pattern>com.github.retrooper.packetevents</pattern>
                        <shadedPattern>gg.theapex.core.libs.packetevents</shadedPattern>
                    </relocation>
                </relocations>
            </configuration>
        </execution>
    </executions>
</plugin>
```

### Build Commands

```bash
# Clean build
mvn clean package

# Skip tests
mvn clean package -DskipTests

# Debug output
mvn clean package -X

# Check dependencies
mvn dependency:tree

# Update dependencies
mvn versions:use-latest-versions
```

### Build Output

```
ApexCore/target/
├── ApexCore-1.0-SNAPSHOT.jar          # Final plugin JAR
├── ApexCore-1.0-SNAPSHOT-sources.jar  # Source code
└── classes/                            # Compiled .class files
```

---

## Threading & Async Operations

### Bukkit Task Types

**Synchronous (Main Thread):**
```java
// Immediate
Bukkit.getScheduler().runTask(plugin, () -> {
    // Safe for Bukkit operations
    player.teleport(location);
});

// Delayed (20 ticks = 1 second)
Bukkit.getScheduler().runTaskLater(plugin, () -> {
    // Execute after delay
}, 20L);

// Repeating (every 40 ticks, starting after 0 ticks)
BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
    // Execute repeatedly
}, 0L, 40L);

// Cancel task
task.cancel();
```

**Asynchronous (Background Thread):**
```java
// Background I/O
Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
    // File operations, DB queries
    file.write(data);
    
    // Must sync back to main thread for Bukkit calls
    Bukkit.getScheduler().runTask(plugin, () -> {
        player.teleport(location);  // NOW safe
    });
});
```

**Best Practices:**

```java
// GOOD: I/O async, Bukkit sync
Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
    String data = readFile();  // Fast I/O
    
    Bukkit.getScheduler().runTask(plugin, () -> {
        player.sendMessage(data);  // Safe Bukkit call
    });
});

// BAD: Blocking main thread
Bukkit.getScheduler().runTask(plugin, () -> {
    String data = readFile();  // SLOW - blocks everyone
    player.sendMessage(data);
});

// GOOD: UUID instead of Player
new BukkitRunnable() {
    private final UUID playerUUID = player.getUniqueId();
    
    @Override
    public void run() {
        Player p = Bukkit.getPlayer(playerUUID);
        if (p != null && p.isOnline()) {
            // Safe to use player
        }
    }
}.runTaskLater(plugin, 100L);
```

---

## Data Persistence

### File Formats

**YAML (config.yml, tags.yml):**
```yaml
# Config-driven data
economy:
  initial-balance: 1000
  
chat-tags:
  apex:
    color: "&6"
    displayName: "APEX"
    required-rank: apex
```

**JSON (bounties.json, player data):**
```json
{
  "550e8400-e29b-41d4-a716-446655440000": 5000,
  "660e8400-e29b-41d4-a716-446655440001": 2500
}
```

**Custom (lastlocs.yml):**
```
worldname:100:64:200:0.0:0.0
```

### Serialization with GSON

```java
// Setup
private final Gson gson = new GsonBuilder()
    .setPrettyPrinting()
    .create();

// Write
Type type = new TypeToken<ConcurrentHashMap<UUID, Double>>(){}.getType();
try (Writer writer = new FileWriter(file)) {
    gson.toJson(data, type, writer);
}

// Read
Type type = new TypeToken<ConcurrentHashMap<UUID, Double>>(){}.getType();
try (Reader reader = new FileReader(file)) {
    Map<UUID, Double> data = gson.fromJson(reader, type);
}
```

### Backup Strategy

```java
// Async periodic backup (hourly)
Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
    playerDataManager.createBackup(player);
    playerDataManager.cleanOldBackups();  // Keep only last 5
});
```

---

## Configuration Deep Dive

### plugin.yml (Server Integration)

```yaml
name: ApexCore
version: 1.0-SNAPSHOT
description: Competitive server management
author: TheApexTeam
main: gg.theapex.core.ApexCore

depend:
  - Vault
  
softdepend:
  - PlaceholderAPI
  - WorldGuard
  - WorldEdit

commands:
  spawn:
    description: "Teleport to spawn"
    usage: "/spawn"
    
  duel:
    description: "Challenge a player to duel"
    usage: "/duel <player>"
    aliases:
      - d

permissions:
  apex.admin:
    default: op
    description: "Admin commands"
    children:
      - apex.admin.kick
      - apex.admin.ban
      
  apex.staff:
    default: false
    description: "Staff commands"
    children:
      - apex.staff.mute
      - apex.staff.warn
```

### config.yml (Server Behavior)

```yaml
# All config values with defaults are loaded in initializeManagers()
# Missing values fallback to code-defined defaults

economy:
  initial-balance: 1000.0
  vault-currency-symbol: "$"

spawn:
  world: world
  x: 0.0
  y: 64.0
  z: 0.0

events:
  koth:
    enabled: true
    duration: 300  # seconds
    capture-time: 30  # seconds to capture
    reset-on-interrupt: true
    
  dtb:
    enabled: true
    boss-name: "&cGorlock"
    health: 200

chat:
  slow-mode-enabled: false
  slow-mode-seconds: 2
  chat-locked: false

logging:
  log-commands: true
  log-trades: true
  log-economy: false
```

---

## Common Patterns

### Manager Access Pattern

```java
// From command
public class MyCommand implements CommandExecutor {
    private final ApexCore plugin;
    
    public MyCommand(ApexCore plugin) {
        this.plugin = plugin;
    }
    
    public boolean onCommand(...) {
        MyManager mgr = plugin.getMyManager();
        mgr.doSomething();
    }
}

// From listener
public class MyListener implements Listener {
    private final ApexCore plugin;
    
    public MyListener(ApexCore plugin) {
        this.plugin = plugin;
    }
    
    @EventHandler
    public void onEvent(SomeEvent event) {
        ApexCore core = ApexCore.getInstance();  // Alternative
        MyManager mgr = core.getMyManager();
    }
}

// Static access (last resort)
public class Utility {
    public static void doSomething() {
        ApexCore plugin = ApexCore.getInstance();
        plugin.getMyManager().doSomething();
    }
}
```

### Safe Async Operations

```java
// Pattern: Collect, Snapshot, Process
private void savePlayerDataAsync() {
    // SYNC: Collect references
    List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
    
    // SYNC: Snapshot data
    Map<UUID, String> snapshots = new HashMap<>();
    for (Player p : online) {
        snapshots.put(p.getUniqueId(), serialize(p));
    }
    
    // ASYNC: Write to disk
    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
        snapshots.forEach((uuid, data) -> {
            File playerFile = new File(dataFolder, uuid + ".json");
            writeFile(playerFile, data);
        });
    });
}
```

### Thread-Safe Collections

```java
// Use ConcurrentHashMap for multi-threaded access
private final Map<UUID, String> cache = new ConcurrentHashMap<>();

// Safe operations
cache.put(uuid, value);
cache.get(uuid);
cache.remove(uuid);

// Iteration (safe with live modifications)
for (Map.Entry<UUID, String> entry : cache.entrySet()) {
    if (shouldRemove(entry)) {
        cache.remove(entry.getKey());  // Safe!
    }
}

// Avoid synchronized blocks (use Concurrent* instead)
synchronized (cache) {  // ❌ Bad practice
    cache.put(uuid, value);
}
```

---

## Testing & Debugging

### Debugging with IDE

**IntelliJ IDEA:**
1. Set breakpoints (click line number)
2. Run → Debug 'Main'
3. Use Debug panel (Step, Watch, etc.)

**VS Code:**
1. Install Extension Pack for Java
2. Create `.vscode/launch.json`:
```json
{
    "version": "0.2.0",
    "configurations": [
        {
            "name": "Java Debug",
            "type": "java",
            "name": "Launch ApexCore",
            "request": "launch",
            "mainClass": "gg.theapex.core.ApexCore",
            "preLaunchTask": "maven: clean package"
        }
    ]
}
```

### Local Testing Server

**Paper (1.8.8 compatible fork):**

```bash
# Download BuildTools
wget https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar

# Build 1.8.8
java -jar BuildTools.jar --rev 1.8.8

# Run server
java -Xmx2G -jar spigot-1.8.8.jar nogui
```

### Logging

```java
// Standard Bukkit logging
plugin.getLogger().info("This is info");
plugin.getLogger().warning("This is warning");
plugin.getLogger().severe("This is severe");

// Color codes in console
Bukkit.getConsoleSender().sendMessage(
    ChatColor.RED + "Error: " + ChatColor.WHITE + "Details"
);

// Debug logging (conditionally)
if (DEBUG_MODE) {
    plugin.getLogger().fine("Debug: " + details);
}
```

---

## Performance Optimization

### Reduce Tick Load

```java
// ❌ Bad: Check every tick
new BukkitRunnable() {
    @Override
    public void run() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            checkPlayerState(p);  // O(n) every tick!
        }
    }
}.runTaskTimer(plugin, 0, 1);  // Every tick

// ✅ Good: Check every 10 ticks
new BukkitRunnable() {
    @Override
    public void run() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            checkPlayerState(p);
        }
    }
}.runTaskTimer(plugin, 0, 10);  // Every 0.5 seconds
```

### Cache Frequently Accessed Data

```java
// Cache with expiration
private final Map<UUID, CachedData> cache = new ConcurrentHashMap<>();
private static final long CACHE_TTL_MS = 60000;  // 1 minute

public CachedData get(UUID uuid) {
    CachedData cached = cache.get(uuid);
    if (cached != null && System.currentTimeMillis() - cached.time < CACHE_TTL_MS) {
        return cached;
    }
    
    // Refresh from source
    CachedData fresh = loadFromDatabase(uuid);
    cache.put(uuid, fresh);
    return fresh;
}
```

### Batch Processing

```java
// ❌ Bad: Individual operations
for (Player p : Bukkit.getOnlinePlayers()) {
    economyManager.deposit(p, 100);  // 50 DB writes
}

// ✅ Good: Batch updates
Map<UUID, Double> updates = new HashMap<>();
for (Player p : Bukkit.getOnlinePlayers()) {
    updates.put(p.getUniqueId(), 100.0);
}
economyManager.depositBatch(updates);  // 1 DB write
```

---

## Troubleshooting Development

| Issue | Solution |
|-------|----------|
| `ClassNotFoundException` | Ensure dependency in POM, run `mvn clean install` |
| `NullPointerException` on startup | Check manager initialization order in `initializeManagers()` |
| Plugin doesn't register commands | Verify command name in both `registerCommands()` and `plugin.yml` |
| Listeners not triggered | Check `registerListeners()` is called, verify event type |
| Data not persisting | Ensure `shutdown()` is called in `onDisable()` |
| Memory leak | Check for uncancelled tasks, unregistered listeners |
| Thread safety issues | Use `ConcurrentHashMap`, avoid synchronized blocks |

---

## References

- [Spigot API Docs](https://hub.spigotmc.org/javadocs/spigot/)
- [Bukkit Event Types](https://hub.spigotmc.org/javadocs/spigot/org/bukkit/event/package-summary.html)
- [Vault Documentation](https://github.com/MilkBowl/Vault)
- [Maven Documentation](https://maven.apache.org/guides/)

---

**Last Updated:** January 29, 2026
