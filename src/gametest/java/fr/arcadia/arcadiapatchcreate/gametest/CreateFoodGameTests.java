package fr.arcadia.arcadiapatchcreate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.deployer.DeployerBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Create: Food must convert the same blocks, by hand and by deployer. Needs its jar in the mods folder. */
@GameTestHolder(ArcadiaPatchCreate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreateFoodGameTests {

    private record Click(Block placed, Item held) {
    }

    private record Result(boolean converted, String after) {
    }

    private static final BlockPos CLICKED = new BlockPos(4, 2, 4);

    @GameTestGenerator
    public static Collection<TestFunction> createFoodTests() {
        if (!ModList.get().isLoaded("createfood")) {
            ArcadiaPatchCreate.LOGGER.info("[GameTest] Create: Food is not installed, its tests are skipped");
            return List.of();
        }
        return List.of(
            test("handconversions", 40, CreateFoodGameTests::clicksConvertTheSameBlocks),
            test("deployerconversions", 400, CreateFoodGameTests::deployersConvertTheSameBlocks));
    }

    private static TestFunction test(String name, int timeout, Consumer<GameTestHelper> body) {
        return new TestFunction("createfood_" + name, "createfoodgametests." + name,
            ArcadiaPatchCreate.MOD_ID + ":empty", timeout, 0, true, body);
    }

    private static void clicksConvertTheSameBlocks(GameTestHelper helper) {
        PatchScenario.resetSettings();
        List<Click> clicks = clicksFromRecipes(helper.getLevel());
        long skips = PatchRuntime.getCreateFoodSkips();
        List<Result> patched = clickAll(helper, clicks);
        helper.assertTrue(PatchRuntime.getCreateFoodSkips() > skips, "no search was skipped");
        PatchRuntime.setModuleEnabled(PatchModule.CREATE_FOOD, false);
        List<Result> original = clickAll(helper, clicks);
        for (int i = 0; i < clicks.size(); i++) {
            helper.assertValueEqual(patched.get(i), original.get(i), "result of " + clicks.get(i));
        }
        long converted = original.stream().filter(Result::converted).count();
        helper.assertTrue(converted > 0 && converted < clicks.size(), "the comparison proves nothing");
        ArcadiaPatchCreate.LOGGER.info("[GameTest] {} clicks compared, {} conversions", clicks.size(), converted);
        PatchScenario.clear(helper);
        PatchScenario.resetSettings();
        helper.succeed();
    }

    private static void deployersConvertTheSameBlocks(GameTestHelper helper) {
        PatchScenario.resetSettings();
        List<Click> clicks = clicksFromRecipes(helper.getLevel());
        List<Result> results = clickAll(helper, clicks);
        List<Click> converting = new ArrayList<>();
        for (int i = 0; i < clicks.size(); i++) {
            if (results.get(i).converted()) {
                converting.add(clicks.get(i));
            }
        }
        helper.assertTrue(converting.size() >= 6, "too few conversions to test");
        List<Click> chosen = new ArrayList<>(List.of(new Click(Blocks.STONE, Items.STICK)));
        for (int i = 0; i < 6; i++) {
            chosen.add(converting.get(i * (converting.size() - 1) / 5));
        }
        PatchScenario.clear(helper);
        new PatchScenario(helper, PatchModule.CREATE_FOOD, 150, () -> {
            helper.setBlock(new BlockPos(0, 4, 4), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
            for (int i = 0; i < chosen.size(); i++) {
                BlockPos clicked = new BlockPos(1 + i, 2, 4);
                helper.setBlock(clicked.below(), Blocks.STONE);
                helper.setBlock(clicked, chosen.get(i).placed());
                placeDeployer(helper, clicked.above(2), new ItemStack(chosen.get(i).held(), 2));
            }
        }).mustHaveWorked(() -> {
            for (int i = 1; i < chosen.size(); i++) {
                if (helper.getBlockState(new BlockPos(1 + i, 2, 4)).is(chosen.get(i).placed())) {
                    return false;
                }
            }
            return helper.getBlockState(new BlockPos(1, 2, 4)).is(Blocks.STONE);
        }).run();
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
                    add(clicks, firstItems(ingredients.getFirst()), List.of(full.get(i)));
                }
            } else if ((type == RecipeType.CRAFTING || type == deploying) && ingredients.size() == 2) {
                add(clicks, firstItems(ingredients.get(0)), firstItems(ingredients.get(1)));
                add(clicks, firstItems(ingredients.get(1)), firstItems(ingredients.get(0)));
            }
        }
        return List.copyOf(clicks);
    }

    private static List<Item> firstItems(Ingredient ingredient) {
        return Arrays.stream(ingredient.getItems()).limit(2).map(ItemStack::getItem).toList();
    }

    private static void add(Set<Click> clicks, List<Item> placed, List<Item> held) {
        for (Item item : placed) {
            if (item instanceof BlockItem block) {
                held.forEach(other -> clicks.add(new Click(block.getBlock(), other)));
            }
        }
    }

    private static List<Result> clickAll(GameTestHelper helper, List<Click> clicks) {
        PatchScenario.clear(helper);
        helper.setBlock(CLICKED.below(), Blocks.STONE);
        return clicks.stream().map(click -> click(helper, click)).toList();
    }

    /** Posts the event that a right click and a deployer both start with. */
    private static Result click(GameTestHelper helper, Click click) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(CLICKED);
        level.setBlock(pos, click.placed().defaultBlockState(), Block.UPDATE_CLIENTS);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(click.held(), 2));
        level.getRandom().setSeed(BuiltInRegistries.ITEM.getId(click.held()));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var event = NeoForge.EVENT_BUS.post(new UseItemOnBlockEvent(
            new UseOnContext(player, InteractionHand.MAIN_HAND, hit), UseItemOnBlockEvent.UsePhase.BLOCK));
        String after = level.getBlockState(pos) + " " + player.getInventory().save(new ListTag());
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        return new Result(event.isCanceled(), after);
    }
}
