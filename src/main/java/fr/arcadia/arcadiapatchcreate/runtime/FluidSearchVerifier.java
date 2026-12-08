package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import net.minecraft.core.BlockPos;

/**
 * Self-check of the hose pulley patch, off unless the server starts with
 * {@code -Darcadia_patch_create.verifyHosePulley=true}.
 *
 * <p>While it is on, every search and every queue comparison runs twice, Create's and the patched
 * one, on the same input, and no check of a fluid body is ever skipped: it runs for real and is
 * compared with what skipping it would have concluded. It costs more than no patch at all and is
 * meant for test servers.
 */
public final class FluidSearchVerifier {

    public static final boolean ENABLED = Boolean.getBoolean("arcadia_patch_create.verifyHosePulley");

    private static final int MAX_LOGGED = 20;

    private static long comparedSearches;
    private static long comparedValidations;
    private static long comparedOrderings;
    private static long mismatches;

    private FluidSearchVerifier() {
    }

    public static void searchCompared(BlockPos pulley, boolean same) {
        comparedSearches++;
        if (!same) {
            mismatch("search", pulley);
        }
    }

    public static void validationCompared(BlockPos pulley, boolean same) {
        comparedValidations++;
        if (!same) {
            mismatch("skipped check", pulley);
        }
    }

    public static void orderCompared(BlockPos pulley, boolean same) {
        comparedOrderings++;
        if (!same) {
            mismatch("queue order", pulley);
        }
    }

    public static String describe() {
        return "searches=" + comparedSearches + " checks=" + comparedValidations
            + " orderings=" + comparedOrderings + " mismatches=" + mismatches;
    }

    private static void mismatch(String what, BlockPos pulley) {
        if (mismatches++ < MAX_LOGGED) {
            ArcadiaPatchCreate.LOGGER.error(
                "[ArcadiaPatchCreate] Hose pulley {} differs from Create's at {}.", what, pulley);
        }
    }
}
