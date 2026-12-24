package net.clayborn.accurateblockplacement.mixin;

import net.clayborn.accurateblockplacement.AccurateBlockPlacement;
import net.clayborn.accurateblockplacement.IMinecraftAccessor;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin implements IMinecraftAccessor {

    @Shadow
    private int rightClickDelay;

    @Shadow
    protected abstract void startUseItem();

    @Override
    public void accurateblockplacement_doItemUseBypassDisable() {
        boolean oldValue = AccurateBlockPlacement.disableNormalItemUse;
        AccurateBlockPlacement.disableNormalItemUse = false;
        this.startUseItem();
        AccurateBlockPlacement.disableNormalItemUse = oldValue;
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void onStartUseItem(CallbackInfo ci) {
        if (AccurateBlockPlacement.disableNormalItemUse) {
            ci.cancel();
        }
    }

    @Override
    public void accurateblockplacement_setRightClickDelay(int delay) {
        this.rightClickDelay = delay;
    }

    @Override
    public int accurateblockplacement_getRightClickDelay() {
        return this.rightClickDelay;
    }
}
