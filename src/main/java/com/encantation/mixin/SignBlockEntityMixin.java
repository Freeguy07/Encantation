package com.encantation.mixin;

import com.encantation.sign.SignCoalHelper;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

@Mixin(SignBlockEntity.class)
public abstract class SignBlockEntityMixin {
    @Shadow
    public abstract boolean isWaxed();

    @Shadow
    @Nullable
    public abstract UUID getPlayerWhoMayEdit();

    @Shadow
    public abstract void setAllowedPlayerEditor(@Nullable UUID playerWhoMayEdit);

    @Inject(method = "updateSignText", at = @At("HEAD"), cancellable = true)
    private void encantation$consumeCoalAfterSignEdit(
            Player player,
            boolean isFrontText,
            List<FilteredText> filteredText,
            CallbackInfo ci
    ) {
        SignBlockEntity self = (SignBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (this.isWaxed()
                || level == null
                || !player.getUUID().equals(this.getPlayerWhoMayEdit())
                || !SignCoalHelper.shouldRequireCoal(player)) {
            return;
        }

        if (!SignCoalHelper.handleSignTextUpdate(self, player, isFrontText, filteredText)) {
            this.setAllowedPlayerEditor(null);
            level.sendBlockUpdated(self.getBlockPos(), self.getBlockState(), self.getBlockState(), 3);
            ci.cancel();
        }
    }
}
