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

    private static final int FULL_LAYOUT_HEIGHT = 234;

    @Nullable
    private final Screen parent;
    private boolean loadedInitialState;
    private boolean initialNoiseEnabled;
    private boolean initialGradientEnabled;
    private boolean initialWeatherCoverageEnabled;
    private CloudNoiseSettings initialSettings = CloudNoiseSettings.DEFAULT;

    private Button noiseButton;
    private Button gradientButton;
    private Button weatherButton;
    private Button typeButton;
    private Button presetButton;
    private Button seedButton;
    private LiveSlider coverageSlider;
    private LiveSlider scaleSlider;
    private LiveSlider octavesSlider;
    private LiveSlider persistenceSlider;
    private LiveSlider lacunaritySlider;
    private LiveSlider stretchXSlider;
    private LiveSlider stretchZSlider;
    private LiveSlider warpSlider;
    private LiveSlider morphSlider;

    private boolean draggingCamera = false;
    private int panelBottom = 240;
    private int titleYOffset = 6;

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
        if (!this.loadedInitialState) {
            if (EncantationConfig.SPEC.isLoaded()) {
                CloudNoiseManager.reloadFromConfig();
            } else {
                CloudNoiseManager.ensureLoadedFromConfig();
            }
            this.initialNoiseEnabled = CloudNoiseManager.isNoiseCloudsEnabled();
            this.initialGradientEnabled = CloudNoiseManager.isGradientCloudsEnabled();
            this.initialWeatherCoverageEnabled = CloudNoiseManager.isWeatherCoverageEnabled();
            this.initialSettings = CloudNoiseManager.getSettings();
            this.loadedInitialState = true;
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

        int availableHeight = Math.max(120, this.height - PANEL_MARGIN * 2);
        int headerHeight;
        int bottomPad;
        int buttonH;
        int sliderH;
        int rowGap;
        int sectionGap;
        if (availableHeight >= FULL_LAYOUT_HEIGHT) {
            headerHeight = 20;
            this.titleYOffset = 6;
            bottomPad = INNER_PADDING;
            buttonH = 18;
            sliderH = 16;
            rowGap = 2;
            sectionGap = 3;
        } else {
            boolean veryCompact = availableHeight < 185;
            headerHeight = veryCompact ? 14 : 18;
            this.titleYOffset = veryCompact ? 3 : 5;
            bottomPad = veryCompact ? 4 : 6;
            rowGap = availableHeight < 210 ? 1 : 2;
            sectionGap = rowGap;
            int rowsBudget = Math.max(110, availableHeight - headerHeight - bottomPad - 10 * rowGap);
            sliderH = Mth.clamp(rowsBudget / 11, 10, 16);
            buttonH = Mth.clamp((rowsBudget - 7 * sliderH) / 4, 10, 18);
        }

        int left = PANEL_MARGIN + INNER_PADDING;
        int rightHalfX = left + HALF_WIDTH + 4;
        int y = PANEL_MARGIN + headerHeight;

        // Row 1: Noise, Gradient & Weather Coverage toggles (66 + 4 + 66 + 4 + 68 = 208)
        boolean noiseOn = CloudNoiseManager.isNoiseCloudsEnabled();
        boolean gradientOn = CloudNoiseManager.isGradientCloudsEnabled();
        boolean weatherOn = CloudNoiseManager.isWeatherCoverageEnabled();
        this.noiseButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_noise", onOff(noiseOn)),
                        button -> {
                            CloudNoiseManager.setLiveNoiseEnabled(!CloudNoiseManager.isNoiseCloudsEnabled());
                            syncControlStates();
                        })
                .bounds(left, y, 66, buttonH)
                .build());
        this.gradientButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_gradient_short", onOff(gradientOn)),
                        button -> {
                            CloudNoiseManager.setLiveGradientEnabled(!CloudNoiseManager.isGradientCloudsEnabled());
                            syncControlStates();
                        })
                .bounds(left + 70, y, 66, buttonH)
                .build());
        this.weatherButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.toggle_weather", onOff(weatherOn)),
                        button -> {
                            CloudNoiseManager.setLiveWeatherCoverageEnabled(!CloudNoiseManager.isWeatherCoverageEnabled());
                            syncControlStates();
                        })
                .bounds(left + 140, y, 68, buttonH)
                .build());
        y += buttonH + rowGap;

        // Row 2: Noise Type & Preset cycler
        CloudNoiseType currentType = settings.type();
        this.typeButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.type", currentType.displayName()),
                        button -> {
                            CloudNoiseManager.setType(CloudNoiseManager.getSettings().type().next(), false);
                            syncControlStates();
                        })
                .bounds(left, y, HALF_WIDTH, buttonH)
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
                            syncControlStates();
                        })
                .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                .build());
        y += buttonH + sectionGap;

        // Row 3: Coverage (0.00 - 2.00; dragging automatically switches Weather Coverage OFF for manual preview)
        this.coverageSlider = this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                CloudNoiseSettings.MIN_COVERAGE, CloudNoiseSettings.MAX_COVERAGE, effectiveCoverage,
                v -> Component.translatable("encantation.gui.cloud_noise.coverage", String.format(Locale.ROOT, "%.2f", v)),
                this::applyCoverageSliderChange
        ));
        y += sliderH + rowGap;

        // Row 4: Scale
        this.scaleSlider = this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                CloudNoiseSettings.MIN_SCALE, CloudNoiseSettings.MAX_SCALE, settings.scale(),
                v -> Component.translatable("encantation.gui.cloud_noise.scale", String.format(Locale.ROOT, "%.1f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withScale(v))
        ));
        y += sliderH + rowGap;

        // Row 5: Octaves (integer)
        this.octavesSlider = this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                CloudNoiseSettings.MIN_OCTAVES, CloudNoiseSettings.MAX_OCTAVES, settings.octaves(),
                v -> Component.translatable("encantation.gui.cloud_noise.octaves", (int) Math.round(v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withOctaves((int) Math.round(v)))
        ));
        y += sliderH + rowGap;

        // Row 6: Persistence
        this.persistenceSlider = this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                CloudNoiseSettings.MIN_PERSISTENCE, CloudNoiseSettings.MAX_PERSISTENCE, settings.persistence(),
                v -> Component.translatable("encantation.gui.cloud_noise.persistence", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withPersistence(v))
        ));
        y += sliderH + rowGap;

        // Row 7: Lacunarity
        this.lacunaritySlider = this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                CloudNoiseSettings.MIN_LACUNARITY, CloudNoiseSettings.MAX_LACUNARITY, settings.lacunarity(),
                v -> Component.translatable("encantation.gui.cloud_noise.lacunarity", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withLacunarity(v))
        ));
        y += sliderH + rowGap;

        // Row 8: Stretch X & Stretch Z
        this.stretchXSlider = this.addRenderableWidget(new LiveSlider(
                left, y, HALF_WIDTH, sliderH,
                CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH, settings.stretchX(),
                v -> Component.translatable("encantation.gui.cloud_noise.stretch_x", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withStretchX(v))
        ));
        this.stretchZSlider = this.addRenderableWidget(new LiveSlider(
                rightHalfX, y, HALF_WIDTH, sliderH,
                CloudNoiseSettings.MIN_STRETCH, CloudNoiseSettings.MAX_STRETCH, settings.stretchZ(),
                v -> Component.translatable("encantation.gui.cloud_noise.stretch_z", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withStretchZ(v))
        ));
        y += sliderH + rowGap;

        // Row 9: Warp & Morph Speed
        this.warpSlider = this.addRenderableWidget(new LiveSlider(
                left, y, HALF_WIDTH, sliderH,
                CloudNoiseSettings.MIN_WARP, CloudNoiseSettings.MAX_WARP, settings.warp(),
                v -> Component.translatable("encantation.gui.cloud_noise.warp", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withWarp(v))
        ));
        this.morphSlider = this.addRenderableWidget(new LiveSlider(
                rightHalfX, y, HALF_WIDTH, sliderH,
                CloudNoiseSettings.MIN_MORPH_SPEED, CloudNoiseSettings.MAX_MORPH_SPEED, settings.morphSpeed(),
                v -> Component.translatable("encantation.gui.cloud_noise.morph", String.format(Locale.ROOT, "%.2f", v)),
                v -> applySliderChange(CloudNoiseManager.getSettings().withMorphSpeed(v))
        ));
        y += sliderH + sectionGap;

        // Row 10: Seed & Randomize
        int seedDisplayWidth = CONTENT_WIDTH - 64;
        this.seedButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.seed", settings.seed()),
                        button -> {
                            CloudNoiseManager.setLiveSettings(CloudNoiseManager.getSettings().withSeed(CloudNoiseManager.getSettings().seed() + 1L));
                            syncControlStates();
                        })
                .bounds(left, y, seedDisplayWidth, buttonH)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.random"),
                        button -> {
                            CloudNoiseManager.randomizeSeed(false);
                            syncControlStates();
                        })
                .bounds(left + seedDisplayWidth + 4, y, 60, buttonH)
                .build());
        y += buttonH + rowGap;

        // Row 11: Reset & Done
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.cloud_noise.reset"),
                        button -> {
                            CloudNoiseManager.resetToDefaults(false);
                            syncControlStates();
                        })
                .bounds(left, y, HALF_WIDTH, buttonH)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.done"),
                        button -> this.onClose())
                .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                .build());

        this.panelBottom = y + buttonH + bottomPad;
    }

    private void syncControlStates() {
        CloudNoiseSettings settings = CloudNoiseManager.getSettings();
        double effectiveCoverage = CloudNoiseManager.getEffectiveCoverage(
                this.minecraft != null ? this.minecraft.level : null
        );
        CloudNoiseSettings effectiveSettings = CloudNoiseManager.getEffectiveSettings(
                this.minecraft != null ? this.minecraft.level : null
        );

        if (this.noiseButton != null) {
            this.noiseButton.setMessage(Component.translatable(
                    "encantation.gui.cloud_noise.toggle_noise",
                    onOff(CloudNoiseManager.isNoiseCloudsEnabled())
            ));
        }
        if (this.gradientButton != null) {
            this.gradientButton.setMessage(Component.translatable(
                    "encantation.gui.cloud_noise.toggle_gradient_short",
                    onOff(CloudNoiseManager.isGradientCloudsEnabled())
            ));
        }
        if (this.weatherButton != null) {
            this.weatherButton.setMessage(Component.translatable(
                    "encantation.gui.cloud_noise.toggle_weather",
                    onOff(CloudNoiseManager.isWeatherCoverageEnabled())
            ));
        }
        if (this.typeButton != null) {
            this.typeButton.setMessage(Component.translatable(
                    "encantation.gui.cloud_noise.type",
                    settings.type().displayName()
            ));
        }
        if (this.presetButton != null) {
            this.presetButton.setMessage(presetButtonLabel(effectiveSettings));
        }
        if (this.seedButton != null) {
            this.seedButton.setMessage(Component.translatable("encantation.gui.cloud_noise.seed", settings.seed()));
        }

        if (this.coverageSlider != null) {
            this.coverageSlider.setDisplayValue(effectiveCoverage);
        }
        if (this.scaleSlider != null) {
            this.scaleSlider.setDisplayValue(settings.scale());
        }
        if (this.octavesSlider != null) {
            this.octavesSlider.setDisplayValue(settings.octaves());
        }
        if (this.persistenceSlider != null) {
            this.persistenceSlider.setDisplayValue(settings.persistence());
        }
        if (this.lacunaritySlider != null) {
            this.lacunaritySlider.setDisplayValue(settings.lacunarity());
        }
        if (this.stretchXSlider != null) {
            this.stretchXSlider.setDisplayValue(settings.stretchX());
        }
        if (this.stretchZSlider != null) {
            this.stretchZSlider.setDisplayValue(settings.stretchZ());
        }
        if (this.warpSlider != null) {
            this.warpSlider.setDisplayValue(settings.warp());
        }
        if (this.morphSlider != null) {
            this.morphSlider.setDisplayValue(settings.morphSpeed());
        }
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

        guiGraphics.drawCenteredString(this.font, this.title, x0 + PANEL_WIDTH / 2, y0 + this.titleYOffset, 0xFFFFFF);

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
        int x0 = PANEL_MARGIN;
        int y0 = PANEL_MARGIN;
        int x1 = PANEL_MARGIN + PANEL_WIDTH;
        int y1 = Math.min(this.height - PANEL_MARGIN, this.panelBottom);
        boolean outsidePanel = mouseX < x0 || mouseX > x1 || mouseY < y0 || mouseY > y1;
        if (outsidePanel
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
        if (hasUnsavedChanges()) {
            CloudNoiseManager.saveToConfig();
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }

    private boolean hasUnsavedChanges() {
        return this.loadedInitialState && (
                CloudNoiseManager.isNoiseCloudsEnabled() != this.initialNoiseEnabled
                || CloudNoiseManager.isGradientCloudsEnabled() != this.initialGradientEnabled
                || CloudNoiseManager.isWeatherCoverageEnabled() != this.initialWeatherCoverageEnabled
                || !CloudNoiseManager.getSettings().equals(this.initialSettings)
        );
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

        private void setDisplayValue(double val) {
            this.value = normalize(val, this.min, this.max);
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
