package fr.arcadia.arcadiapatchcreate.bridge;

public interface FastDespawnBridge {

    /** Value meaning that the item follows the vanilla lifetime. */
    long NONE = -1L;

    /** Game time at which the item disappears, or {@link #NONE}. */
    long arcadiaPatchCreate$getDespawnDeadline();

    void arcadiaPatchCreate$setDespawnDeadline(long deadline);
}
