package fr.arcadia.arcadiapatchcreate.runtime;

import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;

/**
 * A label in the two languages used by the staff. The mod is server-side only, so it cannot ship a
 * language file to clients: the text is chosen here, from the language each player selected.
 */
public record Text(String english, String french) {

    public static Text of(String english, String french) {
        return new Text(english, french);
    }

    public String get(boolean inFrench) {
        return inFrench ? french : english;
    }

    public static boolean prefersFrench(ServerPlayer player) {
        return player.clientInformation().language().toLowerCase(Locale.ROOT).startsWith("fr");
    }

    /** Compact counter, e.g. 12.3k, 4.5M. */
    public static String compact(long value) {
        if (value >= 1_000_000_000L) {
            return String.format(Locale.ROOT, "%.1fB", value / 1_000_000_000.0D);
        }
        if (value >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.1fM", value / 1_000_000.0D);
        }
        if (value >= 1_000L) {
            return String.format(Locale.ROOT, "%.1fk", value / 1_000.0D);
        }
        return Long.toString(value);
    }
}
