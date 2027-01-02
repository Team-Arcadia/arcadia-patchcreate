package fr.arcadia.arcadiapatchcreate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.deployer.DeployerBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.commons.io.FileUtils;

/** Create: Food must convert the same blocks, by hand and by deployer. Needs its jar in the mods folder. */
@GameTestHolder(ArcadiaPatchCreate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreateFoodGameTests {

    /** What recipe brings the two together: dip, craft, apply or serve. */
    private record Click(String kind, BlockState placed, Item held) {
    }

    private record Result(boolean converted, String after) {
    }

    private record Meeting(ItemStack placed, ItemStack held, int servings) {
    }

    private static final List<String> KINDS = List.of("dip", "craft", "apply", "serve");
    private static final BlockPos CLICKED = new BlockPos(4, 2, 4);

    @GameTestGenerator
    public static Collection<TestFunction> createFoodTests() {
        if (!ModList.get().isLoaded("createfood")) {
            ArcadiaPatchCreate.LOGGER.info("[GameTest] Create: Food is not installed, its tests are skipped");
            return List.of();
        }
        return List.of(
            test("handconversions", 40, CreateFoodGameTests::clicksConvertTheSameBlocks),
            test("deployerconversions", 400, helper -> deployersConvertTheSameBlocks(helper, PatchModule.CREATE_FOOD)),
            test("deployerrecipes", 400, helper -> deployersConvertTheSameBlocks(helper, PatchModule.CREATE_FOOD_RECIPES)),
            test("recipeanswers", 40, CreateFoodGameTests::recipesGiveTheSameOutcomes),
            test("changingrecipe", 40, CreateFoodGameTests::aRecipeThatChangesItsMindIsAskedEveryTime),
            test("recipereload", 1200, CreateFoodGameTests::conversionsFollowReload),
            test("recipefailure", 40, CreateFoodGameTests::aFailingIndexStopsTheModuleOnly));
    }

    private static TestFunction test(String name, int timeout, Consumer<GameTestHelper> body) {
        return new TestFunction("createfood_" + name, "createfoodgametests." + name,
            ArcadiaPatchCreate.MOD_ID + ":empty", timeout, 0, true, body);
    }

    private static void clicksConvertTheSameBlocks(GameTestHelper helper) {
        PatchScenario.resetSettings();
        List<Click> clicks = clicksFromRecipes(helper.getLevel());
        long skips = PatchRuntime.getCreateFoodSkips();
        long recipeSkips = PatchRuntime.getCreateFoodRecipeSkips();
        List<Result> patched = clickAll(helper, clicks);
        helper.assertTrue(PatchRuntime.getCreateFoodSkips() > skips, "no search was skipped");
        helper.assertTrue(PatchRuntime.getCreateFoodRecipeSkips() > recipeSkips, "the index was never used");
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD, false);
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD_RECIPES, false);
        List<Result> original = clickAll(helper, clicks);
        for (int i = 0; i < clicks.size(); i++) {
            helper.assertValueEqual(patched.get(i), original.get(i), "result of " + clicks.get(i));
        }
        for (String kind : KINDS) {
            List<Result> results = IntStream.range(0, clicks.size())
                .filter(i -> clicks.get(i).kind().equals(kind)).mapToObj(original::get).toList();
            long converted = results.stream().filter(Result::converted).count();
            ArcadiaPatchCreate.LOGGER.info("[GameTest] {}: {} clicks compared, {} conversions", kind, results.size(), converted);
            helper.assertTrue(converted > 0 && converted < results.size(), kind + ": the comparison proves nothing");
        }
        PatchScenario.clear(helper);
        PatchScenario.resetSettings();
        helper.succeed();
    }

    private static void deployersConvertTheSameBlocks(GameTestHelper helper, PatchModule module) {
        PatchScenario.resetSettings();
        List<Click> clicks = clicksFromRecipes(helper.getLevel());
        List<Result> results = clickAll(helper, clicks);
        Map<BlockPos, Click> chosen = new LinkedHashMap<>();
        for (int i = 0; i < KINDS.size(); i++) {
            String kind = KINDS.get(i);
            List<Click> converting = IntStream.range(0, clicks.size())
                .filter(c -> clicks.get(c).kind().equals(kind) && results.get(c).converted())
                .mapToObj(clicks::get).toList();
            chosen.put(new BlockPos(2 + i, 2, 2), converting.getFirst());
            chosen.put(new BlockPos(2 + i, 2, 6), converting.getLast());
        }
        BlockPos plain = new BlockPos(1, 2, 2);
        PatchScenario.clear(helper);
        new PatchScenario(helper, module, 150, () -> {
            placeMotor(helper, new BlockPos(0, 4, 2));
            placeMotor(helper, new BlockPos(1, 4, 6));
            placeClicked(helper, plain, new Click("none", Blocks.STONE.defaultBlockState(), Items.STICK));
            chosen.forEach((pos, click) -> placeClicked(helper, pos, click));
        }).mustHaveWorked(() -> helper.getBlockState(plain).is(Blocks.STONE) && chosen.entrySet().stream()
            .allMatch(entry -> helper.getBlockState(entry.getKey()) != entry.getValue().placed())).run();
    }

    private static void recipesGiveTheSameOutcomes(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerLevel level = helper.getLevel();
        List<Meeting> meetings = new ArrayList<>();
        for (Click click : clicksFromRecipes(level)) {
            ItemStack placed = new ItemStack(click.placed().getBlock());
            for (int servings : new int[] {1, 4, 8}) {
                meetings.add(new Meeting(placed, new ItemStack(click.held()), servings));
            }
        }
        assertSameOutcomes(helper, "pack recipes", meetings);

        List<Meeting> tricky = new ArrayList<>();
        for (ItemStack held : SpoutGameTests.everyStack()) {
            if (!BuiltInRegistries.ITEM.getKey(held.getItem()).getNamespace().equals("minecraft")) {
                continue;
            }
            tricky.add(new Meeting(new ItemStack(Items.CARROT), held, 3));
            tricky.add(new Meeting(SpoutGameTests.named(Items.OAK_PLANKS), held, 1));
        }
        SpoutGameTests.withRecipes(helper, trickyRecipes(),
            () -> assertSameOutcomes(helper, "tags, custom ingredients, blank cells, servings", tricky));
        PatchScenario.resetSettings();
        helper.succeed();
    }

    private static void aRecipeThatChangesItsMindIsAskedEveryTime(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerLevel level = helper.getLevel();
        boolean[] open = {false};
        CraftingRecipe moody = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.GOLD_BLOCK),
            NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.CARROT), Ingredient.of(Items.STICK))) {
            @Override
            public boolean matches(CraftingInput input, Level level) {
                return open[0] && super.matches(input, level);
            }
        };
        Meeting meeting = new Meeting(new ItemStack(Items.CARROT), new ItemStack(Items.STICK), 1);
        SpoutGameTests.withRecipes(helper, List.of(new RecipeHolder<>(SpoutGameTests.id("moody"), moody)), () -> {
            String closed = outcome(level, meeting);
            open[0] = true;
            helper.assertTrue(outcome(level, meeting).contains("gold_block"), "the recipe opened");
            open[0] = false;
            helper.assertValueEqual(outcome(level, meeting), closed, "outcome of a closed recipe");
        });
        helper.succeed();
    }

    private static void conversionsFollowReload(GameTestHelper helper) {
        PatchScenario.resetSettings();
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("apc_gametest");
        List<Click> clicks = List.of(new Click("craft", Blocks.CARROTS.defaultBlockState(), Items.STICK));
        // A run that failed halfway leaves its pack in the world.
        deletePack(pack);
        var reload = new AtomicReference<>(reload(server));
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(reload.get().isDone(), "still reloading"))
            .thenExecute(() -> {
                helper.assertFalse(clickAll(helper, clicks).getFirst().converted(), "no recipe yet");
                writePack(pack);
                reload.set(reload(server));
            })
            .thenWaitUntil(() -> helper.assertTrue(reload.get().isDone(), "still reloading"))
            .thenExecute(() -> {
                helper.assertTrue(clickAll(helper, clicks).getFirst().after().contains("gold_block"),
                    "the added recipe must convert the block");
                deletePack(pack);
                reload.set(reload(server));
            })
            .thenWaitUntil(() -> helper.assertTrue(reload.get().isDone(), "still reloading"))
            .thenExecute(() -> {
                helper.assertFalse(clickAll(helper, clicks).getFirst().converted(), "the recipe is gone");
                PatchScenario.clear(helper);
            })
            .thenSucceed();
    }

    private static void aFailingIndexStopsTheModuleOnly(GameTestHelper helper) {
        PatchScenario.resetSettings();
        ServerLevel level = helper.getLevel();
        boolean[] broken = {false};
        Ingredient breaksOnce = Ingredient.fromValues(Stream.of(() -> {
            if (broken[0]) {
                broken[0] = false;
                throw new IllegalStateException("provoked by a game test");
            }
            return List.of(new ItemStack(Items.STICK));
        }));
        Meeting meeting = new Meeting(new ItemStack(Items.CARROT), new ItemStack(Items.STICK), 1);
        try {
            SpoutGameTests.withRecipes(helper, List.of(shapeless("breaks_once", Ingredient.of(Items.CARROT), breaksOnce)), () -> {
                broken[0] = true;
                helper.assertTrue(outcome(level, meeting).contains("gold_block"), "Create: Food must answer when the index fails");
                helper.assertFalse(broken[0], "the index never read the recipe");
                helper.assertTrue(PatchModule.CREATE_FOOD_RECIPES.isStopped(), "the module must stop");
                long skips = PatchRuntime.getCreateFoodRecipeSkips();
                PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD_RECIPES, true);
                outcome(level, new Meeting(new ItemStack(Items.CARROT), new ItemStack(Items.STONE), 1));
                helper.assertValueEqual(PatchRuntime.getCreateFoodRecipeSkips(), skips, "searches skipped by a stopped module");
                helper.assertTrue(PatchModule.CREATE_FOOD.isEffective(), "the other modules must keep running");
            });
        } finally {
            TestReflection.set(PatchModule.CREATE_FOOD_RECIPES, PatchModule.class, "stopped", false);
            PatchScenario.resetSettings();
        }
        helper.succeed();
    }

    private static void assertSameOutcomes(GameTestHelper helper, String recipes, List<Meeting> meetings) {
        ServerLevel level = helper.getLevel();
        long skips = PatchRuntime.getCreateFoodRecipeSkips();
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD_RECIPES, true);
        List<String> patched = meetings.stream().map(meeting -> outcome(level, meeting)).toList();
        helper.assertTrue(PatchRuntime.getCreateFoodRecipeSkips() > skips, recipes + ": the index was never used");
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD_RECIPES, false);
        int found = 0;
        for (int i = 0; i < meetings.size(); i++) {
            String original = outcome(level, meetings.get(i));
            helper.assertValueEqual(patched.get(i), original, recipes + ", outcome of " + meetings.get(i));
            found += original.equals("null") ? 0 : 1;
        }
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD_RECIPES, true);
        helper.assertTrue(found > 0 && found < meetings.size(), recipes + ": the comparison proves nothing");
        ArcadiaPatchCreate.LOGGER.info("[GameTest] {}: {} searches compared, {} with an outcome", recipes, meetings.size(), found);
    }

    /** What Create: Food finds for a food and a held item, components included. */
    private static String outcome(ServerLevel level, Meeting meeting) {
        level.getRandom().setSeed(0);
        try {
            Object outcome = Class.forName("dev.averageanime.block.type.display.FoodConversion")
                .getMethod("resolve", Level.class, ItemStack.class, ItemStack.class, int.class)
                .invoke(null, level, meeting.placed(), meeting.held(), meeting.servings());
            if (outcome == null) {
                return "null";
            }
            StringBuilder text = new StringBuilder();
            for (RecordComponent component : outcome.getClass().getRecordComponents()) {
                Object value = component.getAccessor().invoke(outcome);
                List<?> values = value instanceof List<?> list ? list : List.of(value);
                values.forEach(entry -> text.append(entry instanceof ItemStack stack
                    ? stack.saveOptional(level.registryAccess()) : entry).append(' '));
            }
            return text.toString();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static List<RecipeHolder<?>> trickyRecipes() {
        Ingredient carrot = Ingredient.of(Items.CARROT);
        Ingredient namedApple = DataComponentIngredient.of(false, DataComponents.CUSTOM_NAME,
            Component.literal("named"), Items.APPLE);
        return List.of(
            shapeless("custom_and_plain", carrot, namedApple),
            shapeless("custom_only", DataComponentIngredient.of(false, DataComponents.CUSTOM_NAME,
                Component.literal("named"), Items.OAK_PLANKS), namedApple),
            shapeless("tags", Ingredient.of(ItemTags.PLANKS), Ingredient.of(ItemTags.LOGS)),
            shapeless("empty_tag", carrot, Ingredient.of(TagKey.create(Registries.ITEM, SpoutGameTests.id("nothing")))),
            shapeless("three_servings", carrot, carrot, carrot, Ingredient.of(Items.BOWL)),
            shaped("held_first", Map.of('a', Ingredient.of(Items.DIRT), 'b', carrot), "ab"),
            shaped("blank_cell", Map.of('a', carrot, 'b', Ingredient.of(Items.SAND)), "a b"),
            shaped("column", Map.of('a', carrot, 'b', Ingredient.of(Items.GRAVEL)), "a", "b"));
    }

    private static RecipeHolder<?> shapeless(String name, Ingredient... ingredients) {
        return new RecipeHolder<>(SpoutGameTests.id(name), new ShapelessRecipe("", CraftingBookCategory.MISC,
            new ItemStack(Items.GOLD_BLOCK), NonNullList.of(Ingredient.EMPTY, ingredients)));
    }

    private static RecipeHolder<?> shaped(String name, Map<Character, Ingredient> key, String... pattern) {
        return new RecipeHolder<>(SpoutGameTests.id(name), new ShapedRecipe("", CraftingBookCategory.MISC,
            ShapedRecipePattern.of(key, pattern), new ItemStack(Items.GOLD_BLOCK)));
    }

    private static CompletableFuture<Void> reload(MinecraftServer server) {
        server.getPackRepository().reload();
        List<String> packs = new ArrayList<>(server.getPackRepository().getSelectedIds());
        if (server.getPackRepository().isAvailable("file/apc_gametest")) {
            packs.add("file/apc_gametest");
        }
        return server.reloadResources(packs);
    }

    private static void writePack(Path pack) {
        try {
            Path recipes = Files.createDirectories(pack.resolve("data/apc_gametest/recipe"));
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"game test\"}}");
            Files.writeString(recipes.resolve("golden_carrots.json"), """
                {"type": "minecraft:crafting_shapeless",
                 "ingredients": [{"item": "minecraft:carrot"}, {"item": "minecraft:stick"}],
                 "result": {"id": "minecraft:gold_block"}}
                """);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void deletePack(Path pack) {
        try {
            FileUtils.deleteDirectory(pack.toFile());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void placeMotor(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, AllBlocks.CREATIVE_MOTOR.getDefaultState()
            .setValue(CreativeMotorBlock.FACING, Direction.EAST));
    }

    private static void placeClicked(GameTestHelper helper, BlockPos pos, Click click) {
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, click.placed());
        placeDeployer(helper, pos.above(2), new ItemStack(click.held(), 2));
    }

    private static void placeDeployer(GameTestHelper helper, BlockPos pos, ItemStack held) {
        helper.setBlock(pos, AllBlocks.DEPLOYER.getDefaultState()
            .setValue(DeployerBlock.FACING, Direction.DOWN)
            .setValue(DeployerBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        var registries = helper.getLevel().registryAccess();
        CompoundTag slot = (CompoundTag) held.save(registries);
        slot.putByte("Slot", (byte) 0);
        ListTag inventory = new ListTag();
        inventory.add(slot);
        CompoundTag saved = new CompoundTag();
        saved.put("Inventory", inventory);
        saved.putString("Mode", "USE");
        saved.putString("State", "WAITING");
        helper.getBlockEntity(pos).loadCustomOnly(saved, registries);
    }

    /** Every pair of a placeable item and another one that some recipe of the pack brings together. */
    private static List<Click> clicksFromRecipes(ServerLevel level) {
        Set<Click> clicks = new LinkedHashSet<>();
        RecipeType<?> emptying = AllRecipeTypes.EMPTYING.getType();
        RecipeType<?> filling = AllRecipeTypes.FILLING.getType();
        RecipeType<?> deploying = AllRecipeTypes.DEPLOYING.getType();
        List<Item> full = new ArrayList<>(List.of(Items.WATER_BUCKET, Items.MILK_BUCKET, Items.LAVA_BUCKET));
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            if (holder.value().getType() == emptying) {
                full.addAll(firstItems(holder.value().getIngredients().getFirst()));
            }
        }
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            RecipeType<?> type = holder.value().getType();
            List<Ingredient> ingredients = holder.value().getIngredients().stream().filter(i -> !i.isEmpty()).toList();
            if (type == filling) {
                // The held fluid must match: a few containers are enough to hit and to miss.
                for (int i = 0; i < full.size(); i += 5) {
                    add(clicks, "dip", firstItems(ingredients.getFirst()), List.of(full.get(i)));
                }
            } else if ((type == RecipeType.CRAFTING || type == deploying) && ingredients.size() == 2) {
                String kind = type == deploying ? "apply" : "craft";
                add(clicks, kind, firstItems(ingredients.get(0)), firstItems(ingredients.get(1)));
                add(clicks, kind, firstItems(ingredients.get(1)), firstItems(ingredients.get(0)));
            } else if (type == RecipeType.CRAFTING) {
                // Several servings of a food and one other item.
                List<Item> distinct = ingredients.stream().map(CreateFoodGameTests::firstItems)
                    .filter(items -> !items.isEmpty()).map(List::getFirst).distinct().toList();
                if (distinct.size() == 2) {
                    add(clicks, "craft", distinct.subList(0, 1), distinct.subList(1, 2));
                    add(clicks, "craft", distinct.subList(1, 2), distinct.subList(0, 1));
                }
            }
        }
        addServings(clicks);
        return List.copyOf(clicks);
    }

    private static List<Item> firstItems(Ingredient ingredient) {
        return Arrays.stream(ingredient.getItems()).limit(2).map(ItemStack::getItem).toList();
    }

    private static void add(Set<Click> clicks, String kind, List<Item> placed, List<Item> held) {
        for (Item item : placed) {
            if (item instanceof BlockItem block) {
                held.forEach(other -> clicks.add(new Click(kind, block.getBlock().defaultBlockState(), other)));
            }
        }
    }

    /** Full display blocks of Create: Food, clicked with what the recipes bring to their food. */
    private static void addServings(Set<Click> clicks) {
        Map<Item, Set<Item>> heldByFood = new HashMap<>();
        for (Click click : clicks) {
            heldByFood.computeIfAbsent(click.placed().getBlock().asItem(), food -> new LinkedHashSet<>()).add(click.held());
        }
        Class<?> foodBlock;
        try {
            foodBlock = Class.forName("dev.averageanime.block.type.display.FoodBlock");
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException(exception);
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            if (foodBlock.isInstance(block)) {
                var servings = (IntegerProperty) block.getStateDefinition().getProperty("stack_size");
                BlockState full = block.defaultBlockState().setValue(servings, Collections.max(servings.getPossibleValues()));
                Item food = ((Supplier<?>) TestReflection.get(block, "displayItem")).get() instanceof Item item ? item : Items.AIR;
                heldByFood.getOrDefault(food, Set.of()).stream().limit(4)
                    .forEach(held -> clicks.add(new Click("serve", full, held)));
            }
        }
    }

    private static List<Result> clickAll(GameTestHelper helper, List<Click> clicks) {
        PatchScenario.clear(helper);
        helper.setBlock(CLICKED.below(), Blocks.STONE);
        return clicks.stream().map(click -> click(helper, click)).toList();
    }

    /** The event that a right click and a deployer both start with, then the block itself. */
    private static Result click(GameTestHelper helper, Click click) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(CLICKED);
        level.setBlock(pos, click.placed(), Block.UPDATE_CLIENTS);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(click.held(), 2));
        level.getRandom().setSeed(BuiltInRegistries.ITEM.getId(click.held()));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var event = NeoForge.EVENT_BUS.post(new UseItemOnBlockEvent(
            new UseOnContext(player, InteractionHand.MAIN_HAND, hit), UseItemOnBlockEvent.UsePhase.BLOCK));
        boolean converted = event.isCanceled();
        if (!converted && click.kind().equals("serve")) {
            converted = click.placed().useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit)
                == ItemInteractionResult.SUCCESS;
        }
        String after = level.getBlockState(pos) + " " + player.getInventory().save(new ListTag());
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        return new Result(converted, after);
    }
}
