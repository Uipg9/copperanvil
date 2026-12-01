package dev.brian.copperanvil.client;

import dev.brian.copperanvil.CopperAnvilBlock;
import dev.brian.copperanvil.Copperanvil;
import dev.brian.copperanvil.ModBlocks;
import dev.brian.copperanvil.WearPolicy;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * In-game check: place a copper anvil, open it with a real right-click, rename an item through
 * the anvil menu, and confirm the copper wear chain. Screenshots land in
 * {@code build\run\clientGameTest\screenshots}.
 */
public class CopperanvilClientGameTest implements FabricClientGameTest {
	private static final BlockPos ANVIL_POS = new BlockPos(3, 101, 6);
	private static final BlockPos FALL_LANDING = new BlockPos(6, 101, 1);
	private static final BlockPos LOOP_POS = new BlockPos(1, 101, 1);

	private static void expect(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		expect(FabricLoader.getInstance().isModLoaded(Copperanvil.MOD_ID), Copperanvil.MOD_ID + " is not loaded");

		context.waitForScreen(TitleScreen.class);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(100);

			// Wear chain: copper -> chipped -> damaged -> breaks, facing preserved; vanilla untouched.
			String chain = world.getServer().computeOnServer(server -> {
				BlockState copper = ModBlocks.COPPER_ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.EAST);
				BlockState chipped = AnvilBlock.damage(copper);
				if (chipped == null || !chipped.is(ModBlocks.CHIPPED_COPPER_ANVIL)) return "copper -> " + chipped;
				if (chipped.getValue(AnvilBlock.FACING) != Direction.EAST) return "facing lost";
				BlockState damaged = AnvilBlock.damage(chipped);
				if (damaged == null || !damaged.is(ModBlocks.DAMAGED_COPPER_ANVIL)) return "chipped -> " + damaged;
				if (AnvilBlock.damage(damaged) != null) return "damaged copper anvil should break";
				if (!AnvilBlock.damage(Blocks.ANVIL.defaultBlockState()).is(Blocks.CHIPPED_ANVIL)) return "vanilla changed";
				return null;
			});
			expect(chain == null, "wear chain: " + chain);

			world.getServer().runCommand("gamemode survival @p");
			world.getServer().runCommand("fill 0 100 0 8 100 8 stone");
			world.getServer().runCommand("fill 0 101 0 8 104 8 air");
			world.getServer().runCommand("setblock 3 101 6 copperanvil:copper_anvil[facing=east]");
			world.getServer().runCommand("tp @p 3.5 101 4.5 0 20");
			world.getServer().runCommand("xp add @p 30 levels");
			world.getServer().runCommand("item replace entity @p weapon.mainhand with minecraft:air");
			context.waitTicks(20);
			context.takeScreenshot("copper_anvil_world");

			// Open the menu with a real right-click (stillValid needs the block in #minecraft:anvil).
			context.getInput().lookAt(ANVIL_POS);
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitForScreen(AnvilScreen.class);

			// Put a diamond sword in the input slot, then rename it by typing into the screen's name box.
			String setup = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				if (!(player.containerMenu instanceof AnvilMenu menu)) return "server menu is " + player.containerMenu;
				if (!menu.stillValid(player)) return "menu not valid for copper anvil";
				menu.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.DIAMOND_SWORD));
				return null;
			});
			expect(setup == null, "setup: " + setup);
			context.waitTicks(10);
			for (int i = 0; i < "Diamond Sword".length(); i++) {
				context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
			}
			context.getInput().typeChars("Copper Blade");
			context.waitTicks(10);
			String rename = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				AnvilMenu menu = (AnvilMenu) player.containerMenu;
				ItemStack result = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
				if (!result.is(Items.DIAMOND_SWORD)) return "result was " + result;
				if (!"Copper Blade".equals(result.getHoverName().getString())) return "name was " + result.getHoverName().getString();
				if (menu.getCost() != 1) return "rename cost was " + menu.getCost();
				return null;
			});
			expect(rename == null, "rename: " + rename);
			context.waitTicks(5);
			context.takeScreenshot("copper_anvil_menu");

			// Wearing the anvil to chipped copper while the menu is open must not close the menu.
			world.getServer().runOnServer(server -> server.overworld().setBlock(ANVIL_POS,
				ModBlocks.CHIPPED_COPPER_ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.EAST), 3));
			context.waitTicks(5);
			String stillOpen = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				if (!(player.containerMenu instanceof AnvilMenu menu)) return "menu closed: " + player.containerMenu;
				if (!menu.stillValid(player)) return "menu not valid for chipped copper anvil";
				return null;
			});
			expect(stillOpen == null, "chipped while open: " + stillOpen);
			expect(context.computeOnClient(client -> client.gui.screen() instanceof AnvilScreen), "anvil screen closed after wear");
			context.setScreen(() -> null);
			context.waitTicks(5);

			// A copper anvil falling ~30 blocks lands as a copper stage (fall wear), never a vanilla anvil.
			world.getServer().runCommand("fill 6 101 1 6 135 1 air");
			world.getServer().runCommand("setblock 6 131 1 copperanvil:copper_anvil");
			context.waitTicks(100);
			String fall = world.getServer().computeOnServer(server -> {
				ServerLevel level = server.overworld();
				BlockState landed = level.getBlockState(FALL_LANDING);
				if (!(landed.getBlock() instanceof CopperAnvilBlock)) return "landed as " + landed;
				for (int y = 101; y <= 135; y++) {
					BlockState s = level.getBlockState(new BlockPos(6, y, 1));
					if (s.is(Blocks.ANVIL) || s.is(Blocks.CHIPPED_ANVIL) || s.is(Blocks.DAMAGED_ANVIL)) return "vanilla anvil at y=" + y;
				}
				return null;
			});
			expect(fall == null, "falling copper anvil: " + fall);

			// Every stage drops itself when mined with a pickaxe.
			String drops = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				ServerLevel level = server.overworld();
				for (WearPolicy.Stage stage : WearPolicy.Stage.values()) {
					BlockState state = ModBlocks.forStage(stage).defaultBlockState();
					List<ItemStack> list = Block.getDrops(state, level, LOOP_POS, null, player, new ItemStack(Items.IRON_PICKAXE));
					if (list.size() != 1 || !list.getFirst().is(state.getBlock().asItem()) || list.getFirst().getCount() != 1) {
						return stage.path() + " dropped " + list;
					}
				}
				return null;
			});
			expect(drops == null, "drops: " + drops);

			// Survival take-result loop: each rename costs 1 level and wears copper -> chipped -> damaged -> gone.
			String loop = world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				ServerLevel level = server.overworld();
				level.setBlock(LOOP_POS, ModBlocks.COPPER_ANVIL.defaultBlockState(), 3);
				player.giveExperienceLevels(1000);
				AnvilMenu menu = new AnvilMenu(0, player.getInventory(), ContainerLevelAccess.create(level, LOOP_POS));
				boolean sawChipped = false;
				boolean sawDamaged = false;
				for (int i = 0; i < 300; i++) {
					BlockState state = level.getBlockState(LOOP_POS);
					if (state.isAir()) {
						return sawChipped && sawDamaged ? null : "broke without passing every stage after " + i + " uses";
					}
					if (!(state.getBlock() instanceof CopperAnvilBlock)) return "anvil became " + state;
					sawChipped |= state.is(ModBlocks.CHIPPED_COPPER_ANVIL);
					sawDamaged |= state.is(ModBlocks.DAMAGED_COPPER_ANVIL);
					menu.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.DIAMOND_SWORD));
					menu.setItemName("Blade " + i);
					Slot result = menu.getSlot(AnvilMenu.RESULT_SLOT);
					if (!result.mayPickup(player)) return "cannot take result at use " + i + ", cost " + menu.getCost();
					int levels = player.experienceLevel;
					result.onTake(player, result.remove(1));
					if (player.experienceLevel != levels - 1) return "use " + i + " cost " + (levels - player.experienceLevel) + " levels";
				}
				return "anvil never broke in 300 uses";
			});
			expect(loop == null, "take-result loop: " + loop);
		}
	}
}
