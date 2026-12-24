package dev.swaptiming.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.swaptiming.AttributeSwapTiming;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Settings stored in {@code config/attributeswaptiming.json}. */
public final class SwapConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(AttributeSwapTiming.MOD_ID + ".json");

	public boolean enabled = true;

	/** A swap and an attack further apart than this are treated as unrelated. */
	public long detectionWindowMs = 200;

	/** Largest tick offset that still counts as perfect. 0 matches what the server accepts. */
	public int perfectToleranceTicks = 0;

	/** Misses up to this many ticks are yellow, larger ones are red. */
	public int nearMissTicks = 1;

	/** An item counts as fast from this attack speed up. Empty hand and totem are 4.0, swords 1.6, mace 0.6. */
	public double minSourceAttackSpeed = 3.0;

	/** Item ids, or item tags with a leading {@code #}. */
	public List<String> targetWeapons = List.of(
			"#minecraft:swords",
			"#minecraft:axes",
			"#minecraft:spears",
			"minecraft:mace",
			"minecraft:trident");

	/** Also accept any item that adds attack damage in the main hand, such as tools or custom server weapons. */
	public boolean includeAllDamageItems = false;

	/** Track swaps to a spear with Lunge from any item, even when the stab hits nothing. */
	public boolean detectLungeSwaps = true;

	/** Like detectionWindowMs, but for lunge swaps. */
	public long lungeWindowMs = 1000;

	/** Set when the file could not be read, so that saving does not wipe the player's edits. */
	private transient boolean unreadable;

	public static SwapConfig load() {
		if (Files.notExists(FILE)) {
			SwapConfig config = new SwapConfig();
			config.save();
			return config;
		}

		try {
			SwapConfig config = GSON.fromJson(Files.readString(FILE), SwapConfig.class);

			if (config != null && config.targetWeapons != null) {
				return config;
			}

			AttributeSwapTiming.LOGGER.error("{} is empty or has no targetWeapons, using the defaults", FILE);
		} catch (IOException | JsonParseException e) {
			AttributeSwapTiming.LOGGER.error("Could not read {}, using the defaults", FILE, e);
		}

		SwapConfig config = new SwapConfig();
		config.unreadable = true;
		return config;
	}

	public void save() {
		if (unreadable) {
			AttributeSwapTiming.LOGGER.warn("Not saving {} because it could not be read", FILE);
			return;
		}

		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			AttributeSwapTiming.LOGGER.error("Could not write {}", FILE, e);
		}
	}
}
