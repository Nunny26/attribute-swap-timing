package dev.swaptiming.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.swaptiming.gametest.mixin.GuiAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Plays each kind of swap in a real client and compares the message with what the server did. */
public class SwapTimingGameTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("swap-gametest");

	private static final int TOTEM = 0;
	private static final int MACE = 1;
	private static final int SPEAR = 2;
	private static final int SWORD = 3;
	private static final int LUNGE_SPEAR = 4;

	private static final double HAND_SPEED = 4.0;
	private static final double MACE_SPEED = 0.6;

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestServerContext server;
	private volatile ServerHit serverHit;

	private record ServerHit(Item weapon, double attackSpeed) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide()) {
				serverHit = new ServerHit(player.getMainHandItem().getItem(), player.getAttributeValue(Attributes.ATTACK_SPEED));
			}

			return InteractionResult.PASS;
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			setUp();

			// The server used the hand's attributes with the mace, so these are real attribute swaps.
			check("key and attack in the same tick", TOTEM, "Perfect Swap (0 ticks", Items.MACE, HAND_SPEED, () -> {
				tap(hotbar(MACE));
				tap(attack());
				context.waitTick();
			});
			context.takeScreenshot("perfect-swap");
			check("key one tick before the attack", TOTEM, "Perfect Swap (0 ticks", Items.MACE, HAND_SPEED, () -> {
				tapAndTick(hotbar(MACE));
				tapAndTick(attack());
			});
			check("scroll and attack in the same tick", TOTEM, "Perfect Swap (0 ticks", Items.MACE, HAND_SPEED, () -> {
				context.getInput().scroll(-1);
				tapAndTick(attack());
			});

			// Too early: the server already switched to the mace's attributes.
			check("key two ticks before the attack", TOTEM, "Too Early (-1 tick /", Items.MACE, MACE_SPEED, () -> {
				tapAndTick(hotbar(MACE));
				context.waitTick();
				tapAndTick(attack());
			});
			check("scroll one tick before the attack", TOTEM, "Too Early (-1 tick /", Items.MACE, MACE_SPEED, () -> {
				context.getInput().scroll(-1);
				context.waitTick();
				tapAndTick(attack());
			});

			// Too slow: the server saw a hit with the totem.
			check("key one tick after the attack", TOTEM, "Too Slow (+1 tick /", Items.TOTEM_OF_UNDYING, HAND_SPEED, () -> {
				tapAndTick(attack());
				tapAndTick(hotbar(MACE));
			});
			check("key two ticks after the attack", TOTEM, "Too Slow (+2 ticks /", Items.TOTEM_OF_UNDYING, HAND_SPEED, () -> {
				tapAndTick(attack());
				context.waitTick();
				tapAndTick(hotbar(MACE));
			});
			context.takeScreenshot("too-slow");
			check("scroll right after the attack", TOTEM, "Too Slow (+1 tick /", Items.TOTEM_OF_UNDYING, HAND_SPEED, () -> {
				tapAndTick(attack());
				context.getInput().scroll(-1);
				context.waitTick();
			});

			// Spears send a stab packet, which does not fire the attack event.
			check("spear in the same tick", TOTEM, "Perfect Swap (0 ticks", null, 0, () -> {
				tap(hotbar(SPEAR));
				tapAndTick(attack());
			});
			check("spear one tick before the attack", TOTEM, "Too Early (-1 tick /", null, 0, () -> {
				tapAndTick(hotbar(SPEAR));
				tapAndTick(attack());
			});

			check("slow source item", SWORD, "", Items.MACE, 1.6, () -> {
				tap(hotbar(MACE));
				tapAndTick(attack());
			});
			check("weapon to totem", MACE, "", Items.TOTEM_OF_UNDYING, MACE_SPEED, () -> {
				tap(hotbar(TOTEM));
				tapAndTick(attack());
			});
			check("outside the 200ms window", TOTEM, "", Items.TOTEM_OF_UNDYING, HAND_SPEED, () -> {
				tapAndTick(attack());
				context.waitTicks(8);
				tapAndTick(hotbar(MACE));
			});

			check("sword hit, then a lunge spear", SWORD, "", Items.IRON_SWORD, 1.6, () -> {
				tapAndTick(attack());
				tapAndTick(hotbar(LUNGE_SPEAR));
			});

			checkToggle();

			server.runCommand("kill @e[type=iron_golem]");
			context.waitTicks(30);
			check("attack that hits nothing", TOTEM, "", null, 0, () -> {
				tap(hotbar(MACE));
				tapAndTick(attack());
			});
			check("missed attack, then mace", TOTEM, "", null, 0, () -> {
				tapAndTick(attack());
				tapAndTick(hotbar(MACE));
			});
			check("spear without lunge that hits nothing", TOTEM, "", null, 0, () -> {
				tap(hotbar(SPEAR));
				tapAndTick(attack());
			});

			checkLunge();
		}

		if (!failures.isEmpty()) {
			throw new AssertionError(failures.size() + " failed:\n" + String.join("\n", failures));
		}
	}

	private void setUp() {
		server.runCommand("gamemode survival @a");
		server.runCommand("tp @a 0.5 -60 0.5 0 0");
		server.runCommand("item replace entity @a hotbar.0 with totem_of_undying");
		server.runCommand("item replace entity @a hotbar.1 with mace");
		server.runCommand("item replace entity @a hotbar.2 with iron_spear");
		server.runCommand("item replace entity @a hotbar.3 with iron_sword");
		server.runCommand("item replace entity @a hotbar.4 with iron_spear[enchantments={lunge:3}]");
		// Each lunge costs 3 food, and none happens at 6 or below.
		server.runCommand("effect give @a saturation infinite 255 true");
		server.runCommand("summon iron_golem 0.5 -60 3.7 {NoAI:1b,Health:1000f,attributes:[{id:\"max_health\",base:1000}]}");
		context.waitTicks(40);
	}

	/** Nothing is in reach here. The spear loses 1 durability per lunge, so its damage counts them. */
	private void checkLunge() {
		checkLunge("totem to lunge spear in the same tick", TOTEM, "Perfect Lunge Swap (0 ticks /", 1, this::lungeSwap);
		context.takeScreenshot("perfect-lunge");
		checkLunge("sword to lunge spear by scrolling", SWORD, "Perfect Lunge Swap (0 ticks /", 1, () -> {
			context.getInput().scroll(-1);
			tapAndTick(attack());
		});
		checkLunge("lunge spear one tick early", TOTEM, "Lunge Too Early (-1 tick /", 0, () -> {
			tapAndTick(hotbar(LUNGE_SPEAR));
			tapAndTick(attack());
		});
		checkLunge("lunge spear one tick late", TOTEM, "Lunge Too Slow (+1 tick /", 0, () -> {
			tapAndTick(attack());
			tapAndTick(hotbar(LUNGE_SPEAR));
		});

		// 7 ticks after a lunge, the spear alone is still on cooldown, but a totem has recharged.
		checkLunge("second lunge without swapping", TOTEM, "Perfect Lunge Swap (0 ticks /", 1, () -> {
			lungeSwap();
			context.waitTicks(6);
			tapAndTick(attack());
		});
		checkLunge("second lunge with a swap", TOTEM, "Perfect Lunge Swap (0 ticks /", 2, () -> {
			lungeSwap();
			tapAndTick(hotbar(TOTEM));
			context.waitTicks(5);
			lungeSwap();
		});
		checkLunge("second lunge before the totem recharged", TOTEM, "Lunge Not Charged (3 ticks left)", 1, () -> {
			lungeSwap();
			tapAndTick(hotbar(TOTEM));
			context.waitTicks(2);
			lungeSwap();
		});
		checkLunge("attack speed update still on its way", TOTEM, "Lunge Not Charged (waiting for server)", 0, () -> {
			context.runOnClient(client -> client.player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(0.5));
			lungeSwap();
		});
		checkLunge("lunge swap after the update arrived", TOTEM, "Perfect Lunge Swap (0 ticks /", 1, this::lungeSwap);

		// Far outside the normal 200ms window.
		checkLunge("lunge spear 10 ticks early", TOTEM, "Lunge Too Early (-10 ticks /", 0, () -> {
			tapAndTick(hotbar(LUNGE_SPEAR));
			context.waitTicks(9);
			tapAndTick(attack());
		});
		checkLunge("lunge spear 10 ticks late", TOTEM, "Lunge Too Slow (+10 ticks /", 0, () -> {
			tapAndTick(attack());
			context.waitTicks(9);
			tapAndTick(hotbar(LUNGE_SPEAR));
		});
		checkLunge("click while the spear recharges", TOTEM, "Lunge Not Charged (7 ticks left)", 1, () -> {
			lungeSwap();
			context.waitTicks(12);
			tapAndTick(attack());
		});

		// The server accepts an iron spear's own charge 15 ticks after the slot packet, which leaves one tick after the key.
		checkLunge("last tick the server rejects", TOTEM, "Lunge Too Early (-14 ticks /", 0, () -> lungeWithoutClientCheck(14));
		checkLunge("first tick the server accepts", TOTEM, "", 1, () -> lungeWithoutClientCheck(15));

		checkBlockedLunges();
	}

	/** Perfectly timed, but the game does not lunge. */
	private void checkBlockedLunges() {
		server.runCommand("item replace entity @a weapon.offhand with shield");
		checkLunge("lunge while blocking with a shield", TOTEM, "No Lunge (using an item)", 0, () -> {
			context.getInput().holdKey(options -> options.keyUse);
			context.waitTicks(2);
			lungeSwap();
			context.getInput().releaseKey(options -> options.keyUse);
		});
		server.runCommand("item replace entity @a weapon.offhand with air");

		server.runCommand("execute at @p run setblock ~ ~ ~ water");
		checkLunge("lunge in water", TOTEM, "- No Lunge (in water)", 0, this::lungeSwap);
		server.runCommand("execute at @p run fill ~-9 ~ ~-9 ~9 ~ ~9 air");

		server.runCommand("effect clear @a");
		server.runOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(6));
		checkLunge("lunge with low food", TOTEM, "- No Lunge (low food)", 0, this::lungeSwap);
		context.takeScreenshot("low-food");
	}

	/** Makes the client believe the spear is charged, as it can with high ping, so only the server's check is left. */
	private void lungeWithoutClientCheck(int ticksAfterSlotPacket) {
		tapAndTick(hotbar(LUNGE_SPEAR));
		context.waitTicks(ticksAfterSlotPacket);
		context.runOnClient(client -> client.player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(100));
		tapAndTick(attack());
	}

	private void lungeSwap() {
		tap(hotbar(LUNGE_SPEAR));
		tapAndTick(attack());
	}

	private void checkLunge(String name, int startSlot, String message, int lunges, Runnable inputs) {
		int damageBefore = spearDamage();
		check(name, startSlot, message, null, 0, inputs);
		int actualLunges = spearDamage() - damageBefore;
		LOGGER.info("[{}] {}: {} lunges, expected {}", actualLunges == lunges ? "PASS" : "FAIL", name, actualLunges, lunges);

		if (actualLunges != lunges) {
			failures.add("%s: %d lunges, expected %d".formatted(name, actualLunges, lunges));
		}
	}

	private int spearDamage() {
		return server.computeOnServer(minecraft ->
				minecraft.getPlayerList().getPlayers().getFirst().getInventory().getItem(LUNGE_SPEAR).getDamageValue());
	}

	private void checkToggle() {
		KeyMapping toggle = context.computeOnClient(client -> KeyMapping.get("key.attributeswaptiming.toggle"));
		context.runOnClient(client -> {
			toggle.setKey(InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_K));
			KeyMapping.resetMapping();
		});

		check("toggle off", TOTEM, "Swap Indicator: OFF", null, 0, () -> tapAndTick(options -> toggle));
		check("swap while off", TOTEM, "", Items.MACE, HAND_SPEED, () -> {
			tap(hotbar(MACE));
			tapAndTick(attack());
		});
		check("toggle on", TOTEM, "Swap Indicator: ON", null, 0, () -> tapAndTick(options -> toggle));
		check("swap after turning back on", TOTEM, "Perfect Swap (0 ticks", Items.MACE, HAND_SPEED, () -> {
			tap(hotbar(MACE));
			tapAndTick(attack());
		});
	}

	/** @param weapon the item the server hit with, or null when the server must not see an attack */
	private void check(String name, int startSlot, String message, Item weapon, double attackSpeed, Runnable inputs) {
		tapAndTick(hotbar(startSlot));
		// Long enough to leave the 200ms window and to recharge the starting item.
		context.waitTicks(startSlot == SWORD ? 15 : 8);
		context.runOnClient(client -> client.gui.setOverlayMessage(Component.empty(), false));
		serverHit = null;

		inputs.run();
		context.waitTicks(4);

		String actualMessage = context.computeOnClient(client -> overlayMessage(client.gui));
		ServerHit actualHit = serverHit;
		boolean messageOk = message.isEmpty() ? actualMessage.isEmpty() : actualMessage.contains(message);
		boolean hitOk = weapon == null
				? actualHit == null
				: actualHit != null && actualHit.weapon == weapon && Math.abs(actualHit.attackSpeed - attackSpeed) < 0.01;

		String line = "%s: message '%s', server saw %s".formatted(name, actualMessage, actualHit);
		LOGGER.info("[{}] {}", messageOk && hitOk ? "PASS" : "FAIL", line);

		if (!messageOk || !hitOk) {
			failures.add(line);
		}
	}

	private void tap(Function<Options, KeyMapping> key) {
		context.getInput().holdKey(key);
		context.getInput().releaseKey(key);
	}

	private void tapAndTick(Function<Options, KeyMapping> key) {
		tap(key);
		context.waitTick();
	}

	private static Function<Options, KeyMapping> attack() {
		return options -> options.keyAttack;
	}

	private static Function<Options, KeyMapping> hotbar(int slot) {
		return options -> options.keyHotbarSlots[slot];
	}

	private static String overlayMessage(Gui gui) {
		Component message = ((GuiAccessor) gui).getOverlayMessageString();
		return message == null ? "" : message.getString();
	}
}
