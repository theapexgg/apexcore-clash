package gg.theapex.core.managers;

import gg.theapex.core.events.KothEvent;

import java.util.Locale;

/**
 * Which capture zone / display name to use for a {@link KothEvent}.
 * <ul>
 *   <li>{@link #SNOW} — standard KoTH hill ({@code koth.region})</li>
 *   <li>{@link #END} — second standard hill ({@code koth.end-region})</li>
 *   <li>Conquest uses {@link KothEvent.KothType#CONQUEST} only (no hill)</li>
 * </ul>
 */
public enum KothHill {
    SNOW,
    END;

    public static KothHill fromConfig(String raw) {
        if (raw == null) return SNOW;
        String n = raw.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
        if (n.isEmpty()) return SNOW;
        switch (n) {
            case "end":
            case "endkoth":
            case "endhill":
                return END;
            case "snow":
            case "snowkoth":
            case "koth":
            case "standard":
            default:
                return SNOW;
        }
    }

    public String scheduleTag() {
        return this == END ? "&b[End KoTH]" : "&e[Snow KoTH]";
    }
}
