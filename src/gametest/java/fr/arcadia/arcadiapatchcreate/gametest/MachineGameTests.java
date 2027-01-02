package fr.arcadia.arcadiapatchcreate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.drain.ItemDrainBlockEntity;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.crusher.CrushingWheelControllerBlockEntity;
import com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity;
import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import com.simibubi.create.foundation.ICapabilityProvider;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.infrastructure.config.AllConfigs;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.bridge.FastDespawnBridge;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** One real Create machine per module. */
@GameTestHolder(ArcadiaPatchCreate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineGameTests {

    private static final BlockPos BELT_START = new BlockPos(2, 1, 2);
    private static final BlockPos BELT_END = new BlockPos(6, 1, 2);
    private static final BlockPos PULLEY = new BlockPos(4, 3, 4);

    @GameTest(template = "empty", batch = "belt", timeoutTicks = 500)
    public static void beltEmptyThenLoaded(GameTestHelper helper) {
        new PatchScenario(helper, PatchModule.BELT, 200, () -> placeBelt(helper)).onTick(tick -> {
            if (tick == 40) {
                putOnBelt(helper, new ItemStack(Items.IRON_INGOT, 5));
            }
        }).mustHaveWorked(() -> depotHolds(helper, Items.IRON_INGOT)).run();
    }

    @GameTest(template = "empty", batch = "hose_pulley_pool", timeoutTicks = 900)
    public static void hosePulleyEmptiesPool(GameTestHelper helper) {
        new PatchScenario(helper, PatchModule.HOSE_PULLEY, 400, () -> placePulleyOverPool(helper))
            .onTick(tick -> pumpFrom(helper, tick, 100))
            .mustHaveWorked(() -> !PatchScenario.snapshot(helper).contains("minecraft:water}"))
            .run();
    }

    /** A body over the threshold is bottomless, and Create checks its size again every 16 seconds. */
    @GameTest(template = "empty", batch = "hose_pulley_lake", timeoutTicks = 3000)
    public static void hosePulleyOnBottomlessLake(GameTestHelper helper) {
        var threshold = AllConfigs.server().fluids.hosePulleyBlockThreshold;
        int normal = threshold.get();
        long[] skippedChecks = new long[1];
        new PatchScenario(helper, PatchModule.HOSE_PULLEY, 1200, () -> {
            threshold.set(10);
            skippedChecks[0] = PatchRuntime.getHosePulleyReplayedValidations();
            placePulleyOverPool(helper);
        }).onTick(tick -> {
            pumpFrom(helper, tick, 100);
            if (tick == 900) {
                // The lake shrinks below the threshold: the next check has to notice.
                helper.setBlock(new BlockPos(4, 1, 2), Blocks.STONE);
                for (int x = 2; x <= 6; x++) {
                    helper.setBlock(new BlockPos(x, 1, 3), Blocks.STONE);
                    helper.setBlock(new BlockPos(x, 1, 5), Blocks.STONE);
                }
            }
        }).mustHaveWorked(() -> {
            threshold.set(normal);
            return !PatchModule.HOSE_PULLEY.isEffective()
                || PatchRuntime.getHosePulleyReplayedValidations() > skippedChecks[0];
        }).run();
    }

    @GameTest(template = "empty", batch = "fluid", timeoutTicks = 700)
    public static void pumpStopsAndRestarts(GameTestHelper helper) {
        BlockPos source = new BlockPos(1, 1, 4);
        BlockPos target = new BlockPos(5, 1, 4);
        BlockPos motor = new BlockPos(4, 1, 5);
        BlockState pipe = AllBlocks.GLASS_FLUID_PIPE.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        BlockState running = AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.WEST);
        new PatchScenario(helper, PatchModule.FLUID, 300, () -> {
            helper.setBlock(source, AllBlocks.FLUID_TANK.getDefaultState());
            helper.setBlock(target, AllBlocks.FLUID_TANK.getDefaultState());
            tank(helper, source).getTankInventory()
                .fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE);
            helper.setBlock(source.east(), pipe);
            helper.setBlock(source.east(2), AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(PumpBlock.FACING, Direction.EAST));
            helper.setBlock(source.east(3), pipe);
            helper.setBlock(motor.west(), AllBlocks.COGWHEEL.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
            // Never connected to anything: the case the patch is written for.
            helper.setBlock(new BlockPos(1, 1, 7), pipe);
        }).onTick(tick -> {
            if (tick == 40 || tick == 200) {
                helper.setBlock(motor, running);
            } else if (tick == 120) {
                helper.setBlock(motor, Blocks.AIR);
            }
        }).mustHaveWorked(() -> tank(helper, target).getTankInventory().getFluidAmount() > 0).run();
    }

    @GameTest(template = "empty", batch = "item_drain", timeoutTicks = 300)
    public static void itemDrainEmptiesHoneyBottle(GameTestHelper helper) {
        BlockPos drain = new BlockPos(4, 1, 4);
        new PatchScenario(helper, PatchModule.ITEM_DRAIN, 100, () -> {
            helper.setBlock(drain, AllBlocks.ITEM_DRAIN.getDefaultState());
            ItemDrainBlockEntity entity = helper.getBlockEntity(drain);
            // Emptied by a recipe, unlike a bucket: that is the lookup the patch reuses.
            entity.setHeldItem(new TransportedItemStack(new ItemStack(Items.HONEY_BOTTLE)), Direction.WEST);
        }).mustHaveWorked(() -> PatchScenario.snapshot(helper).contains("ground 1 minecraft:glass_bottle")).run();
    }

    @GameTest(template = "empty", batch = "crafter", timeoutTicks = 500)
    public static void crafterStartsOnRedstone(GameTestHelper helper) {
        BlockPos crafter = new BlockPos(3, 1, 4);
        BlockState state = AllBlocks.MECHANICAL_CRAFTER.getDefaultState();
        new PatchScenario(helper, PatchModule.CRAFTER, 200, () -> {
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            helper.setBlock(crafter, state);
            // Left empty, so that only a redstone pulse can start the craft.
            helper.setBlock(crafter.above(), state);
            BlockPos cog = crafter.relative(facing.getClockWise());
            helper.setBlock(cog, AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, facing.getAxis()));
            helper.setBlock(cog.relative(facing.getOpposite()),
                AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing));
            MechanicalCrafterBlockEntity entity = helper.getBlockEntity(crafter);
            entity.getInventory().setStackInSlot(0, new ItemStack(Items.OAK_LOG));
        }).onTick(tick -> {
            if (tick == 40) {
                helper.assertItemEntityNotPresent(Items.OAK_PLANKS);
                helper.setBlock(crafter.below(), Blocks.REDSTONE_BLOCK);
            } else if (tick == 45) {
                helper.setBlock(crafter.below(), Blocks.AIR);
            }
        }).mustHaveWorked(() -> PatchScenario.snapshot(helper).contains("minecraft:oak_planks")).run();
    }

    @GameTest(template = "empty", batch = "redstone_link", timeoutTicks = 300)
    public static void redstoneLinkDrivesLamp(GameTestHelper helper) {
        BlockPos support = new BlockPos(4, 2, 4);
        boolean[] wasLit = new boolean[1];
        new PatchScenario(helper, PatchModule.REDSTONE_LINK, 60, () -> {
            wasLit[0] = false;
            helper.setBlock(support, Blocks.STONE);
            helper.setBlock(support.below(), Blocks.REDSTONE_LAMP);
            helper.setBlock(support.above(), AllBlocks.REDSTONE_LINK.getDefaultState()
                .setValue(RedstoneLinkBlock.FACING, Direction.UP)
                .setValue(RedstoneLinkBlock.RECEIVER, true));
        }).onTick(tick -> {
            BlockPos link = helper.absolutePos(support.above());
            ServerLevel level = helper.getLevel();
            if (tick == 10) {
                ((RedstoneLinkBlockEntity) level.getBlockEntity(link)).setSignal(15);
            } else if (tick == 25) {
                wasLit[0] = lampLit(helper, support.below());
                BlockState state = level.getBlockState(link);
                ((RedstoneLinkBlock) state.getBlock()).toggleMode(state, level, link);
                level.scheduleTick(link, state.getBlock(), 1);
            }
        }).mustHaveWorked(() -> wasLit[0] && !lampLit(helper, support.below())).run();
    }

    @GameTest(template = "empty", batch = "gauge", timeoutTicks = 100)
    public static void gaugeFollowsThrottle(GameTestHelper helper) {
        PatchScenario.resetSettings();
        BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, AllBlocks.FACTORY_GAUGE.getDefaultState());
        FactoryPanelBlockEntity board = helper.getBlockEntity(pos);
        FactoryPanelBehaviour gauge = board.panels.get(FactoryPanelBlock.PanelSlot.TOP_LEFT);
        gauge.setFilter(new ItemStack(Items.STONE));
        gauge.enable();
        TestReflection.set(gauge, FactoryPanelBehaviour.class, "timer", 100);
        long before = PatchRuntime.getFactoryGaugeSkips();
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(PatchRuntime.getFactoryGaugeSkips(), before, "skips with the throttle off");
            PatchRuntime.setGlobalStaticThrottle(3);
        });
        helper.runAfterDelay(50, () -> {
            long skips = PatchRuntime.getFactoryGaugeSkips() - before;
            helper.assertTrue(skips >= 18 && skips <= 22, "expected 2 skips out of 3 ticks, got " + skips + " in 30");
            PatchScenario.resetSettings();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "capability_guard")
    public static void closedCapabilityCacheDoesNotCrash(GameTestHelper helper) {
        PatchScenario.resetSettings();
        BlockPos pos = new BlockPos(4, 1, 4);
        helper.setBlock(pos, AllBlocks.FLUID_TANK.getDefaultState());
        ServerLevel level = helper.getLevel();
        BlockPos absolute = helper.absolutePos(pos);
        boolean[] alive = {true};
        ICapabilityProvider<IFluidHandler> provider = ICapabilityProvider.of(invalidator -> BlockCapabilityCache.create(
            Capabilities.FluidHandler.BLOCK, level, absolute, Direction.UP, () -> alive[0], () -> { }));
        helper.assertTrue(provider.getCapability() != null, "the tank must be readable at first");
        alive[0] = false;
        level.invalidateCapabilities(absolute);
        long before = PatchRuntime.getCapabilityGuardCatches();
        helper.assertTrue(provider.getCapability() == null, "a closed cache must answer nothing");
        helper.assertValueEqual(PatchRuntime.getCapabilityGuardCatches(), before + 1, "prevented crashes");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "stress_gauge", timeoutTicks = 100)
    public static void stressGaugeWithoutNetworkDoesNotCrash(GameTestHelper helper) {
        PatchScenario.resetSettings();
        BlockPos pos = new BlockPos(4, 1, 4);
        BlockState gaugeState = AllBlocks.STRESSOMETER.getDefaultState();
        Direction.Axis axis = AllBlocks.STRESSOMETER.get().getRotationAxis(gaugeState);
        BlockPos shaftPos = pos.relative(axis, 1);

        // A shaft that turns without a network, as in the middle of a propagation.
        helper.setBlock(shaftPos, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, axis));
        KineticBlockEntity shaft = helper.getBlockEntity(shaftPos);
        shaft.setSpeed(16);
        helper.setBlock(pos, gaugeState);
        StressGaugeBlockEntity gauge = helper.getBlockEntity(pos);
        long before = PatchRuntime.getStressGaugeCatches();
        gauge.attachKinetics();
        helper.assertTrue(gauge.getSpeed() == 16 && !gauge.hasNetwork(), "the gauge must turn without a network");
        helper.assertValueEqual(PatchRuntime.getStressGaugeCatches(), before + 1, "prevented crashes");

        // The same gauge then reads a real network, where the guard has nothing to do.
        helper.setBlock(shaftPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(
            BlockStateProperties.FACING, Direction.get(Direction.AxisDirection.NEGATIVE, axis)));
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(gauge.hasNetwork() && gauge.getNetworkCapacity() > 0, "the gauge must read its network");
            helper.assertValueEqual(gauge.getOrCreateNetwork().getSize(), 2, "network members");
            helper.assertValueEqual(PatchRuntime.getStressGaugeCatches(), before + 1, "prevented crashes");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "create_drops", timeoutTicks = 200)
    public static void onlyMachineOutputDespawnsSooner(GameTestHelper helper) {
        PatchScenario.resetSettings();
        int delay = PatchRuntime.getCreatePhysicalItemsDespawnTicks();
        PatchRuntime.setCreatePhysicalItemsDespawnTicks(100);
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_DROPS, true);

        BlockPos chute = new BlockPos(2, 3, 2);
        helper.setBlock(chute, AllBlocks.CHUTE.getDefaultState());
        ChuteBlockEntity entity = helper.getBlockEntity(chute);
        entity.setItem(new ItemStack(Items.DIAMOND, 3));

        // A mob killed by a machine keeps the normal lifetime for its loot.
        BlockPos wheel = new BlockPos(6, 4, 6);
        ServerLevel level = helper.getLevel();
        level.setBlock(helper.absolutePos(wheel), AllBlocks.CRUSHING_WHEEL_CONTROLLER.getDefaultState()
            .setValue(BlockStateProperties.FACING, Direction.DOWN), 2);
        CrushingWheelControllerBlockEntity crusher = helper.getBlockEntity(wheel);
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, Vec3.atCenterOf(wheel));
        cow.setHealth(1);
        crusher.crushingspeed = 1;
        crusher.processingEntity = cow;
        crusher.tick();
        crusher.tick();
        helper.assertTrue(cow.isDeadOrDying(), "the cow must be crushed");
        List<ItemEntity> loot = items(helper, Items.BEEF);
        helper.assertTrue(!loot.isEmpty() && loot.stream().noneMatch(MachineGameTests::isMarked), "loot must not be marked");
        helper.setBlock(wheel, Blocks.AIR);
        loot.forEach(ItemEntity::discard);

        helper.runAfterDelay(40, () -> {
            List<ItemEntity> output = items(helper, Items.DIAMOND);
            helper.assertTrue(output.size() == 1 && isMarked(output.getFirst()), "chute output must be marked");
        });
        helper.runAfterDelay(160, () -> {
            helper.assertTrue(items(helper, Items.DIAMOND).isEmpty(), "chute output must be gone");
            PatchRuntime.setCreatePhysicalItemsDespawnTicks(delay);
            PatchScenario.resetSettings();
            helper.succeed();
        });
    }

    /** Five segments, a depot at each end and a motor. */
    static void placeBelt(GameTestHelper helper) {
        BlockState shaft = AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        helper.setBlock(BELT_START, shaft);
        helper.setBlock(BELT_END, shaft);
        BeltConnectorItem.createBelts(helper.getLevel(), helper.absolutePos(BELT_START), helper.absolutePos(BELT_END));
        helper.setBlock(BELT_START.north(),
            AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
        helper.setBlock(BELT_START.west(), AllBlocks.DEPOT.getDefaultState());
        helper.setBlock(BELT_END.east(), AllBlocks.DEPOT.getDefaultState());
    }

    /** One copy on each end. */
    static void putOnBelt(GameTestHelper helper, ItemStack stack) {
        for (BlockPos pos : List.of(BELT_START, BELT_END)) {
            ItemStack rest = BlockEntityBehaviour.get(helper.getLevel(), helper.absolutePos(pos), DirectBeltInputBehaviour.TYPE)
                .handleInsertion(stack.copy(), Direction.UP, false);
            helper.assertTrue(rest.isEmpty(), "the belt refused " + stack);
        }
    }

    /** A 5x5 pool one block deep, and a pulley two blocks above its middle. */
    private static void placePulleyOverPool(GameTestHelper helper) {
        for (BlockPos pos : BlockPos.betweenClosed(1, 0, 1, 7, 1, 7)) {
            helper.setBlock(pos, Blocks.STONE);
        }
        for (BlockPos pos : BlockPos.betweenClosed(2, 1, 2, 6, 1, 6)) {
            helper.setBlock(pos, Blocks.WATER);
        }
        helper.setBlock(PULLEY, AllBlocks.HOSE_PULLEY.getDefaultState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        helper.setBlock(PULLEY.west(),
            AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
    }

    private static void pumpFrom(GameTestHelper helper, int tick, int start) {
        if (tick >= start) {
            helper.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, helper.absolutePos(PULLEY), null)
                .drain(1000, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private static boolean depotHolds(GameTestHelper helper, Item item) {
        return SpoutGameTests.depot(helper, BELT_START.west()).getHeldItem().is(item)
            || SpoutGameTests.depot(helper, BELT_END.east()).getHeldItem().is(item);
    }

    private static FluidTankBlockEntity tank(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockEntity(pos);
    }

    private static boolean lampLit(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos).getValue(BlockStateProperties.LIT);
    }

    private static List<ItemEntity> items(GameTestHelper helper, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(4),
            entity -> entity.getItem().is(item));
    }

    private static boolean isMarked(ItemEntity entity) {
        return ((FastDespawnBridge) entity).arcadiaPatchCreate$getDespawnDeadline() != FastDespawnBridge.NONE;
    }
}
