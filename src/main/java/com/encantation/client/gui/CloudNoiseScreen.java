package com.encantation.client.gui;

import com.encantation.EncantationClient;
import com.encantation.client.render.CloudNoiseManager;
import com.encantation.config.EncantationConfig;
import com.encantation.weather.CloudNoiseSettings;
import com.encantation.weather.CloudNoiseType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Non-pausing, transparent side-panel editor for live in-game tweaking of procedural cloud noise.
 * Dragging sliders reshapes clouds on the very next frame; dragging on the open sky pans the camera.
 */
public final class CloudNoiseScreen extends Screen {
    private static final int PANEL_MARGIN = 6;
    private static final int PANEL_WIDTH = 224;
    private static final int INNER_PADDING = 8;
    private static final int CONTENT_WIDTH = PANEL_WIDTH - INNER_PADDING * 2;
    private static final int HALF_WIDTH = (CONTENT_WIDTH - 4) / 2;

    @Nullable
    private final Screen parent;
    private Button weatherButton;
    private Button presetButton;
    private boolean draggingCamera = false;
    private int panelBottom = 240;

    public CloudNoiseScreen() {
        this(null);
    }

    public CloudNoiseScreen(@Nullable Screen parent) {
        super(Component.translatable("encantation.gui.cloud_noise.title"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        if (EncantationConfig.SPEC.isLoaded()) {
            CloudNoiseManager.reloadFromConfig();
        } else {
            CloudNoiseManager.ensureLoadedFromConfig();
        }
        rebuildControls();
    }

    private void rebuildControls() {
        this.clearWidgets();

        CloudNoiseSettings settings = CloudNoiseManager.getSettings();
        double effectiveCoverage = CloudNoiseManager.getEffectiveCoverage(
                this.minecraft != null ? this.minecraft.level : null
        );
        CloudNoiseSettings effectiveSettings = CloudNoiseManager.getEffectiveSettings(
                this.minecraft != null ? this.minecraft.level : null
        );
        int left = PANEL_MARGIN + INNER_PADDING;
        int rightHalfX = left + HALF_WIDTH + 4;
        int y = PANEL_MARGIN + 20;

        // Row 1: Noise, Gradient & Weather Coverage toggles (66 + 4 + 66 + 4 + 68 = 208)
        boolean noiseOn = CloudNoiseManager.isNoiseCloudsEnabled();
        boolean gradientOn = CloudNoiseManager.isGradientCloudsEnabled();
        boolean weatherOn = CloudNoiseManager.isWeatherCoverageEnabled();
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_noise", onOff(noiseOn)),
                        button -> {
                            CloudNoiseManager.setLiveNoiseEnabled(!CloudNoiseManager.isNoiseCloudsEnabled());
                            rebuildControls();
                        })
                .bounds(left, y, 66, 18)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_gradient_short", onOff(gradientOn)),
                        button -> {
                            CloudNoiseManager.setLiveGradientEnabled(!CloudNoiseManager.isGradientCloudsEnabled());
                            rebuildControls();
                        })
                .bounds(left + 70, y, 66, 18)
                .build());
        this.weatherButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_weather", onOff(weatherOn)),
                        button -> {
                            CloudNoiseManager.setLiveWeatherCoverageEnabled(!CloudNoiseManager.isWeatherCoverageEnabled());
                            rebuildControls();
                        })
                .bounds(left + 140, y, 68, 18)
                .build());
        y += 20;

        // Row 2: Noise Type & Preset cycler
        CloudNoiseType currentType = settings.type();
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.type", currentType.displayName()),
                        button -> {
                            CloudNoiseManager.setType(CloudNoiseManager.getSettings().type().next(), false);
                            rebuildControls();
                        })
                .bounds(left, y, HALF_WIDTH, 18)
                .build());

        this.presetButton = this.addRenderableWidget(Button.builder(
                        presetButtonLabel(effectiveSettings),
                        button -> {
                            CloudNoiseSettings current = CloudNoiseManager.getEffectiveSettings(
                                    this.minecraft != null ? this.minecraft.level : null
                            );
                            CloudNoiseSettings.Preset matched = CloudNoiseSettings.Preset.match(current);
                            CloudNoiseSettings.Preset next = matched != null ? matched.next() : CloudNoiseSettings.Preset.VANILLA;
                            CloudNoiseManager.setLiveWeatherCoverageEnabled(false);
                            CloudNoiseManager.setLiveSettings(next.settingsPreservingSeed(current.seed()));
                            rebuildControls();
                        })
                .bounds(rightHalfX, y, HALF_WIDTH, 18)
                .build());
        y += 21;

        // Row 3: Coverage (0.00 - 2.00; dragging automatically switches Weather Coverage OFF for manual preview)
        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, 16,
                CloudNoiseSettings.MIN_COVERAGE, CloudNoiseSettings.MAX_COVERAGE, effectiveCoverage,
                v -> Component.translatable("encantation.gui.cloud_noise.coverage", String.format(Locale.ROOT, "%.2f", v)),
                this::applyCoverageSliderChange
        ));
        y += 18;

        // Row 4: Scale
        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, 16,
                CloudNoiseSettings.MIN_SCALE, CloudNoiseSettings.MAX_SCALE, settings.scale(),
                v -> Component.translatable("encantation.gui.cloud_noise.scale", String.format(Locale.ROOT, "%.1f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withScale(v))
        ));
        y += 18;

        // Row 5: Octaves (integer)
        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, 16,
                CloudNoiseSettings.MIN_OCTAVES, CloudNoiseSettings.MAX_OCTAVES, settings.octaves(),
                v -> Component.translatable("encantation.gui.cloud_noise.octaves", (int) Math.round(v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withOctaves((int) Math.round(v)))
        ));
        y += 18;

        // Row 6: Persistence
        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, 16,
                CloudNoiseSettings.MIN_PERSISTENCE, CloudNoiseSettings.MAX_PERSISTENCE, settings.persistence(),
                v -> Component.translatable("encantation.gui.cloud_noise.persistence", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withPersistence(v))
        ));
        y += 18;

        // Row 7: Lacunarity
        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, 16,
                CloudNoiseSettings.MIN_LACUNARITY, CloudNoiseSettings.MAX_LACUNARITY, settings.lacunarity(),
                v -> Component.translatable("encantation.gui.cloud_noise.lacunarity", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withLacunarity(v))
        ));
        y += 18;

        // Row 8: Stretch X & Stretch Z
        this.addRenderableWidget(new LiveSlider(
                left, y, HALF_WIDTH, 16,
                CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH, settings.stretchX(),
                v -> Component.translatable("encantation.gui.cloud_noise.stretch_x", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withStretchX(v))
        ));
        this.addRenderableWidget(new LiveSlider(
                rightHalfX, y, HALF_WIDTH, 16,
                CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH, settings.stretchZ(),
                v -> Component.translatable("encantation.gui.cloud_noise.stretch_z", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withStretchZ(v))
        ));
        y += 18;

        // Row 9: Warp & Morph Speed
        this.addRenderableWidget(new LiveSlider(
                left, y, HALF_WIDTH, 16,
                CloudNoiseSettings.MIN_WARP, CloudNoiseSettings.MAX_WARP, settings.warp(),
                v -> Component.translatable("encantation.gui.cloud_noise.warp", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withWarp(v))
        ));
        this.addRenderableWidget(new LiveSlider(
                rightHalfX, y, HALF_WIDTH, 16,
                CloudNoiseSettings.MIN_MORPH_SPEED, CloudNoiseSettings.MAX_MORPH_SPEED, settings.morphSpeed(),
                v -> Component.translatable("encantation.gui.cloud_noise.morph", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withMorphSpeed(v))
        ));
        y += 19;

        // Row 10: Seed & Randomize
        int seedDisplayWidth = CONTENT_WIDTH - 64;
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.seed", settings.seed()),
                        button -> {
                            CloudNoiseManager.setLiveSettings(CloudNoiseManager.getSettings().withSeed(CloudNoiseManager.getSettings().seed() + 1L));
                            rebuildControls();
                        })
                .bounds(left, y, seedDisplayWidth, 18)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.random"),
                        button -> {
                            CloudNoiseManager.randomizeSeed(false);
                            rebuildControls();
                        })
                .bounds(left + seedDisplayWidth + 4, y, 60, 18)
                .build());
        y += 20;

        // Row 11: Reset & Done
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.reset"),
                        button -> {
                            CloudNoiseManager.resetToDefaults(false);
                            rebuildControls();
                        })
                .bounds(left, y, HALF_WIDTH, 18)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.done"),
                        button -> this.onClose())
                .bounds(rightHalfX, y, HALF_WIDTH, 18)
                .build());

        this.panelBottom = y + 18 + INNER_PADDING;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally empty: in-game keeps the live sky unobstructed; Title Screen background is drawn before the panel in render().
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        boolean inWorld = this.minecraft != null && this.minecraft.level != null;
        if (!inWorld) {
            super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        }

        int x0 = PANEL_MARGIN;
        int y0 = PANEL_MARGIN;
        int x1 = PANEL_MARGIN + PANEL_WIDTH;
        int y1 = Math.min(this.height - PANEL_MARGIN, this.panelBottom);

        // Translucent sidebar backdrop + subtle border
        guiGraphics.fill(x0, y0, x1, y1, 0xA810141C);
        guiGraphics.renderOutline(x0, y0, PANEL_WIDTH, y1 - y0, 0x70FFFFFF);

        guiGraphics.drawCenteredString(this.font, this.title, x0 + PANEL_WIDTH / 2, y0 + 6, 0xFFFFFF);

        super.render(guiGraphics, mouseX, mouseY, partialTick);

        if (inWorld) {
            Component hint = Component.translatable("encantation.gui.cloud_noise.sky_drag_hint");
            int hintWidth = this.font.width(hint);
            int hintX = this.width - hintWidth - 8;
            int hintY = this.height - 16;
            if (hintX > x1 + 8) {
                guiGraphics.fill(hintX - 4, hintY - 2, hintX + hintWidth + 4, hintY + 11, 0x70000000);
                guiGraphics.drawString(this.font, hint, hintX, hintY, 0xE0E0E0, false);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (mouseX > PANEL_MARGIN + PANEL_WIDTH
                && this.minecraft != null
                && this.minecraft.level != null
                && this.minecraft.player != null) {
            this.draggingCamera = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingCamera) {
            if (this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.turn(dragX * 2.5D, dragY * 2.5D);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.draggingCamera) {
            this.draggingCamera = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (EncantationClient.OPEN_CLOUD_NOISE_KEY.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        CloudNoiseManager.saveToConfig();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }

    private void applyCoverageSliderChange(double value) {
        if (CloudNoiseManager.isWeatherCoverageEnabled()) {
            CloudNoiseManager.setLiveWeatherCoverageEnabled(false);
            if (this.weatherButton != null) {
                this.weatherButton.setMessage(Component.translatable(
                        "encantation.gui.cloud_noise.toggle_weather",
                        onOff(false)
                ));
            }
        }
        applySliderChange(CloudNoiseManager.getSettings().withCoverage(value));
    }

    private void applySliderChange(CloudNoiseSettings updated) {
        CloudNoiseManager.setLiveSettings(updated);
        if (this.presetButton != null) {
            CloudNoiseSettings effective = CloudNoiseManager.getEffectiveSettings(
                    this.minecraft != null ? this.minecraft.level : null
            );
            this.presetButton.setMessage(presetButtonLabel(effective));
        }
    }

    private static Component presetButtonLabel(CloudNoiseSettings settings) {
        CloudNoiseSettings.Preset matched = CloudNoiseSettings.Preset.match(settings);
        Component presetName = matched != null
                ? matched.displayName()
                : Component.translatable("encantation.cloud_noise.preset.custom");
        return Component.translatable("encantation.gui.cloud_noise.preset", presetName);
    }

    private static Component onOff(boolean enabled) {
        return Component.translatable(enabled ? "options.on" : "options.off");
    }

    private static final class LiveSlider extends AbstractSliderButton {
        private final double min;
        private final double max;
        private final DoubleFunction<Component> labelFactory;
        private final DoubleConsumer onChange;

        private LiveSlider(
                int x,
                int y,
                int width,
                int height,
                double min,
                double max,
                double initialValue,
                DoubleFunction<Component> labelFactory,
                DoubleConsumer onChange
        ) {
            super(x, y, width, height, Component.empty(), normalize(initialValue, min, max));
            this.min = min;
            this.max = max;
            this.labelFactory = labelFactory;
            this.onChange = onChange;
            updateMessage();
        }

        private static double normalize(double val, double min, double max) {
            if (max <= min) {
                return 0.0D;
            }
            return Mth.clamp((val - min) / (max - min), 0.0D, 1.0D);
        }

        private double denormalize() {
            return Mth.lerp(this.value, this.min, this.max);
        }

        @Override
        protected void updateMessage() {
            this.setMessage(this.labelFactory.apply(denormalize()));
        }

        @Override
        protected void applyValue() {
            this.onChange.accept(denormalize());
        }
    }
}
