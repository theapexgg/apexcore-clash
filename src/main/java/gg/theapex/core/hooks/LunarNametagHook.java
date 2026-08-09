package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * Lunar Client (Apollo) HCF-style nametags for Lunar viewers:
 * <pre>
 *   [TEAM]     ← above (only when in a team)
 *   Name       ← no rank prefix; green teammates / red enemies / white solos
 *   20.0❤      ← health
 * </pre>
 * Relation colours are per-viewer (Apollo recipients). Purchased team nametag
 * colours are ignored here so enemy tags always read red.
 * Apollo renders {@code lines.get(0)} nearest the entity (bottom), so lines
 * are added bottom → top. Non-Lunar players keep TAB / vanilla nametags.
 *
 * All Apollo API references live in the nested {@link Bridge} class so this
 * hook is a silent no-op when the Apollo-Bukkit plugin is not installed.
 */
public final class LunarNametagHook {

    /** null = not checked yet; TRUE/FALSE cached after first use. */
    private static Boolean apolloPresent;
    private static BukkitTask healthTask;

    private LunarNametagHook() {}

    private static boolean isAvailable() {
        if (apolloPresent == null) {
            apolloPresent = Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit");
        }
        return apolloPresent;
    }

    /** Re-check on reloads / late enables. */
    public static void invalidate() {
        apolloPresent = null;
    }

    /**
     * Starts the periodic health refresh (HCF nametags update hearts live).
     * Safe to call more than once; replaces any previous task.
     */
    public static void start(ApexCore plugin) {
        if (plugin == null) return;
        stop();
        // Every 10 ticks (~0.5s) — HCF hearts feel live without flooding packets.
        healthTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                if (!isAvailable()) return;
                refreshAll();
            }
        }, 20L, 10L);
    }

    public static void stop() {
        if (healthTask != null) {
            healthTask.cancel();
            healthTask = null;
        }
    }

    /**
     * Pushes HCF-style lines for {@code player} to every Lunar Client viewer.
     * {@code clan} may be null (name + health only).
     */
    public static void updateTeamTag(Player player, Clan clan) {
        if (player == null || !isAvailable()) return;
        try {
            Bridge.apply(player, clan);
        } catch (NoClassDefFoundError | Exception ignored) {
            // Apollo missing or API mismatch — never break nametag flow.
        }
    }

    /** Re-broadcasts every online player's nametag (joins + health tick). */
    public static void refreshAll() {
        if (!isAvailable()) return;
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getClanManager() == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            updateTeamTag(online, plugin.getClanManager().getClanByPlayer(online));
        }
    }

    // ── Apollo API isolation ─────────────────────────────────────────────────

    private static final class Bridge {

        static void apply(Player player, Clan clan) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;

            ApexCore plugin = ApexCore.getInstance();
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

            String healthLegacy = formatHealth(player);
            String bounty = NametagHook.getBountySuffix(player);

            // Per-viewer colours (teammate green vs enemy red) — HCF staple.
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                boolean teammate = isTeammate(plugin, viewer, clan);
                boolean eventTarget = isEventTarget(plugin, player);
                // Classic HCF: teammates green, enemy teams red, solos white.
                String relColor;
                if (eventTarget) {
                    relColor = "\u00A7c";
                } else if (teammate) {
                    relColor = "\u00A7a";
                } else if (clan != null) {
                    relColor = "\u00A7c";
                } else {
                    relColor = "\u00A7f";
                }

                java.util.List<net.kyori.adventure.text.Component> lines =
                        new java.util.ArrayList<net.kyori.adventure.text.Component>();

                // Bottom → top (Apollo index 0 is nearest the entity). Max ~3 lines.
                lines.add(legacy.deserialize(healthLegacy));
                lines.add(legacy.deserialize(relColor + player.getName() + bounty));
                if (eventTarget) {
                    // Target event overrides the team line so Lunar users spot them instantly.
                    lines.add(legacy.deserialize("\u00A74\u00A7l[TARGET]"));
                } else if (clan != null) {
                    String tag = clan.getTag();
                    String display = (tag != null && !tag.isEmpty()) ? tag.toUpperCase() : clan.getName();
                    lines.add(legacy.deserialize("\u00A78[" + relColor + display + "\u00A78]"));
                }

                module.overrideNametag(
                        apolloViewer.get(),
                        player.getUniqueId(),
                        com.lunarclient.apollo.module.nametag.Nametag.builder()
                                .lines(lines)
                                .build());
            }
        }

        private static boolean isEventTarget(ApexCore plugin, Player player) {
            return plugin != null
                    && plugin.getTargetEventManager() != null
                    && plugin.getTargetEventManager().isTarget(player);
        }

        private static boolean isTeammate(ApexCore plugin, Player viewer, Clan targetClan) {
            if (targetClan == null || plugin == null || plugin.getClanManager() == null) return false;
            Clan viewerClan = plugin.getClanManager().getClanByPlayer(viewer);
            return viewerClan != null
                    && viewerClan.getId() != null
                    && viewerClan.getId().equals(targetClan.getId());
        }

        /** HCF-style health: {@code 20.0❤} coloured by remaining HP. */
        private static String formatHealth(Player player) {
            double hp = Math.max(0.0D, player.getHealth());
            double max = Math.max(1.0D, player.getMaxHealth());
            String num = String.format(java.util.Locale.US, "%.1f", hp);
            String color;
            double pct = hp / max;
            if (pct > 0.75D) {
                color = "\u00A7a";
            } else if (pct > 0.40D) {
                color = "\u00A7e";
            } else {
                color = "\u00A7c";
            }
            return color + num + "\u00A74\u2764";
        }
    }
}
