package net.clayborn.accurateblockplacement.mixin;

import java.util.ArrayList;

import com.mojang.blaze3d.platform.Window;
import net.clayborn.accurateblockplacement.AccurateBlockPlacement;
import net.clayborn.accurateblockplacement.IKeyMappingAccessor;
import net.clayborn.accurateblockplacement.IMinecraftAccessor;
import net.clayborn.accurateblockplacement.UseOverrides;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftPickMixin {

    @Unique
    private BlockPos lastSeenBlockPos = null;
    @Unique
    private BlockPos lastPlacedBlockPos = null;
    @Unique
    private Vec3 lastPlayerPlacedBlockPos = null;
    @Unique
    private boolean autoRepeatWaitingOnCooldown = true;
    @Unique
    private Vec3 lastFreshPressMouseRatio = null;
    @Unique
    private final ArrayList<HitResult> backFillList = new ArrayList<>();
    @Unique
    private Item lastItemInUse = null;
    @Unique
    private InteractionHand handOfCurrentItemInUse;

    @Unique
    private Item accurateblockplacement$getItemInUse(Minecraft mc) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (!stack.isEmpty()) {
                this.handOfCurrentItemInUse = hand;
                return stack.getItem();
            }
        }
        return null;
    }

    /** The mouse position as a share of the window size, or null while the window has no size. */
    @Unique
    private static Vec3 accurateblockplacement$getMouseRatio(Minecraft mc) {
        Window window = mc.getWindow();
        if (window.getGuiScaledWidth() <= 0 || window.getGuiScaledHeight() <= 0) {
            return null;
        }
        return new Vec3(
                mc.mouseHandler.getScaledXPos(window) / window.getGuiScaledWidth(),
                mc.mouseHandler.getScaledYPos(window) / window.getGuiScaledHeight(),
                0.0);
    }

    @Inject(method = "pick(F)V", at = @At("RETURN"))
    private void onPickComplete(float partialTick, CallbackInfo ci) {
        if (!AccurateBlockPlacement.isEnabled) {
            AccurateBlockPlacement.disableNormalItemUse = false;
            this.lastSeenBlockPos = null;
            this.lastPlacedBlockPos = null;
            this.lastPlayerPlacedBlockPos = null;
            this.autoRepeatWaitingOnCooldown = true;
            this.backFillList.clear();
            this.lastFreshPressMouseRatio = null;
            this.lastItemInUse = null;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.options.keyUse == null
                || mc.hitResult == null || mc.player == null
                || mc.level == null || mc.mouseHandler == null
                || mc.getWindow() == null) {
            return;
        }

        AccurateBlockPlacement.disableNormalItemUse = false;

        // Never drive placement while a screen (inventory, chest, chat) is open (GitHub issue #1).
        if (mc.gui.screen() != null) {
            return;
        }

        IKeyMappingAccessor keyUseAccessor = (IKeyMappingAccessor) mc.options.keyUse;
        boolean freshKeyPress = keyUseAccessor.accurateblockplacement_getClickCount() > 0;

        Item currentItem = accurateblockplacement$getItemInUse(mc);

        if (freshKeyPress) {
            this.lastSeenBlockPos = null;
            this.lastPlacedBlockPos = null;
            this.lastPlayerPlacedBlockPos = null;
            this.autoRepeatWaitingOnCooldown = true;
            this.backFillList.clear();
            this.lastFreshPressMouseRatio = accurateblockplacement$getMouseRatio(mc);
            this.lastItemInUse = currentItem;
        }

        if (currentItem == null) {
            return;
        }

        if (!(currentItem instanceof BlockItem) && !(currentItem instanceof BucketItem)) {
            return;
        }

        if (mc.player.getItemInHand(handOfCurrentItemInUse).has(DataComponents.FOOD) || UseOverrides.isUsable(currentItem)) {
            return;
        }

        if (mc.hitResult.getType() != HitResult.Type.BLOCK) {
            return;
        }

        // A shield, a bow or food in use in the other hand keeps the click.
        if (mc.player.isUsingItem()) {
            return;
        }

        BlockHitResult blockHitResult = (BlockHitResult) mc.hitResult;
        BlockPos blockHitPos = blockHitResult.getBlockPos();
        Block targetBlock = mc.level.getBlockState(blockHitPos).getBlock();

        boolean isTargetBlockActivatable = UseOverrides.isUsable(targetBlock);
        // A raycast mod can point hitResult past a block with no collision box (an open fence
        // gate) at the solid block behind it. Trace again with the OUTLINE shape, and if that
        // hits a usable block, leave the click to vanilla (GitHub issue #2).
        if (!isTargetBlockActivatable) {
            HitResult outlineHit = mc.player.pick(mc.player.blockInteractionRange(), partialTick, false);
            if (outlineHit != null && outlineHit.getType() == HitResult.Type.BLOCK) {
                Block outlineBlock = mc.level.getBlockState(((BlockHitResult) outlineHit).getBlockPos()).getBlock();
                isTargetBlockActivatable = UseOverrides.isUsable(outlineBlock);
            }
        }
        if (isTargetBlockActivatable && !mc.player.isShiftKeyDown()) {
            return;
        }

        if (freshKeyPress || mc.options.keyUse.isDown()) {
            AccurateBlockPlacement.disableNormalItemUse = true;

            BlockPlaceContext targetPlacement = new BlockPlaceContext(
                    new UseOnContext(mc.player, handOfCurrentItemInUse, blockHitResult));
            Block oldBlock = mc.level.getBlockState(targetPlacement.getClickedPos()).getBlock();

            double facingAxisPlayerPos = 0.0;
            double facingAxisPlayerLastPos = 0.0;
            double facingAxisLastPlacedPos = 0.0;

            if (this.lastPlacedBlockPos != null && this.lastPlayerPlacedBlockPos != null) {
                Direction.Axis axis = targetPlacement.getClickedFace().getAxis();
                facingAxisPlayerPos = mc.player.position().get(axis);
                facingAxisPlayerLastPos = this.lastPlayerPlacedBlockPos.get(axis);
                facingAxisLastPlacedPos = new Vec3(
                        this.lastPlacedBlockPos.getX(),
                        this.lastPlacedBlockPos.getY(),
                        this.lastPlacedBlockPos.getZ()).get(axis);

                String faceName = targetPlacement.getClickedFace().getName();
                if (faceName.equals("west") || faceName.equals("north")) {
                    facingAxisLastPlacedPos += 1.0;
                }
            }

            IMinecraftAccessor mcAccessor = (IMinecraftAccessor) mc;

            Vec3 currentMouseRatio = accurateblockplacement$getMouseRatio(mc);

            boolean isPlacementTargetFresh =
                    ((this.lastSeenBlockPos == null || !this.lastSeenBlockPos.equals(blockHitPos))
                            && (this.lastPlacedBlockPos == null || !this.lastPlacedBlockPos.equals(blockHitPos)))
                            || (this.lastPlacedBlockPos != null && this.lastPlayerPlacedBlockPos != null
                            && this.lastPlacedBlockPos.equals(blockHitPos)
                            && Math.abs(facingAxisPlayerLastPos - facingAxisPlayerPos) >= 0.99
                            && Math.abs(facingAxisPlayerLastPos - facingAxisLastPlacedPos)
                            < Math.abs(facingAxisPlayerPos - facingAxisLastPlacedPos));

            boolean hasMouseMoved = currentMouseRatio != null
                    && this.lastFreshPressMouseRatio != null
                    && this.lastFreshPressMouseRatio.distanceTo(currentMouseRatio) >= 0.1;

            boolean isOnCooldown = this.autoRepeatWaitingOnCooldown
                    && mcAccessor.accurateblockplacement_getRightClickDelay() > 0
                    && !hasMouseMoved;

            if (this.lastItemInUse == currentItem) {
                if (freshKeyPress || (isPlacementTargetFresh && !isOnCooldown)) {
                    if (this.autoRepeatWaitingOnCooldown && !freshKeyPress) {
                        this.autoRepeatWaitingOnCooldown = false;
                        HitResult currentHitResult = mc.hitResult;
                        for (HitResult prevHitResult : this.backFillList) {
                            mc.hitResult = prevHitResult;
                            mcAccessor.accurateblockplacement_doItemUseBypassDisable();
                        }
                        this.backFillList.clear();
                        mc.hitResult = currentHitResult;
                    }

                    boolean runOnceFlag = !freshKeyPress;
                    while (runOnceFlag || mc.options.keyUse.consumeClick()) {
                        mcAccessor.accurateblockplacement_doItemUseBypassDisable();
                        if (!oldBlock.equals(mc.level.getBlockState(targetPlacement.getClickedPos()).getBlock())) {
                            this.lastPlacedBlockPos = targetPlacement.getClickedPos();
                            if (this.lastPlayerPlacedBlockPos == null) {
                                this.lastPlayerPlacedBlockPos = mc.player.position();
                            } else {
                                Vec3 normal = new Vec3(
                                        targetPlacement.getClickedFace().getStepX(),
                                        targetPlacement.getClickedFace().getStepY(),
                                        targetPlacement.getClickedFace().getStepZ());
                                Vec3 summedLastPlayerPos = this.lastPlayerPlacedBlockPos.add(normal);
                                Vec3 newLastPlayerPlacedPos = null;
                                switch (targetPlacement.getClickedFace().getAxis()) {
                                    case X:
                                        newLastPlayerPlacedPos = new Vec3(
                                                summedLastPlayerPos.x,
                                                mc.player.position().y,
                                                mc.player.position().z);
                                        break;
                                    case Y:
                                        newLastPlayerPlacedPos = new Vec3(
                                                mc.player.position().x,
                                                summedLastPlayerPos.y,
                                                mc.player.position().z);
                                        break;
                                    case Z:
                                        newLastPlayerPlacedPos = new Vec3(
                                                mc.player.position().x,
                                                mc.player.position().y,
                                                summedLastPlayerPos.z);
                                        break;
                                }
                                this.lastPlayerPlacedBlockPos = newLastPlayerPlacedPos;
                            }
                        }
                        runOnceFlag = false;
                    }
                } else if (isPlacementTargetFresh) {
                    this.backFillList.add(mc.hitResult);
                }
            }

            this.lastSeenBlockPos = blockHitResult.getBlockPos();
        }
    }
}
