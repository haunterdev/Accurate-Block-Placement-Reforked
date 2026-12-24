package net.clayborn.accurateblockplacement;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Tells whether a block or item class replaces the vanilla use methods, which means a right-click
 * on it does something of its own. The answer is kept per class, since it is asked every frame.
 */
public final class UseOverrides {
    private static final ClassValue<Boolean> BLOCKS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, BlockBehaviour.class, "useWithoutItem",
                    BlockState.class, Level.class, BlockPos.class, Player.class, BlockHitResult.class)
                    || overrides(type, BlockBehaviour.class, "useItemOn",
                    ItemStack.class, BlockState.class, Level.class, BlockPos.class,
                    Player.class, InteractionHand.class, BlockHitResult.class);
        }
    };

    private static final ClassValue<Boolean> ITEMS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, Item.class, "use", Level.class, Player.class, InteractionHand.class);
        }
    };

    private UseOverrides() {
    }

    public static boolean isUsable(Block block) {
        return BLOCKS.get(block.getClass());
    }

    public static boolean isUsable(Item item) {
        return ITEMS.get(item.getClass());
    }

    /**
     * Looks for the method on every class between {@code type} and {@code base}. The block methods
     * are protected, so {@link Class#getMethod} does not see them.
     */
    private static boolean overrides(Class<?> type, Class<?> base, String name, Class<?>... parameters) {
        for (Class<?> c = type; c != null && c != base; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod(name, parameters);
                return true;
            } catch (NoSuchMethodException | LinkageError e) {
                // Not declared here, or the class names a type that is not installed: try its parent.
            }
        }
        return false;
    }
}
