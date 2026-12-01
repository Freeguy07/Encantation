package com.encantation.mixin.client;

import com.encantation.client.render.EncantationGammaOptions;
import com.encantation.client.render.GammaHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.loading.ClientModLoader;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;

@Mixin(Options.class)
public abstract class OptionsMixin implements EncantationGammaOptions {
    @Shadow
    @Final
    private OptionInstance<Double> gamma;

    @Shadow
    @Final
    private File optionsFile;

    @Shadow
    protected Minecraft minecraft;

    @Shadow
    public abstract void save();

    @Shadow
    public static Component genericValueLabel(Component optionCaption, Component valueText) {
        throw new AssertionError();
    }

    @Unique
    private OptionInstance<Integer> encantation$displayGamma;

    @Unique
    private int encantation$cachedDisplayGammaSlider = GammaHelper.DEFAULT_SLIDER;

    @Unique
    private boolean encantation$brightnessMigrated;

    @Unique
    private boolean encantation$processedDuringLoad;

    @Unique
    private boolean encantation$needsMigrationSave;

    @ModifyArg(
            method = "<init>",
            slice = @Slice(
                    from = @At(value = "CONSTANT", args = "stringValue=options.gamma"),
                    to = @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/Options;gamma:Lnet/minecraft/client/OptionInstance;",
                            opcode = Opcodes.PUTFIELD
                    )
            ),
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/Double;valueOf(D)Ljava/lang/Double;"
            ),
            index = 0
    )
    private double encantation$defaultVanillaBrightnessToMoody(double defaultValue) {
        return GammaHelper.DEFAULT_VANILLA_BRIGHTNESS;
    }

    @Inject(method = "load(Z)V", at = @At("HEAD"))
    private void encantation$beforeLoad(boolean limited, CallbackInfo ci) {
        if (!limited) {
            this.encantation$processedDuringLoad = false;
        }
    }

    @Inject(method = "processOptions", at = @At("TAIL"))
    private void encantation$processGammaOptions(Options.FieldAccess accessor, CallbackInfo ci) {
        OptionInstance<Integer> displayGamma = this.encantation$displayGamma();
        accessor.process("encantationGamma", displayGamma);
        this.encantation$cachedDisplayGammaSlider = GammaHelper.clampSlider(displayGamma.get());
        this.encantation$brightnessMigrated = accessor.process("encantationBrightnessMigrated", this.encantation$brightnessMigrated);
        this.encantation$processedDuringLoad = true;
    }

    @Inject(method = "load(Z)V", at = @At("RETURN"))
    private void encantation$afterLoad(boolean limited, CallbackInfo ci) {
        if (limited) {
            return;
        }
        if (!this.optionsFile.exists()) {
            this.encantation$brightnessMigrated = true;
            return;
        }
        if (this.encantation$processedDuringLoad) {
            Double currentBrightness = this.gamma.get();
            if (currentBrightness == null
                    || Math.abs(currentBrightness - GammaHelper.DEFAULT_VANILLA_BRIGHTNESS) > 1.0E-6D
                    || !this.encantation$brightnessMigrated) {
                this.gamma.set(GammaHelper.DEFAULT_VANILLA_BRIGHTNESS);
                this.encantation$brightnessMigrated = true;
                this.encantation$needsMigrationSave = true;
            }
        }
    }

    @Inject(method = "save", at = @At("RETURN"))
    private void encantation$afterSave(CallbackInfo ci) {
        this.encantation$needsMigrationSave = false;
    }

    @Override
    public OptionInstance<Integer> encantation$displayGamma() {
        if (this.encantation$displayGamma == null) {
            this.encantation$displayGamma = new OptionInstance<>(
                    "options.encantation.gamma",
                    OptionInstance.cachedConstantTooltip(Component.translatable("options.encantation.gamma.tooltip")),
                    (caption, value) -> {
                        int clamped = GammaHelper.clampSlider(value);
                        if (clamped == GammaHelper.DEFAULT_SLIDER) {
                            return genericValueLabel(caption, Component.translatable("options.encantation.gamma.default"));
                        }
                        return genericValueLabel(caption, Component.literal(GammaHelper.formatSliderValue(clamped)));
                    },
                    new OptionInstance.IntRange(GammaHelper.MIN_SLIDER, GammaHelper.MAX_SLIDER),
                    GammaHelper.DEFAULT_SLIDER,
                    value -> this.encantation$cachedDisplayGammaSlider = GammaHelper.clampSlider(value)
            );
            this.encantation$cachedDisplayGammaSlider = GammaHelper.DEFAULT_SLIDER;
        }
        return this.encantation$displayGamma;
    }

    @Override
    public int encantation$getDisplayGammaSlider() {
        return this.encantation$cachedDisplayGammaSlider;
    }

    @Override
    public void encantation$flushBrightnessMigrationSave() {
        if (this.encantation$needsMigrationSave
                && this.minecraft != null
                && this.minecraft.getWindow() != null
                && !ClientModLoader.isLoading()) {
            this.encantation$needsMigrationSave = false;
            this.save();
        }
    }
}
