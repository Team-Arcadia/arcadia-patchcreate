package fr.arcadia.arcadiapatchcreate;

import fr.arcadia.arcadiapatchcreate.command.ArcadiaPatchCommands;
import fr.arcadia.arcadiapatchcreate.debug.ModuleReport;
import fr.arcadia.arcadiapatchcreate.debug.SelfCheck;
import fr.arcadia.arcadiapatchcreate.diagnostic.DiagnosticEvents;
import fr.arcadia.arcadiapatchcreate.runtime.CraftingRecipeIndex;
import fr.arcadia.arcadiapatchcreate.runtime.CreatePhysicalItemSupport;
import fr.arcadia.arcadiapatchcreate.runtime.HeatJsContextCache;
import fr.arcadia.arcadiapatchcreate.runtime.PatchConfigStore;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import fr.arcadia.arcadiapatchcreate.runtime.RedstoneLinkNotificationSupport;
import fr.arcadia.arcadiapatchcreate.runtime.SpoutRecipeIndex;
import java.util.Set;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(ArcadiaPatchCreate.MOD_ID)
public class ArcadiaPatchCreate {

    public static final String MOD_ID = "arcadia_patch_create";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public ArcadiaPatchCreate(IEventBus modEventBus) {
        PatchConfigStore.loadIntoRuntime();
        NeoForge.EVENT_BUS.addListener(ArcadiaPatchCommands::register);
        NeoForge.EVENT_BUS.addListener(ArcadiaPatchCreate::onEntityJoinLevel);
        NeoForge.EVENT_BUS.addListener(ArcadiaPatchCreate::onServerStarted);
        NeoForge.EVENT_BUS.addListener(ArcadiaPatchCreate::onServerStopped);
        NeoForge.EVENT_BUS.addListener(ArcadiaPatchCreate::onTagsUpdated);
        DiagnosticEvents.register(modEventBus);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        Set<String> missing = PatchRuntime.verifyPatches();
        LOGGER.info("[ArcadiaPatchCreate] {}", ModuleReport.summary());
        if (SelfCheck.isRequested()) {
            SelfCheck.finish(event.getServer(), missing);
        }
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        SpoutRecipeIndex.invalidate();
        CraftingRecipeIndex.invalidate();
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        SpoutRecipeIndex.invalidate();
        CraftingRecipeIndex.invalidate();
        HeatJsContextCache.clear();
        RedstoneLinkNotificationSupport.endTick();
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        // Saved items keep the deadline stored with them; only fresh ones are examined.
        if (!event.getLevel().isClientSide && !event.loadedFromDisk()) {
            CreatePhysicalItemSupport.markIfEjectedByMachine(event.getEntity());
        }
    }
}
