package fr.arcadia.arcadiapatchcreate.menu;

import fr.arcadia.arcadiapatchcreate.debug.ModuleReport;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime.ThrottleMode;
import fr.arcadia.arcadiapatchcreate.runtime.Text;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * The admin panel. A vanilla menu type keeps it server-side only: the client renders it with its own
 * chest screen, so no custom screen, packet or asset is ever needed.
 */
public class ArcadiaPatchAdminMenu extends AbstractContainerMenu {

    private enum Page {
        ROOT,
        MODULE,
        GLOBAL
    }

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int REFRESH_TICKS = 20;

    // Home: health on row 0, modules on rows 2 to 4, system controls on row 5.
    private static final int HEALTH_MSPT_SLOT = 2;
    private static final int HEALTH_THROTTLE_SLOT = 4;
    private static final int HEALTH_MODULES_SLOT = 6;
    private static final int[] MODULE_SLOTS = {20, 21, 22, 23, 24, 29, 30, 31, 32, 33, 38, 39, 41, 42};
    private static final int ROOT_GLOBAL_SLOT = 47;
    private static final int ROOT_MASTER_SLOT = 49;
    private static final int ROOT_DEBUG_SLOT = 51;

    // Every other page: back, up to three actions, one status.
    private static final int BACK_SLOT = 0;
    private static final int TITLE_SLOT = 4;
    private static final int PRIMARY_SLOT = 20;
    private static final int SECONDARY_SLOT = 22;
    private static final int TERTIARY_SLOT = 24;
    private static final int STATUS_SLOT = 40;

    private static final int[] DROP_DELAYS = {600, 1_200, 2_400, 6_000};
    private static final double[] SIMULATED_VALUES = {0.0D, 35.0D, 45.0D, 55.0D};

    private final SimpleContainer container = new SimpleContainer(SIZE);
    private final Player player;
    private final boolean french;
    private Page page = Page.ROOT;
    private PatchModule module = PatchModule.BELT;
    private int ticksUntilRefresh = REFRESH_TICKS;

    public ArcadiaPatchAdminMenu(int containerId, Inventory playerInventory) {
        super(MenuType.GENERIC_9x6, containerId);
        this.player = playerInventory.player;
        this.french = player instanceof ServerPlayer serverPlayer && Text.prefersFrench(serverPlayer);

        addRows(container, 0, ROWS, 18);
        int inventoryY = 18 + ROWS * 18 + 14;
        addRows(playerInventory, 9, 3, inventoryY);
        addRows(playerInventory, 0, 1, inventoryY + 58);
        refresh();
    }

    private void addRows(Container source, int firstSlot, int rows, int y) {
        for (int index = 0; index < rows * 9; index++) {
            addSlot(new LockedSlot(source, firstSlot + index, 8 + index % 9 * 18, y + index / 9 * 18));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return !(player instanceof ServerPlayer) || player.hasPermissions(2);
    }

    /** Called every tick while the panel is open, which is what keeps the figures live. */
    @Override
    public void broadcastChanges() {
        if (--ticksUntilRefresh <= 0) {
            refresh();
        }
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (!serverPlayer.hasPermissions(2)) {
            serverPlayer.closeContainer();
            return;
        }
        if (slotId < 0 || slotId >= SIZE || clickType != ClickType.PICKUP || (button != 0 && button != 1)) {
            return;
        }
        String feedback = handleClick(serverPlayer, slotId, button == 1);
        if (feedback != null) {
            serverPlayer.displayClientMessage(Component.literal(feedback).withStyle(ChatFormatting.GRAY), true);
        }
        refresh();
    }

    /** @return the message to show, or null when nothing happened */
    private String handleClick(ServerPlayer player, int slot, boolean reverse) {
        // Right click only means "previous" on the controls that cycle through values.
        boolean cycles = slot == SECONDARY_SLOT && page != Page.ROOT || slot == TERTIARY_SLOT && page == Page.GLOBAL;
        if (reverse && !cycles) {
            return null;
        }
        if (page == Page.ROOT) {
            return handleRoot(player, slot);
        }
        if (slot == BACK_SLOT) {
            page = Page.ROOT;
            return t("Main panel", "Panneau principal");
        }
        return page == Page.MODULE ? handleModule(player, slot, reverse) : handleGlobal(slot, reverse);
    }

    private String handleRoot(ServerPlayer player, int slot) {
        for (PatchModule candidate : PatchModule.values()) {
            if (MODULE_SLOTS[candidate.ordinal()] == slot) {
                module = candidate;
                page = Page.MODULE;
                return module.title().get(french);
            }
        }
        return switch (slot) {
            case ROOT_GLOBAL_SLOT -> openGlobal();
            case ROOT_MASTER_SLOT -> toggleMaster();
            case ROOT_DEBUG_SLOT -> sendReport(player);
            default -> null;
        };
    }

    private String handleModule(ServerPlayer player, int slot, boolean reverse) {
        switch (slot) {
            case PRIMARY_SLOT -> {
                PatchRuntime.setModuleEnabled(module, !module.isConfigured());
                return module.title().get(french) + ": " + ModuleReport.state(module).label().get(french);
            }
            case SECONDARY_SLOT -> {
                if (module == PatchModule.FACTORY_GAUGE && !reverse) {
                    return openGlobal();
                }
                if (module == PatchModule.CREATE_DROPS) {
                    // Changing the delay never turns the module on.
                    PatchRuntime.setCreatePhysicalItemsDespawnTicks(DROP_DELAYS[step(
                        nearestDelay(), DROP_DELAYS.length, reverse)]);
                    return t("Delay: ", "Délai : ") + ModuleReport.dropsDelay();
                }
                return null;
            }
            case TERTIARY_SLOT -> {
                return sendReport(player);
            }
            default -> {
                return null;
            }
        }
    }

    private String handleGlobal(int slot, boolean reverse) {
        return switch (slot) {
            case PRIMARY_SLOT -> toggleMaster();
            case SECONDARY_SLOT -> cycleThrottle(reverse);
            case TERTIARY_SLOT -> cycleSimulation(reverse);
            default -> null;
        };
    }

    private String openGlobal() {
        page = Page.GLOBAL;
        return t("Global settings", "Réglages globaux");
    }

    private String toggleMaster() {
        PatchRuntime.setMasterPatchEnabled(!PatchRuntime.isMasterPatchEnabled());
        return t("Master switch: ", "Interrupteur général : ")
            + ModuleReport.onOff(PatchRuntime.isMasterPatchEnabled());
    }

    private String sendReport(ServerPlayer player) {
        ModuleReport.sendFull(player.createCommandSourceStack());
        return t("Report sent to chat", "Rapport envoyé dans le chat");
    }

    /** OFF, static 2 to 5, adaptive, then OFF again. */
    private String cycleThrottle(boolean reverse) {
        int position = switch (PatchRuntime.getGlobalThrottleMode()) {
            case OFF -> 0;
            case STATIC -> Math.max(1, PatchRuntime.getGlobalStaticInterval() - 1);
            case ADAPTIVE -> 5;
        };
        int next = step(position, 6, reverse);
        switch (next) {
            case 0 -> PatchRuntime.setGlobalThrottleMode(ThrottleMode.OFF);
            case 5 -> PatchRuntime.setGlobalThrottleMode(ThrottleMode.ADAPTIVE);
            default -> PatchRuntime.setGlobalStaticThrottle(next + 1);
        }
        return "Throttle: " + PatchRuntime.describeGlobalThrottleMode();
    }

    private String cycleSimulation(boolean reverse) {
        Double current = PatchRuntime.getSimulatedMspt();
        int index = current == null ? 0 : Math.max(0, Arrays.binarySearch(SIMULATED_VALUES, current));
        int next = step(index, SIMULATED_VALUES.length, reverse);
        if (next == 0) {
            PatchRuntime.clearSimulatedMspt();
        } else {
            PatchRuntime.setSimulatedMspt(SIMULATED_VALUES[next]);
        }
        return t("Simulated MSPT: ", "MSPT simulé : ") + ModuleReport.simulation(french);
    }

    private static int nearestDelay() {
        int index = 0;
        while (index < DROP_DELAYS.length - 1
            && DROP_DELAYS[index + 1] <= PatchRuntime.getCreatePhysicalItemsDespawnTicks()) {
            index++;
        }
        return index;
    }

    private static int step(int index, int length, boolean reverse) {
        return Math.floorMod(index + (reverse ? -1 : 1), length);
    }

    // --- Rendering ---

    private void refresh() {
        ticksUntilRefresh = REFRESH_TICKS;
        ItemStack background = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        background.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        for (int slot = 0; slot < SIZE; slot++) {
            container.setItem(slot, background.copy());
        }
        switch (page) {
            case ROOT -> drawRoot();
            case MODULE -> drawModule();
            case GLOBAL -> drawGlobal();
        }
    }

    private void drawRoot() {
        long running = Arrays.stream(PatchModule.values()).filter(PatchModule::isEffective).count();
        List<String> faulty = Arrays.stream(PatchModule.values())
            .filter(PatchModule::isFaulty)
            .map(candidate -> candidate.title().get(french))
            .toList();

        info(HEALTH_MSPT_SLOT, Items.CLOCK, t("Server", "Serveur"),
            t("Measured MSPT: ", "MSPT mesuré : ") + ModuleReport.measuredMspt(player.getServer()),
            t("Limit for 20 TPS: 50 ms", "Limite pour 20 TPS : 50 ms"));
        info(HEALTH_THROTTLE_SLOT, throttleIcon(), "Throttle", throttleLines());
        List<String> moduleLines = new ArrayList<>();
        moduleLines.add(t("Active: ", "Actifs : ") + running + "/" + PatchModule.values().length);
        moduleLines.add(faulty.isEmpty()
            ? t("No problem detected", "Aucun problème détecté")
            : t("Not running: ", "Ne tournent pas : ") + String.join(", ", faulty));
        info(HEALTH_MODULES_SLOT, faulty.isEmpty() ? Items.EMERALD : Items.BARRIER,
            "Modules", moduleLines.toArray(String[]::new));

        for (PatchModule candidate : PatchModule.values()) {
            drawState(MODULE_SLOTS[candidate.ordinal()], candidate, false, List.of(
                t("Click: details and settings", "Clic : détails et réglages")));
        }

        action(ROOT_GLOBAL_SLOT, Items.COMPASS, t("Global settings", "Réglages globaux"),
            "Throttle: " + PatchRuntime.describeGlobalThrottleMode(),
            t("Click: open", "Clic : ouvrir"));
        drawMaster(ROOT_MASTER_SLOT);
        drawReportButton(ROOT_DEBUG_SLOT);
    }

    private void drawModule() {
        drawBack();
        drawState(TITLE_SLOT, module, false, List.of());
        action(PRIMARY_SLOT, module.isConfigured() ? Items.LIME_DYE : Items.GRAY_DYE,
            module.isConfigured() ? t("Turn off", "Désactiver") : t("Turn on", "Activer"),
            t("Configured: ", "Réglage : ") + ModuleReport.onOff(module.isConfigured()),
            t("Click: toggle", "Clic : basculer"));
        if (module == PatchModule.FACTORY_GAUGE) {
            action(SECONDARY_SLOT, throttleIcon(), t("Global throttle", "Throttle global"),
                "Mode: " + PatchRuntime.describeGlobalThrottleMode(),
                t("Shared setting: this module needs it", "Réglage partagé, nécessaire à ce module"),
                t("Click: open", "Clic : ouvrir"));
        } else if (module == PatchModule.CREATE_DROPS) {
            action(SECONDARY_SLOT, Items.CLOCK, t("Despawn delay", "Délai de disparition"),
                t("Current: ", "Actuel : ") + ModuleReport.dropsDelay(),
                "30s / 60s / 120s / 300s",
                t("Left click: next, right click: previous", "Clic gauche : suivant, droit : précédent"),
                t("Does not turn the module on", "N'active pas le module"));
        }
        drawReportButton(TERTIARY_SLOT);
        drawState(STATUS_SLOT, module, true, List.of());
    }

    private void drawGlobal() {
        drawBack();
        info(TITLE_SLOT, Items.COMPASS, t("Global settings", "Réglages globaux"),
            t("They apply to the whole server", "Ils s'appliquent à tout le serveur"));
        drawMaster(PRIMARY_SLOT);
        List<String> lines = new ArrayList<>(List.of(throttleLines()));
        lines.add(t("Used by: Factory Gauge", "Utilisé par : Jauges d'usine"));
        lines.add(t("Left click: next, right click: previous", "Clic gauche : suivant, droit : précédent"));
        action(SECONDARY_SLOT, throttleIcon(), t("Global throttle", "Throttle global"), lines.toArray(String[]::new));
        action(TERTIARY_SLOT, Items.REPEATER, t("Simulated MSPT", "MSPT simulé"),
            t("Value: ", "Valeur : ") + ModuleReport.simulation(french),
            t("For tests: only drives the adaptive throttle", "Pour les tests : ne pilote que le throttle adaptatif"),
            t("Ends by itself after 10 minutes", "S'arrête seul après 10 minutes"),
            t("Left click: next, right click: previous", "Clic gauche : suivant, droit : précédent"));
        info(STATUS_SLOT, Items.CLOCK, t("Server", "Serveur"),
            t("Measured MSPT: ", "MSPT mesuré : ") + ModuleReport.measuredMspt(player.getServer()),
            t("Adaptive steps: 35 / 45 / 55 ms", "Paliers adaptatifs : 35 / 45 / 55 ms"));
    }

    private String[] throttleLines() {
        List<String> lines = new ArrayList<>();
        lines.add("Mode: " + PatchRuntime.describeGlobalThrottleMode());
        lines.add(t("Interval: ", "Intervalle : ") + PatchRuntime.resolveGlobalInterval(player.getServer()));
        if (PatchRuntime.getSimulatedMspt() != null) {
            lines.add(t("Simulated MSPT: ", "MSPT simulé : ") + ModuleReport.simulation(french));
        }
        return lines.toArray(String[]::new);
    }

    private void drawState(int slot, PatchModule shown, boolean detailed, List<String> footer) {
        ModuleReport.State state = ModuleReport.state(shown);
        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal(state.label().get(french)).withStyle(state.color()));
        lore.add(Component.literal(shown.summary().get(french)).withStyle(ChatFormatting.GRAY));
        if (detailed) {
            ModuleReport.details(shown, french)
                .forEach(line -> lore.add(Component.literal(line).withStyle(ChatFormatting.GRAY)));
        }
        footer.forEach(line -> lore.add(Component.literal(line).withStyle(ChatFormatting.DARK_GRAY)));
        Item icon = detailed ? Items.LECTERN : shown.isFaulty() ? Items.BARRIER : iconOf(shown);
        put(slot, icon, Component.literal(shown.title().get(french)).withStyle(ChatFormatting.AQUA), lore);
    }

    private void drawMaster(int slot) {
        action(slot, PatchRuntime.isMasterPatchEnabled() ? Items.LEVER : Items.BARRIER,
            t("Master switch", "Interrupteur général"),
            t("State: ", "État : ") + ModuleReport.onOff(PatchRuntime.isMasterPatchEnabled()),
            t("Suspends every module of this panel", "Suspend tous les modules de ce panneau"),
            t("Contraption and collision guards stay on", "Les protections contraptions et collisions restent actives"),
            t("Each module keeps its own setting", "Chaque module garde son réglage"),
            t("Click: toggle", "Clic : basculer"));
    }

    private void drawReportButton(int slot) {
        action(slot, Items.WRITABLE_BOOK, t("Full report", "Rapport complet"),
            t("Every setting and counter, in the chat", "Tous les réglages et compteurs, dans le chat"),
            t("Click: send", "Clic : envoyer"));
    }

    private void drawBack() {
        action(BACK_SLOT, Items.ARROW, t("Back", "Retour"), t("Click: main panel", "Clic : panneau principal"));
    }

    private void action(int slot, Item icon, String title, String... lines) {
        put(slot, icon, Component.literal(title).withStyle(ChatFormatting.GREEN), gray(lines));
    }

    private void info(int slot, Item icon, String title, String... lines) {
        put(slot, icon, Component.literal(title).withStyle(ChatFormatting.GOLD), gray(lines));
    }

    private static List<Component> gray(String... lines) {
        List<Component> lore = new ArrayList<>();
        for (String line : lines) {
            lore.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }
        return lore;
    }

    private void put(int slot, Item icon, Component title, List<Component> lore) {
        ItemStack stack = new ItemStack(icon);
        stack.set(DataComponents.CUSTOM_NAME, title);
        stack.set(DataComponents.LORE, new ItemLore(lore));
        container.setItem(slot, stack);
    }

    private static Item throttleIcon() {
        return switch (PatchRuntime.getGlobalThrottleMode()) {
            case OFF -> Items.GRAY_DYE;
            case STATIC -> Items.CLOCK;
            case ADAPTIVE -> Items.COMPARATOR;
        };
    }

    private static Item iconOf(PatchModule module) {
        return switch (module) {
            case BELT -> Items.DRIED_KELP;
            case FLUID -> Items.WATER_BUCKET;
            case ITEM_DRAIN -> Items.CAULDRON;
            case SPOUT -> Items.GLASS_BOTTLE;
            case HOSE_PULLEY -> Items.BUCKET;
            case CRAFTER -> Items.CRAFTING_TABLE;
            case FACTORY_GAUGE -> Items.BOOK;
            case HEAT_JS -> Items.BLAZE_POWDER;
            case REDSTONE_LINK -> Items.REDSTONE_TORCH;
            case CAPABILITY_GUARD -> Items.SHIELD;
            case STRESS_GAUGE -> Items.COMPASS;
            case CREATE_FOOD -> Items.CARROT;
            case CREATE_FOOD_RECIPES -> Items.KNOWLEDGE_BOOK;
            case CREATE_DROPS -> Items.HOPPER;
        };
    }

    private String t(String english, String frenchText) {
        return french ? frenchText : english;
    }

    private static final class LockedSlot extends Slot {

        private LockedSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
