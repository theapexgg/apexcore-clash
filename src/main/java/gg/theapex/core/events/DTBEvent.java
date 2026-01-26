package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import org.bukkit.Location;

public class DTBEvent extends GameEvent {

    private final ApexCore plugin;

    public DTBEvent(ApexCore plugin) {
        super("Boss");
        this.plugin = plugin;
    }

    @Override
    public void start() {
        String wName = plugin.getConfig().getString("gorlock.spawn.world");
        if (wName == null) {
            plugin.getLogger().warning("Boss world not set in config!");
            stop();
            return;
        }

        Location loc = new Location(
                plugin.getServer().getWorld(wName),
                plugin.getConfig().getDouble("gorlock.spawn.x"),
                plugin.getConfig().getDouble("gorlock.spawn.y"),
                plugin.getConfig().getDouble("gorlock.spawn.z")
        );

        this.active = true;
        plugin.getDtbManager().startDTB(loc, "Gorlock");
    }

    @Override
    public void stop() {
        this.active = false;

        // ✅ FIX: Proper cleanup
        if (plugin.getDtbManager().isActive()) {
            plugin.getDtbManager().endEvent(false);
        }
    }

    @Override
    public void tick() {
        // ✅ FIX: Auto-detect if boss died and cleanup properly
        if (active && !plugin.getDtbManager().isActive()) {
            this.active = false;
            // Boss was killed, event naturally ended
        }
    }
}
