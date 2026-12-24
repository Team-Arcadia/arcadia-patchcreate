package fr.arcadia.arcadiapatchcreate.bridge;

public interface StaleProviderBridge {

    /** True once this provider hit a capability cache that NeoForge will never reopen. */
    boolean arcadiaPatchCreate$isStale();
}
