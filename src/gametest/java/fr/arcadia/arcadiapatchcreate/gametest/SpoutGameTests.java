package fr.arcadia.arcadiapatchcreate.gametest;

import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.fluids.spout.FillingBySpout;
import com.simibubi.create.content.fluids.transfer.FillingRecipe;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.processing.recipe.StandardProcessingRecipe;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipeBuilder;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import fr.arcadia.arcadiapatchcreate.runtime.SpoutRecipeIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.crafting.CompoundIngredient;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.DifferenceIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The recipe index must never change an answer, whatever the recipes look like. */
@GameTestHolder(ArcadiaPatchCreate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpoutGameTests {

    private record Rig(Item item, int count, int water) {
    }

    private static final List<Rig> RIGS = List.of(
        new Rig(Items.BUCKET, 3, 3000),
        new Rig(Items.BUCKET, 1, 0),
        new Rig(Items.BUCKET, 1, 600),
        new Rig(Items.GLASS_BOTTLE, 1, 1000),
        new Rig(Items.STONE, 1, 1000),
        new Rig(Items.WATER_BUCKET, 1, 1000),
        new Rig(Items.APPLE, 1, 1000));

    @GameTest(template = "empty", batch = "spout_answers", timeoutTicks = 40)
    public static void spoutAnswersMatchCreate(GameTestHelper helper) {
        PatchScenario.resetSettings();
        assertSameAnswers(helper, "pack recipes");
        withRecipes(helper, trickyRecipes(), () -> assertSameAnswers(helper, "tags, custom ingredients, duplicates"));
        assertSameAnswers(helper, "recipes restored");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "spout_depot", timeoutTicks = 400)
    public static void spoutOverDepot(GameTestHelper helper) {
        new PatchScenario(helper, PatchModule.SPOUT, 130, () -> {
            for (int i = 0; i < RIGS.size(); i++) {
                Rig rig = RIGS.get(i);
                placeSpout(helper, new BlockPos(1 + i, 3, 4), rig.water());
                placeDepot(helper, new BlockPos(1 + i, 1, 4), new ItemStack(rig.item(), rig.count()));
            }
        }).mustHaveWorked(() -> PatchScenario.snapshot(helper).contains("minecraft:water_bucket\"}],Size")
            && depot(helper, new BlockPos(5, 1, 4)).getHeldItem().is(Items.STONE)
            && depot(helper, new BlockPos(4, 1, 4)).getHeldItem().is(Items.POTION)).run();
    }

    @GameTest(template = "empty", batch = "spout_belt", timeoutTicks = 700)
    public static void spoutOverBelt(GameTestHelper helper) {
        new PatchScenario(helper, PatchModule.SPOUT, 260, () -> {
            MachineGameTests.placeBelt(helper);
            placeSpout(helper, new BlockPos(4, 3, 2), 3000);
        }).onTick(tick -> {
            // The belt direction does not matter: one of the two ends is upstream of the spout.
            if (tick == 20) {
                MachineGameTests.putOnBelt(helper, new ItemStack(Items.BUCKET));
            } else if (tick == 120) {
                MachineGameTests.putOnBelt(helper, new ItemStack(Items.STONE));
            }
        }).mustHaveWorked(() -> PatchScenario.snapshot(helper).contains("minecraft:water_bucket")).run();
    }

    @GameTest(template = "empty", batch = "spout_assembly", timeoutTicks = 400)
    public static void spoutInSequencedAssembly(GameTestHelper helper) {
        RecipeHolder<?> built = new SequencedAssemblyRecipeBuilder(id("assembly"))
            .require(Items.IRON_INGOT)
            .transitionTo(Items.GOLD_NUGGET)
            .loops(2)
            .addStep(FillingRecipe::new, step -> step.require(SizedFluidIngredient.of(Fluids.WATER, 250)))
            .addOutput(Items.DIAMOND, 1)
            .build();
        // Create completes the steps of an assembly while it reads the recipe file.
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        RecipeHolder<?> assembly = new RecipeHolder<>(built.id(),
            Recipe.CODEC.parse(ops, Recipe.CODEC.encodeStart(ops, built.value()).getOrThrow()).getOrThrow());
        RecipeManager manager = helper.getLevel().getRecipeManager();
        List<RecipeHolder<?>> stock = List.copyOf(manager.getRecipes());
        BlockPos depot = new BlockPos(4, 1, 4);
        new PatchScenario(helper, PatchModule.SPOUT, 130, () -> {
            replaceRecipes(manager, plus(stock, List.of(assembly)));
            placeSpout(helper, depot.above(2), 1000);
            placeDepot(helper, depot, new ItemStack(Items.IRON_INGOT));
            // An assembly item never reaches the index: this neighbour does, with the same recipes.
            placeSpout(helper, depot.above(2).east(2), 1000);
            placeDepot(helper, depot.east(2), new ItemStack(Items.BUCKET));
        }).mustHaveWorked(() -> {
            boolean assembled = depot(helper, depot).getHeldItem().is(Items.DIAMOND);
            replaceRecipes(manager, stock);
            return assembled;
        }).run();
    }

    @GameTest(template = "empty", batch = "spout_reload", timeoutTicks = 1200)
    public static void spoutIndexFollowsReload(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerLevel level = helper.getLevel();
        ItemStack stone = new ItemStack(Items.STONE);
        MinecraftServer server = level.getServer();
        helper.assertFalse(FillingBySpout.canItemBeFilled(level, stone), "stone must not be fillable at first");
        replaceRecipes(level.getRecipeManager(),
            plus(level.getRecipeManager().getRecipes(), List.of(filling("stone", Ingredient.of(Items.STONE), Fluids.WATER))));
        helper.assertTrue(FillingBySpout.canItemBeFilled(level, stone), "a new recipe must be seen at once");
        long builds = PatchRuntime.getSpoutIndexBuilds();
        CompletableFuture<Void> reload = server.reloadResources(server.getPackRepository().getSelectedIds());
        helper.succeedWhen(() -> {
            helper.assertTrue(reload.isDone(), "still reloading");
            helper.assertFalse(reload.isCompletedExceptionally(), "reload failed");
            helper.assertFalse(FillingBySpout.canItemBeFilled(level, stone), "/reload must drop the recipe");
            helper.assertValueEqual(PatchRuntime.getSpoutIndexBuilds(), builds + 1, "index rebuilds");
        });
    }

    @GameTest(template = "empty", batch = "spout_failure", timeoutTicks = 40)
    public static void aFailingIndexStopsTheModuleOnly(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerLevel level = helper.getLevel();
        boolean[] broken = {false};
        Ingredient breaksOnce = Ingredient.fromValues(Stream.of(() -> {
            if (broken[0]) {
                broken[0] = false;
                throw new IllegalStateException("provoked by a game test");
            }
            return List.of(new ItemStack(Items.STONE));
        }));
        try {
            withRecipes(helper, List.of(filling("breaks_once", breaksOnce, Fluids.WATER)), () -> {
                broken[0] = true;
                helper.assertTrue(FillingBySpout.canItemBeFilled(level, new ItemStack(Items.STONE)),
                    "Create must answer when the index fails");
                helper.assertFalse(broken[0], "the index never read the recipe");
                helper.assertTrue(PatchModule.SPOUT.isStopped(), "the module must stop");
                long lookups = PatchRuntime.getSpoutLookups();
                PatchRuntime.setModuleEnabled(PatchModule.SPOUT, true);
                helper.assertTrue(FillingBySpout.canItemBeFilled(level, new ItemStack(Items.STONE)), "second answer");
                helper.assertValueEqual(PatchRuntime.getSpoutLookups(), lookups, "lookups of a stopped module");
                helper.assertTrue(PatchModule.BELT.isEffective(), "the other modules must keep running");
            });
        } finally {
            TestReflection.set(PatchModule.SPOUT, PatchModule.class, "stopped", false);
            PatchScenario.resetSettings();
        }
        helper.succeed();
    }

    private static void assertSameAnswers(GameTestHelper helper, String recipes) {
        ServerLevel level = helper.getLevel();
        List<ItemStack> stacks = everyStack();
        List<Boolean> answers = new ArrayList<>();
        List<Optional<?>> found = new ArrayList<>();
        PatchRuntime.setModuleEnabled(PatchModule.SPOUT, true);
        for (ItemStack stack : stacks) {
            answers.add(FillingBySpout.canItemBeFilled(level, stack));
            found.add(SpoutRecipeIndex.find(AllRecipeTypes.FILLING, new SingleRecipeInput(stack), level));
        }
        PatchRuntime.setModuleEnabled(PatchModule.SPOUT, false);
        int matches = 0;
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            Optional<?> original = AllRecipeTypes.FILLING.find(new SingleRecipeInput(stack), level);
            helper.assertValueEqual(answers.get(i), FillingBySpout.canItemBeFilled(level, stack), recipes + ", answer for " + stack);
            helper.assertValueEqual(found.get(i), original, recipes + ", recipe for " + stack);
            matches += original.isPresent() ? 1 : 0;
        }
        PatchRuntime.setModuleEnabled(PatchModule.SPOUT, true);
        helper.assertTrue(matches > 0 && matches < stacks.size(), recipes + ": the comparison proves nothing");
        ArcadiaPatchCreate.LOGGER.info("[GameTest] {}: {} stacks compared, {} with a recipe", recipes, stacks.size(), matches);
    }

    static List<ItemStack> everyStack() {
        List<ItemStack> stacks = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                stacks.add(new ItemStack(item));
                stacks.add(named(item));
            }
        }
        BuiltInRegistries.POTION.holders().forEach(potion -> stacks.add(PotionContents.createItemStack(Items.POTION, potion)));
        return stacks;
    }

    static ItemStack named(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("named"));
        return stack;
    }

    /** Order matters: a recipe that cannot be indexed sits before, between and after plain ones. */
    private static List<RecipeHolder<?>> trickyRecipes() {
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        recipes.add(filling("component", DataComponentIngredient.of(false, DataComponents.CUSTOM_NAME,
            Component.literal("named"), Items.APPLE, Items.IRON_SWORD), Fluids.WATER));
        recipes.add(filling("plain", Ingredient.of(Items.APPLE, Items.STONE), Fluids.WATER));
        recipes.add(filling("tag", Ingredient.of(ItemTags.PLANKS), Fluids.LAVA));
        recipes.add(filling("difference",
            DifferenceIngredient.of(Ingredient.of(ItemTags.LOGS), Ingredient.of(Items.OAK_LOG)), Fluids.LAVA));
        recipes.add(filling("empty_tag", Ingredient.of(TagKey.create(Registries.ITEM, id("nothing"))), Fluids.WATER));
        recipes.add(filling("compound",
            CompoundIngredient.of(Ingredient.of(Items.OAK_LOG), Ingredient.of(Items.APPLE)), Fluids.WATER));
        recipes.add(filling("duplicate", Ingredient.of(Items.STONE), Fluids.LAVA));
        // FastSuite takes over at 100 recipes of a type.
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).toList();
        for (int i = 0; i < 200; i++) {
            recipes.add(filling("bulk_" + i, Ingredient.of(items.get(i * 5)), Fluids.LAVA));
        }
        return recipes;
    }

    static void withRecipes(GameTestHelper helper, List<RecipeHolder<?>> added, Runnable check) {
        RecipeManager manager = helper.getLevel().getRecipeManager();
        List<RecipeHolder<?>> stock = List.copyOf(manager.getRecipes());
        replaceRecipes(manager, plus(added, stock));
        try {
            check.run();
        } finally {
            replaceRecipes(manager, stock);
        }
    }

    /** FastSuite copies the recipes once per manager and would keep answering with the previous ones. */
    private static void replaceRecipes(RecipeManager manager, List<RecipeHolder<?>> recipes) {
        manager.replaceRecipes(recipes);
        if (ModList.get().isLoaded("fastsuite")) {
            TestReflection.clearMap(manager, "cachedRecipeListMap");
        }
    }

    private static List<RecipeHolder<?>> plus(Iterable<RecipeHolder<?>> first, List<RecipeHolder<?>> second) {
        List<RecipeHolder<?>> all = new ArrayList<>();
        first.forEach(all::add);
        all.addAll(second);
        return all;
    }

    private static RecipeHolder<?> filling(String name, Ingredient ingredient, Fluid fluid) {
        return new RecipeHolder<>(id(name), new StandardProcessingRecipe.Builder<FillingRecipe>(FillingRecipe::new, id(name))
            .require(ingredient)
            .require(SizedFluidIngredient.of(fluid, 250))
            .output(Items.EMERALD)
            .build());
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("apc_gametest", path);
    }

    static void placeSpout(GameTestHelper helper, BlockPos pos, int water) {
        helper.setBlock(pos, AllBlocks.SPOUT.getDefaultState());
        if (water > 0) {
            SmartBlockEntity spout = helper.getBlockEntity(pos);
            spout.getBehaviour(SmartFluidTankBehaviour.TYPE).getPrimaryHandler()
                .fill(new FluidStack(Fluids.WATER, water), IFluidHandler.FluidAction.EXECUTE);
        }
    }

    static void placeDepot(GameTestHelper helper, BlockPos pos, ItemStack held) {
        helper.setBlock(pos, AllBlocks.DEPOT.getDefaultState());
        depot(helper, pos).setHeldItem(held);
    }

    static DepotBlockEntity depot(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockEntity(pos);
    }
}
