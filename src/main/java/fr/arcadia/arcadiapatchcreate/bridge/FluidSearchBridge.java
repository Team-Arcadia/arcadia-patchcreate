package fr.arcadia.arcadiapatchcreate.bridge;

import fr.arcadia.arcadiapatchcreate.runtime.FluidValidationRecord;
import org.jetbrains.annotations.Nullable;

public interface FluidSearchBridge {

    /** Makes the following searches note what they read into {@code record}, until given null. */
    void arcadiaPatchCreate$record(@Nullable FluidValidationRecord record);

    void arcadiaPatchCreate$markInfinite();
}
