package fr.arcadia.arcadiapatchcreate.gametest;

import com.mojang.authlib.GameProfile;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.menu.ArcadiaPatchAdminMenu;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What an operator relies on: patches in place, panel, commands and saved settings. */
@GameTestHolder(ArcadiaPatchCreate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AdminGameTests {

    private static final int PANEL_SIZE = 54;
    private static final int BACK_SLOT = 0;
    private static final int TOGGLE_SLOT = 20;

    @GameTest(template = "empty", batch = "patches")
    public static void everyCompatiblePatchIsApplied(GameTestHelper helper) {
        helper.assertTrue(PatchRuntime.verifyPatches().isEmpty(), "Mixin rejected a patch");
        for (PatchModule module : PatchModule.values()) {
            helper.assertFalse(module.isFaulty(), module.commandName() + " is faulty: " + module.availability());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "panel")
    public static void panelSwitchesEveryModule(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerPlayer operator = new Operator(helper);
        ArcadiaPatchAdminMenu menu = new ArcadiaPatchAdminMenu(1, operator.getInventory());
        for (PatchModule module : PatchModule.values()) {
            int slot = slotTitled(menu, module.title().get(false));
            helper.assertTrue(slot >= 0, module.commandName() + " is missing from the panel");
            menu.clicked(slot, 0, ClickType.PICKUP, operator);
            boolean before = module.isConfigured();
            menu.clicked(TOGGLE_SLOT, 0, ClickType.PICKUP, operator);
            helper.assertTrue(module.isConfigured() != before, module.commandName() + " did not switch");
            menu.clicked(TOGGLE_SLOT, 0, ClickType.PICKUP, operator);
            helper.assertTrue(module.isConfigured() == before, module.commandName() + " did not switch back");
            menu.clicked(BACK_SLOT, 0, ClickType.PICKUP, operator);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "commands")
    public static void commandsSwitchAndSaveEveryModule(GameTestHelper helper) {
        PatchScenario.resetSettings();
        for (PatchModule module : PatchModule.values()) {
            for (boolean enabled : new boolean[] {false, true}) {
                command(helper, module.commandName() + " enabled " + enabled);
                helper.assertValueEqual(module.isConfigured(), enabled, module.commandName() + " after the command");
                helper.assertTrue(savedSettings().contains(".enabled=" + enabled), "settings file");
            }
        }
        command(helper, "spout enabled false");
        helper.assertTrue(savedSettings().contains("spout.enabled=false"), "spout must be saved as off");

        PatchScenario.resetSettings();
        command(helper, "master enabled false");
        helper.assertTrue(Arrays.stream(PatchModule.values()).noneMatch(PatchModule::isEffective), "master off");
        command(helper, "master enabled true");
        helper.assertTrue(PatchModule.SPOUT.isEffective(), "master back on");
        helper.succeed();
    }

    private static void command(GameTestHelper helper, String command) {
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(
            server.createCommandSourceStack().withSuppressedOutput(), "arcadiapatchcreate " + command);
    }

    private static String savedSettings() {
        try {
            return Files.readString(FMLPaths.CONFIGDIR.get().resolve("arcadia-patch-create.properties"));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static int slotTitled(ArcadiaPatchAdminMenu menu, String title) {
        for (int slot = 0; slot < PANEL_SIZE; slot++) {
            if (menu.getSlot(slot).getItem().getHoverName().getString().contains(title)) {
                return slot;
            }
        }
        return -1;
    }

    /** An English-speaking operator without a network connection. */
    private static final class Operator extends ServerPlayer {

        private Operator(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "gametest"), ClientInformation.createDefault());
        }

        @Override
        public boolean hasPermissions(int level) {
            return true;
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
        }

        @Override
        public void sendSystemMessage(Component message) {
        }
    }
}
