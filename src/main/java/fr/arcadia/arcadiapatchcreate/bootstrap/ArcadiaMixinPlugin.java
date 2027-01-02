package fr.arcadia.arcadiapatchcreate.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Keeps every optimization optional. Targets are inspected without loading them,
 * so an absent addon or an incompatible member layout disables the whole related
 * patch group before Mixin validates any {@code @Shadow} member.
 */
public final class ArcadiaMixinPlugin implements IMixinConfigPlugin {

    private static final String BLOCK_ENTITY_BEHAVIOUR =
        "com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour";
    private static final String FLUID_TRANSPORT = "com.simibubi.create.content.fluids.FluidTransportBehaviour";
    private static final String PIPE_CONNECTION = "com.simibubi.create.content.fluids.PipeConnection";
    private static final String SEPARATION_MANIFOLD =
        "com.simibubi.create.foundation.collision.ContinuousOBBCollider$ContinuousSeparationManifold";
    private static final String BELT_INVENTORY =
        "com.simibubi.create.content.kinetics.belt.transport.BeltInventory";
    private static final String GENERIC_ITEM_EMPTYING =
        "com.simibubi.create.content.fluids.transfer.GenericItemEmptying";
    private static final String ITEM_DRAIN = "com.simibubi.create.content.fluids.drain.ItemDrainBlockEntity";
    private static final String FILLING_BY_SPOUT = "com.simibubi.create.content.fluids.spout.FillingBySpout";
    private static final String FILLING_RECIPE = "com.simibubi.create.content.fluids.transfer.FillingRecipe";
    private static final String HEAT_CONTEXT = "com.xiaohunao.create_heat_js.common.HeatRecipeContext";
    private static final String CRAFTER_BLOCK =
        "com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlock";
    private static final String CRAFTER_BLOCK_ENTITY =
        "com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity";
    private static final String REDSTONE_LINK_BLOCK =
        "com.simibubi.create.content.redstone.link.RedstoneLinkBlock";
    private static final String REDSTONE_LINK_BLOCK_ENTITY =
        "com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity";
    private static final String CAPABILITY_PROVIDER =
        "com.simibubi.create.foundation.ICapabilityProvider$BlockCapabilityCacheProvider";
    private static final String FLUID_MANIPULATION =
        "com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour";
    private static final String FLUID_DRAINING =
        "com.simibubi.create.content.fluids.transfer.FluidDrainingBehaviour";
    private static final String FLUID_FILLING =
        "com.simibubi.create.content.fluids.transfer.FluidFillingBehaviour";

    private static final String FLUID_HANDLER_SOURCE =
        "com.simibubi.create.content.fluids.FlowSource$FluidHandler";
    private static final String FLUID_NETWORK = "com.simibubi.create.content.fluids.FluidNetwork";
    private static final String FACTORY_PANEL =
        "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour";
    private static final String FACTORY_PANEL_BLOCK_ENTITY =
        "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity";
    private static final String STRESS_GAUGE =
        "com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity";
    private static final String BLOCK_FOOD_CONVERSION =
        "dev.averageanime.block.type.display.BlockFoodConversion";
    private static final String FOOD_CONVERSION = "dev.averageanime.block.type.display.FoodConversion";

    // Fingerprint the exact implementations whose remaining bytecode is skipped or
    // whose result is reused. A future upstream build may keep every signature while
    // moving an anchor or adding a side effect; in that case the patch must fail open.
    private static final String BELT_INVENTORY_6_0_10_SHA256 =
        "e35a3f7ddd316e5901c1e57a0f2e5f00c4bf46dd296287096387591117b4c2ef";
    private static final String FLUID_TRANSPORT_6_0_10_SHA256 =
        "3833e0855760f46dd5576b82ed1a91e5ab683b1598756d340a0078768a408eea";
    private static final String PIPE_CONNECTION_6_0_10_SHA256 =
        "ad781981ba11ee2e5534cd803a0da72bb2199105a6df33cb9175591f467602a2";
    private static final String BLOCK_ENTITY_BEHAVIOUR_6_0_10_SHA256 =
        "2088a6dc96882f59f4df86430fe1c0f0bd277535ba282e341755f24060e162fc";
    private static final String GENERIC_ITEM_EMPTYING_6_0_10_SHA256 =
        "33818906eeac300f28c370a0861b403db41737d3252463c6104e813c11608a72";
    private static final String ITEM_DRAIN_6_0_10_SHA256 =
        "6792918ca2e21f5149abfb69fa18e342c5f65a7d31c98f26bb7356746a3a77ae";
    private static final String FILLING_BY_SPOUT_6_0_10_SHA256 =
        "a9d86fb2f439535fa5e8efc39b820a855ca2db0f6c9e2aa92691f0813745d221";
    private static final String FILLING_RECIPE_6_0_10_SHA256 =
        "aa5865ca3ea62f9c1bb69deb1007b4353cef9b87fefe9ef6291008aa2b13924e";
    private static final String HEAT_CONTEXT_0_0_6_SHA256 =
        "dc6c6212c5add4cc930ce140c51a4089649ab03e13e3a10f70ff7cca6365a891";
    private static final String CRAFTER_BLOCK_6_0_10_SHA256 =
        "4be7f4b26579904953e404257636dd85a3eecc2b8a01b6ff31afb490feb682eb";
    private static final String CRAFTER_BLOCK_ENTITY_6_0_10_SHA256 =
        "70f2a84a2223541342cc50ee28803fa24636d1f97027146eeb0e6002793e52f6";
    private static final String REDSTONE_LINK_BLOCK_6_0_10_SHA256 =
        "e6f761f516be32e05e429bcdc7b03b8c9931c762d289efafcac6e1abe43ca4f6";
    private static final String REDSTONE_LINK_BLOCK_ENTITY_6_0_10_SHA256 =
        "4b22e991c8c1c4bf091fee66fcf711890a1a5b30f65ebab08f816efb0600fd9b";
    private static final String CAPABILITY_PROVIDER_6_0_10_SHA256 =
        "83c5f5de93d2c2702f22f6f072dc9cf3ac7a705c12c34c1023224fe174e62bab";
    private static final String FLUID_MANIPULATION_6_0_10_SHA256 =
        "21bbd3e63fa4b25c43633af807a2d8f8b701535a5ed492ddad88dec0d78b7ae9";
    private static final String FLUID_DRAINING_6_0_10_SHA256 =
        "b3b11db74e2ce89f7b9a6f606574e5a74b4d2b78ca3de9483b19649efbb4660f";
    private static final String FLUID_FILLING_6_0_10_SHA256 =
        "e9bdb997632ff62e4f2d7fd6f18b7d409a1603b9066a272f30bf61dc44195b47";

    private static final String FLUID_HANDLER_SOURCE_6_0_10_SHA256 =
        "c464f51ba8bf5bea535078ad6f16b0d0ca6ef6e4406d64166adfccc4afdb249c";
    private static final String FLUID_NETWORK_6_0_10_SHA256 =
        "d6ba824383cbf396bb12866f92f023b964e37d86e215eec992f55fde56ef49d0";
    private static final String FACTORY_PANEL_6_0_10_SHA256 =
        "3bb7e0f86f47b6249b2cbd4e52b87000c79dd45d7d864ebc192bba7bffd84b19";
    private static final String FACTORY_PANEL_BLOCK_ENTITY_6_0_10_SHA256 =
        "da65871e2d9a29856beb9229d9897cee5a3b19d0181b4caf1ec0eb867ba3ffb3";
    private static final String STRESS_GAUGE_6_0_10_SHA256 =
        "002dad7be5e0527fbb5dc29f64239ab27513b2e534fbb4244ca724f6ad056765";
    private static final String BLOCK_FOOD_CONVERSION_3_2_0_SHA256 =
        "73d8f9d7330403f05d99c160cd1879719841248e5a5a4695588c124d93a3817c";
    private static final String FOOD_CONVERSION_3_2_0_SHA256 =
        "2ebc8faf1ecfa837836376f6394b89729d0021e7e3dd5637ef9b6e46dc6e4ed3";

    private static final Member GET_WORLD = new Member("getWorld", "()Lnet/minecraft/world/level/Level;");
    private static final Member GET_POS = new Member("getPos", "()Lnet/minecraft/core/BlockPos;");
    private static final Member TICK = new Member("tick", "()V");
    private static final Member REDSTONE_LINK_TICK = new Member(
        "tick",
        "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"
    );
    private static final Member CONTINUE_PROCESSING = new Member("continueProcessing", "()Z");
    private static final Member CAN_ITEM_BE_EMPTIED = new Member(
        "canItemBeEmptied",
        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;)Z"
    );
    private static final Member CAN_ITEM_BE_FILLED = new Member(
        "canItemBeFilled",
        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;)Z"
    );
    private static final Member EMPTY_ITEM = new Member(
        "emptyItem",
        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Z)Lnet/createmod/catnip/data/Pair;"
    );
    private static final Member HEAT_OF = new Member(
        "of",
        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/Recipe;)"
            + "Lcom/xiaohunao/create_heat_js/common/HeatRecipeContext;"
    );
    private static final Member HEAT_CONSTRUCTOR = new Member(
        "<init>",
        "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;)V"
    );

    private static final Invocation PROVIDED_FLUID = new Invocation(
        PIPE_CONNECTION,
        "getProvidedFluid",
        "()Lnet/neoforged/neoforge/fluids/FluidStack;"
    );
    private static final Invocation FIND_RECIPE = new Invocation(
        "com.simibubi.create.AllRecipeTypes",
        "find",
        "(Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;"
    );
    private static final Member FLUID_SEARCH = new Member(
        "search",
        "(Lnet/minecraft/world/level/material/Fluid;Ljava/util/List;Ljava/util/Set;"
            + "Ljava/util/function/BiConsumer;Z)Lnet/minecraft/world/level/material/Fluid;"
    );
    private static final Member DRAIN_VALIDATION = new Member("continueValidation", "()V");
    private static final Member FILL_VALIDATION =
        new Member("continueValidation", "(Lnet/minecraft/world/level/material/Fluid;)V");
    private static final Member TRY_DEPOSIT = new Member(
        "tryDeposit",
        "(Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/core/BlockPos;Z)Z"
    );
    private static final Member TRY_TRANSFORM = new Member(
        "tryTransform",
        "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/BlockPos;)Z"
    );
    private static final Member SOFT_RESET = new Member("softReset", "(Lnet/minecraft/core/BlockPos;)V");

    private static final Invocation CAN_EMPTY_INVOCATION = new Invocation(
        GENERIC_ITEM_EMPTYING,
        "canItemBeEmptied",
        CAN_ITEM_BE_EMPTIED.descriptor()
    );

    private static final ClassShape MISSING = new ClassShape(false, "", Set.of(), Set.of(), Map.of());
    private static final ClassShape UNREADABLE = new ClassShape(true, "", Set.of(), Set.of(), Map.of());
    private static final Map<String, ClassShape> SHAPES = new ConcurrentHashMap<>();

    @Override
    public void onLoad(String mixinPackage) {
        Mixins.registerErrorHandlerClass(MixinStatus.class.getName());
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        boolean accepted = isCompatible(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
        if (accepted) {
            MixinStatus.recordExpected(mixinClassName, targetClassName);
        }
        return accepted;
    }

    private static boolean isCompatible(String mixin) {
        return switch (mixin) {
            case "ContinuousSeparationManifoldAccessor", "MixinContinuousOBBCollider" ->
                isCollisionGuardTargetCompatible();
            case "MixinBeltInventory" -> isBeltTargetCompatible();
            case "MixinBlockEntityBehaviourBridge", "MixinFluidTransportBehaviourBridge",
                "MixinPipeConnectionBridge", "MixinFluidTransportBehaviour" -> isFluidTargetCompatible();
            case "MixinGenericItemEmptying", "MixinItemDrainBlockEntity" -> isItemDrainTargetCompatible();
            case "MixinFillingBySpout" -> isSpoutTargetCompatible();
            case "MixinHeatRecipeContext", "MixinRecipeManager" -> isHeatJsTargetCompatible();
            case "MixinFluidManipulationBehaviour", "MixinFluidDrainingBehaviour",
                "MixinFluidFillingBehaviour", "MixinLevelChunkSection" -> isHosePulleyTargetCompatible();
            case "MixinCreateBlockCapabilityCacheProvider" -> isCapabilityGuardTargetCompatible();
            case "MixinFluidHandlerSource", "MixinFluidNetwork" -> isCapabilityRecoveryTargetCompatible();
            case "MixinStressGaugeBlockEntity" -> isStressGaugeTargetCompatible();
            case "MixinBlockFoodConversion" -> isCreateFoodTargetCompatible();
            case "MixinFoodConversion" -> isCreateFoodRecipesTargetCompatible();
            case "MixinFactoryPanelBehaviour" -> isFactoryGaugeTargetCompatible();
            case "MixinRedstoneLinkBlock", "MixinRedstoneLinkBlockEntityBridge" ->
                isRedstoneLinkTargetCompatible();
            case "MixinMechanicalCrafterBlock", "MixinMechanicalCrafterBlockEntity" ->
                isCrafterSignalTargetCompatible();
            default -> true;
        };
    }

    /** The guard reads the manifold through its accessor, which needs both fields. */
    private static boolean isCollisionGuardTargetCompatible() {
        ClassShape manifold = shape(SEPARATION_MANIFOLD);
        return manifold.hasField(new Member("axis", "Lnet/minecraft/world/phys/Vec3;"))
            && manifold.hasField(new Member("normalAxis", "Lnet/minecraft/world/phys/Vec3;"));
    }

    public static boolean isBeltTargetCompatible() {
        ClassShape belt = shape(BELT_INVENTORY);
        return belt.hasFingerprint(BELT_INVENTORY_6_0_10_SHA256)
            && belt.hasField(new Member("items", "Ljava/util/List;"))
            && belt.hasMethod(TICK)
            && belt.hasInvocation(TICK, new Invocation("java.util.List", "iterator", "()Ljava/util/Iterator;"));
    }

    public static boolean isFluidTargetCompatible() {
        return shape(BLOCK_ENTITY_BEHAVIOUR).hasFingerprint(BLOCK_ENTITY_BEHAVIOUR_6_0_10_SHA256)
            && shape(FLUID_TRANSPORT).hasFingerprint(FLUID_TRANSPORT_6_0_10_SHA256)
            && shape(PIPE_CONNECTION).hasFingerprint(PIPE_CONNECTION_6_0_10_SHA256)
            && blockEntityBehaviourCompatible()
            && fluidBehaviourCompatible()
            && pipeConnectionCompatible()
            && shape(FLUID_TRANSPORT).hasInvocation(TICK, PROVIDED_FLUID);
    }

    public static boolean isItemDrainTargetCompatible() {
        ClassShape generic = shape(GENERIC_ITEM_EMPTYING);
        ClassShape drain = shape(ITEM_DRAIN);
        return generic.hasFingerprint(GENERIC_ITEM_EMPTYING_6_0_10_SHA256)
            && drain.hasFingerprint(ITEM_DRAIN_6_0_10_SHA256)
            && generic.hasMethod(CAN_ITEM_BE_EMPTIED)
            && generic.hasMethod(EMPTY_ITEM)
            && generic.hasInvocation(CAN_ITEM_BE_EMPTIED, FIND_RECIPE)
            && generic.hasInvocation(EMPTY_ITEM, FIND_RECIPE)
            && drain.hasMethod(CONTINUE_PROCESSING)
            && drain.hasInvocation(CONTINUE_PROCESSING, CAN_EMPTY_INVOCATION);
    }

    /**
     * The index is only equivalent while the lookup result is used as a yes or no, and while a
     * filling recipe matches on its first ingredient alone. Both classes are fingerprinted.
     */
    public static boolean isSpoutTargetCompatible() {
        ClassShape spout = shape(FILLING_BY_SPOUT);
        return spout.hasFingerprint(FILLING_BY_SPOUT_6_0_10_SHA256)
            && shape(FILLING_RECIPE).hasFingerprint(FILLING_RECIPE_6_0_10_SHA256)
            && spout.hasInvocation(CAN_ITEM_BE_FILLED, FIND_RECIPE);
    }

    public static boolean isHeatJsTargetCompatible() {
        ClassShape heat = shape(HEAT_CONTEXT);
        return heat.hasFingerprint(HEAT_CONTEXT_0_0_6_SHA256)
            && heat.hasMethod(HEAT_OF)
            && heat.hasMethod(HEAT_CONSTRUCTOR);
    }

    /**
     * The search is replaced as a whole and its checks are replayed from what they last read, so
     * the three classes are fingerprinted, along with the calls the replay stands in for.
     */
    public static boolean isHosePulleyTargetCompatible() {
        ClassShape manipulation = shape(FLUID_MANIPULATION);
        ClassShape draining = shape(FLUID_DRAINING);
        ClassShape filling = shape(FLUID_FILLING);
        return manipulation.hasFingerprint(FLUID_MANIPULATION_6_0_10_SHA256)
            && draining.hasFingerprint(FLUID_DRAINING_6_0_10_SHA256)
            && filling.hasFingerprint(FLUID_FILLING_6_0_10_SHA256)
            && manipulation.hasMethod(FLUID_SEARCH)
            && draining.hasField(new Member("validationFrontier", "Ljava/util/List;"))
            && draining.hasMethod(new Member("revalidate", "(Lnet/minecraft/core/BlockPos;)V"))
            && draining.hasMethod(SOFT_RESET)
            && draining.hasInvocation(DRAIN_VALIDATION, new Invocation(
                FLUID_DRAINING, FLUID_SEARCH.name(), FLUID_SEARCH.descriptor()))
            && filling.hasField(new Member("infinityCheckFrontier", "Ljava/util/List;"))
            && filling.hasInvocation(FILL_VALIDATION, new Invocation(
                FLUID_FILLING, FLUID_SEARCH.name(), FLUID_SEARCH.descriptor()))
            && filling.hasInvocation(TRY_DEPOSIT, new Invocation(
                FLUID_FILLING, SOFT_RESET.name(), SOFT_RESET.descriptor()));
    }

    /**
     * The cache is only sound while tick() reads the signal through hasNeighborSignal and the
     * block still forwards neighbour updates. Both classes are fingerprinted and both anchors
     * verified, so an upstream change disables the cache rather than silencing a redstone pulse.
     */
    public static boolean isCrafterSignalTargetCompatible() {
        ClassShape block = shape(CRAFTER_BLOCK);
        ClassShape entity = shape(CRAFTER_BLOCK_ENTITY);
        return block.hasFingerprint(CRAFTER_BLOCK_6_0_10_SHA256)
            && entity.hasFingerprint(CRAFTER_BLOCK_ENTITY_6_0_10_SHA256)
            && entity.hasField(new Member("wasPoweredBefore", "Z"))
            && entity.hasMethod(TICK)
            && entity.hasInvocation(TICK, new Invocation(
                "net.minecraft.world.level.Level", "hasNeighborSignal", "(Lnet/minecraft/core/BlockPos;)Z"))
            && block.hasMethod(new Member("neighborChanged",
                "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;"
                    + "Lnet/minecraft/core/BlockPos;Z)V"));
    }

    /**
     * Skipping the notification is only sound while tick() still calls blockUpdated after
     * recomputing the signal, and while the block entity still exposes the transmitted value.
     * Both classes are fingerprinted and both anchors verified.
     */
    public static boolean isRedstoneLinkTargetCompatible() {
        ClassShape block = shape(REDSTONE_LINK_BLOCK);
        ClassShape entity = shape(REDSTONE_LINK_BLOCK_ENTITY);
        return block.hasFingerprint(REDSTONE_LINK_BLOCK_6_0_10_SHA256)
            && entity.hasFingerprint(REDSTONE_LINK_BLOCK_ENTITY_6_0_10_SHA256)
            && entity.hasField(new Member("transmittedSignal", "I"))
            && block.hasMethod(REDSTONE_LINK_TICK)
            && block.hasInvocation(REDSTONE_LINK_TICK, new Invocation(
                "net.minecraft.server.level.ServerLevel", "blockUpdated",
                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;)V"));
    }

    /** Crash guard: only needs the method to exist, and the exact class it wraps. */
    public static boolean isCapabilityGuardTargetCompatible() {
        ClassShape provider = shape(CAPABILITY_PROVIDER);
        return provider.hasFingerprint(CAPABILITY_PROVIDER_6_0_10_SHA256)
            && provider.hasMethod(new Member("getCapability", "()Ljava/lang/Object;"));
    }

    /** Rebuilding a stale source is separate, so the crash guard survives a change in these classes. */
    private static boolean isCapabilityRecoveryTargetCompatible() {
        return isCapabilityGuardTargetCompatible()
            && shape(FLUID_HANDLER_SOURCE).hasFingerprint(FLUID_HANDLER_SOURCE_6_0_10_SHA256)
            && shape(FLUID_NETWORK).hasFingerprint(FLUID_NETWORK_6_0_10_SHA256);
    }

    public static boolean isStressGaugeTargetCompatible() {
        ClassShape gauge = shape(STRESS_GAUGE);
        return gauge.hasFingerprint(STRESS_GAUGE_6_0_10_SHA256)
            && gauge.hasInvocation(new Member("onSpeedChanged", "(F)V"), new Invocation(
                "com.simibubi.create.content.kinetics.KineticNetwork", "getSize", "()I"));
    }

    public static boolean isFactoryGaugeTargetCompatible() {
        return shape(FACTORY_PANEL).hasFingerprint(FACTORY_PANEL_6_0_10_SHA256)
            && shape(FACTORY_PANEL_BLOCK_ENTITY).hasFingerprint(FACTORY_PANEL_BLOCK_ENTITY_6_0_10_SHA256);
    }

    /**
     * Asking for the eligibility first is only equivalent while the recipe search changes nothing
     * and while both checks refuse the click the same way, so both classes are fingerprinted.
     */
    public static boolean isCreateFoodTargetCompatible() {
        ClassShape conversion = shape(BLOCK_FOOD_CONVERSION);
        return conversion.hasFingerprint(BLOCK_FOOD_CONVERSION_3_2_0_SHA256)
            && shape(FOOD_CONVERSION).hasFingerprint(FOOD_CONVERSION_3_2_0_SHA256)
            && conversion.hasMethod(new Member("isEligible",
                "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/item/ItemStack;Z)Z"))
            && conversion.hasInvocation(TRY_TRANSFORM, new Invocation(FOOD_CONVERSION, "resolve",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemStack;I)"
                    + "Ldev/averageanime/block/type/display/FoodConversion$Outcome;"));
    }

    /** An empty list is only the same answer while both searches ask for crafting recipes. */
    public static boolean isCreateFoodRecipesTargetCompatible() {
        return shape(FOOD_CONVERSION).hasFingerprint(FOOD_CONVERSION_3_2_0_SHA256);
    }

    /** Tells an addon that is not installed from one whose version is unknown. */
    public static boolean isPresent(String className) {
        return shape(className).present();
    }

    private static boolean blockEntityBehaviourCompatible() {
        ClassShape behaviour = shape(BLOCK_ENTITY_BEHAVIOUR);
        return behaviour.present() && behaviour.hasMethod(GET_WORLD) && behaviour.hasMethod(GET_POS);
    }

    private static boolean fluidBehaviourCompatible() {
        ClassShape behaviour = shape(FLUID_TRANSPORT);
        return behaviour.present()
            && behaviour.hasField(new Member("interfaces", "Ljava/util/Map;"))
            && behaviour.hasMethod(TICK);
    }

    private static boolean pipeConnectionCompatible() {
        ClassShape connection = shape(PIPE_CONNECTION);
        return connection.present()
            && connection.hasField(new Member("source", "Ljava/util/Optional;"))
            && connection.hasField(new Member("network", "Ljava/util/Optional;"))
            && connection.hasMethod(new Member("hasPressure", "()Z"))
            && connection.hasMethod(new Member("hasFlow", "()Z"))
            && connection.hasMethod(new Member(
                "determineSource",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"
            ));
    }

    private static ClassShape shape(String className) {
        return SHAPES.computeIfAbsent(className, ArcadiaMixinPlugin::readShape);
    }

    private static ClassShape readShape(String className) {
        String resource = className.replace('.', '/') + ".class";
        try (InputStream input = ArcadiaMixinPlugin.class.getClassLoader().getResourceAsStream(resource)) {
            if (input == null) {
                return MISSING;
            }
            byte[] classBytes = input.readAllBytes();
            ClassNode node = new ClassNode();
            new ClassReader(classBytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

            Set<Member> fields = new HashSet<>();
            node.fields.forEach(field -> fields.add(new Member(field.name, field.desc)));

            Set<Member> methods = new HashSet<>();
            Map<Member, Set<Invocation>> invocations = new HashMap<>();
            for (MethodNode method : node.methods) {
                Member member = new Member(method.name, method.desc);
                methods.add(member);
                Set<Invocation> methodInvocations = new HashSet<>();
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode methodInsn) {
                        methodInvocations.add(new Invocation(
                            methodInsn.owner.replace('/', '.'),
                            methodInsn.name,
                            methodInsn.desc
                        ));
                    }
                }
                invocations.put(member, Set.copyOf(methodInvocations));
            }
            return new ClassShape(
                true,
                sha256(classBytes),
                Set.copyOf(fields),
                Set.copyOf(methods),
                Map.copyOf(invocations)
            );
        } catch (IOException | RuntimeException | LinkageError unreadable) {
            return UNREADABLE;
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        MixinStatus.recordApplied(mixinClassName);
    }

    private record Member(String name, String descriptor) {
    }

    private record Invocation(String owner, String name, String descriptor) {
    }

    private record ClassShape(
        boolean present,
        String fingerprint,
        Set<Member> fields,
        Set<Member> methods,
        Map<Member, Set<Invocation>> invocations
    ) {

        private boolean hasFingerprint(String expected) {
            return present && fingerprint.equals(expected);
        }

        private boolean hasField(Member member) {
            return fields.contains(member);
        }

        private boolean hasMethod(Member member) {
            return methods.contains(member);
        }

        private boolean hasInvocation(Member method, Invocation invocation) {
            return invocations.getOrDefault(method, Set.of()).contains(invocation);
        }
    }
}
