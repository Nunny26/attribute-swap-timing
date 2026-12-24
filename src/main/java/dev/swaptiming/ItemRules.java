package dev.swaptiming;

import dev.swaptiming.config.SwapConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/** Decides which items can start an attribute swap and which can finish one. */
public final class ItemRules {
	/** A player's attack speed with an empty hand. */
	private static final double BASE_ATTACK_SPEED = 4.0;

	private final double minSourceAttackSpeed;
	private final List<Predicate<ItemStack>> weapons = new ArrayList<>();

	public ItemRules(SwapConfig config) {
		this.minSourceAttackSpeed = config.minSourceAttackSpeed;

		for (String entry : config.targetWeapons) {
			addWeapon(entry);
		}

		if (config.includeAllDamageItems) {
			weapons.add(stack -> mainHandValue(stack, Attributes.ATTACK_DAMAGE, 0.0) > 0.0);
		}
	}

	/** Empty hand, totem, blocks, food and anything else without a heavy attack cooldown. */
	public boolean isFastItem(ItemStack stack) {
		return mainHandValue(stack, Attributes.ATTACK_SPEED, BASE_ATTACK_SPEED) >= minSourceAttackSpeed;
	}

	public boolean isTargetWeapon(ItemStack stack) {
		return !stack.isEmpty() && weapons.stream().anyMatch(rule -> rule.test(stack));
	}

	private void addWeapon(String entry) {
		boolean isTag = entry != null && entry.startsWith("#");
		Identifier id = entry == null ? null : Identifier.tryParse(isTag ? entry.substring(1) : entry);

		if (id == null) {
			AttributeSwapTiming.LOGGER.warn("Ignoring invalid targetWeapons entry '{}'", entry);
		} else if (isTag) {
			TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
			weapons.add(stack -> stack.is(tag));
		} else if (BuiltInRegistries.ITEM.containsKey(id)) {
			Item item = BuiltInRegistries.ITEM.getValue(id);
			weapons.add(stack -> stack.is(item));
		} else {
			AttributeSwapTiming.LOGGER.warn("Ignoring unknown item '{}' in targetWeapons", entry);
		}
	}

	private static double mainHandValue(ItemStack stack, Holder<Attribute> attribute, double base) {
		return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
				.compute(attribute, base, EquipmentSlot.MAINHAND);
	}
}
