package com.encantation.client.gui;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.CloudNoiseManager;
import com.encantation.client.render.FogControlManager;
import com.encantation.config.EncantationConfig;
import com.encantation.fog.DimensionFogSettings;
import com.encantation.fog.FogCondition;
import com.encantation.fog.FogControlMath;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.FogEnvironment;
import com.encantation.fog.FogMultiplier;
import com.encantation.fog.FogWeatherState;
import com.encantation.fog.TimeOfDayFogSettings;
import com.encantation.fog.WaterFogSettings;
import com.encantation.fog.WaterLightFogMath;
import com.encantation.fog.WaterLightFogSettings;
import com.encantation.weather.WeatherType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Non-pausing, transparent side-panel editor for live in-game tweaking of Encantation's
 * authoritative Fog Control settings. Matches {@link CloudNoiseScreen}'s visual style and
 * camera-drag interaction.
 */
public final class FogControlScreen extends Screen {
    private static final int PANEL_MARGIN = 6;
    private static final int PANEL_WIDTH = 236;
    private static final int INNER_PADDING = 8;
    private static final int CONTENT_WIDTH = PANEL_WIDTH - INNER_PADDING * 2;
    private static final int HALF_WIDTH = (CONTENT_WIDTH - 4) / 2;
    private static final int THIRD_WIDTH = (CONTENT_WIDTH - 8) / 3;
    private static final int QUARTER_GAP = 3;
    private static final int QUARTER_WIDTH = (CONTENT_WIDTH - QUARTER_GAP * 3) / 4;

    private static final int FULL_LAYOUT_HEIGHT = 256;

    private enum Tab {
        TERRAIN,
        WEATHER,
        TIME,
        ENVIRONMENTS
    }

    private enum EnvSubTab {
        WATER,
        LIGHT,
        NETHER,
        END
    }

    @Nullable
    private final Screen parent;
    private boolean loadedInitialState;
    private FogControlSettings initialSettings = FogControlSettings.DEFAULT;
    private boolean cancelled;

    private Tab activeTab = Tab.TERRAIN;
    private FogCondition selectedCondition = FogCondition.RAIN;
    private EnvSubTab activeEnvSubTab = EnvSubTab.WATER;

    private boolean draggingCamera;
    private int panelBottom = 220;
    private int titleYOffset = 6;
    private int statusY = -1;
    private Component cachedStatusLine = Component.empty();
    private final Component dragHint = Component.translatable("encantation.gui.fog_control.drag_hint");

    public FogControlScreen(@Nullable Screen parent) {
        super(Component.translatable("encantation.gui.fog_control.title"));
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
                FogControlManager.reloadFromConfig();
            } else {
                FogControlManager.ensureLoadedFromConfig();
            }
            this.initialSettings = FogControlManager.getSettings();
            this.loadedInitialState = true;
        }
        rebuildControls();
        refreshStatusLine();
    }

    @Override
    public void tick() {
        super.tick();
        refreshStatusLine();
    }

    private void rebuildControls() {
        this.clearWidgets();

        FogControlSettings settings = FogControlManager.getSettings();

        int availableHeight = Math.max(150, this.height - PANEL_MARGIN * 2);
        boolean compact = availableHeight < FULL_LAYOUT_HEIGHT;
        int headerHeight = compact ? 16 : 20;
        this.titleYOffset = compact ? 4 : 6;
        int bottomPad = compact ? 5 : INNER_PADDING;
        int buttonH = compact ? 16 : 18;
        int sliderH = compact ? 14 : 16;
        int rowGap = compact ? 2 : 3;
        int sectionGap = compact ? 3 : 5;
        int statusHeight = 12;

        int left = PANEL_MARGIN + INNER_PADDING;
        int rightHalfX = left + HALF_WIDTH + 4;
        int y = PANEL_MARGIN + headerHeight;

        // Row 1: Master enable toggle (updates label in-place to preserve keyboard focus)
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.master", onOff(settings.enabled())),
                        button -> {
                            FogControlSettings updated = FogControlManager.getSettings()
                                    .withEnabled(!FogControlManager.getSettings().enabled());
                            FogControlManager.setLiveSettings(updated);
                            button.setMessage(Component.translatable("encantation.gui.fog_control.master", onOff(updated.enabled())));
                            refreshStatusLine();
                        })
                .bounds(left, y, CONTENT_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        // Row 2: 4-tab bar (Terrain | Weather | Time | Envs)
        int tabX = left;
        addTabButton(Tab.TERRAIN, "encantation.gui.fog_control.tab.terrain", tabX, y, QUARTER_WIDTH, buttonH);
        tabX += QUARTER_WIDTH + QUARTER_GAP;
        addTabButton(Tab.WEATHER, "encantation.gui.fog_control.tab.weather", tabX, y, QUARTER_WIDTH, buttonH);
        tabX += QUARTER_WIDTH + QUARTER_GAP;
        addTabButton(Tab.TIME, "encantation.gui.fog_control.tab.time", tabX, y, QUARTER_WIDTH, buttonH);
        tabX += QUARTER_WIDTH + QUARTER_GAP;
        addTabButton(Tab.ENVIRONMENTS, "encantation.gui.fog_control.tab.environments", tabX, y, left + CONTENT_WIDTH - tabX, buttonH);
        y += buttonH + sectionGap;

        // Tab-specific controls
        switch (this.activeTab) {
            case TERRAIN -> y = buildTerrainControls(settings, left, rightHalfX, y, buttonH, sliderH, rowGap);
            case WEATHER -> y = buildWeatherControls(settings, left, y, buttonH, sliderH, rowGap, sectionGap);
            case TIME -> y = buildTimeControls(settings, left, y, buttonH, sliderH, rowGap);
            case ENVIRONMENTS -> y = buildEnvironmentControls(settings, left, rightHalfX, y, buttonH, sliderH, rowGap, sectionGap);
        }

        y += sectionGap;
        this.statusY = y;
        y += statusHeight + sectionGap;

        // Footer: Reset | Cancel | Done
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.reset"),
                        button -> {
                            FogControlManager.resetToDefaults();
                            rebuildControls();
                            refreshStatusLine();
                        })
                .bounds(left, y, THIRD_WIDTH, buttonH)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.cancel"),
                        button -> cancelAndClose())
                .bounds(left + THIRD_WIDTH + 4, y, THIRD_WIDTH, buttonH)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.done"),
                        button -> this.onClose())
                .bounds(left + (THIRD_WIDTH + 4) * 2, y, CONTENT_WIDTH - (THIRD_WIDTH + 4) * 2, buttonH)
                .build());

        this.panelBottom = y + buttonH + bottomPad;
    }

    private void addTabButton(Tab tab, String translationKey, int x, int y, int width, int height) {
        Button button = this.addRenderableWidget(Button.builder(
                        Component.translatable(translationKey),
                        btn -> {
                            this.activeTab = tab;
                            rebuildControls();
                            refreshStatusLine();
                        })
                .bounds(x, y, width, height)
                .build());
        button.active = this.activeTab != tab;
    }

    private int buildTerrainControls(
            FogControlSettings settings,
            int left,
            int rightHalfX,
            int y,
            int buttonH,
            int sliderH,
            int rowGap
    ) {
        DimensionFogSettings terrain = settings.terrain();
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.terrain_toggle", onOff(terrain.enabled())),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            DimensionFogSettings updated = cur.terrain().withEnabled(!cur.terrain().enabled());
                            FogControlManager.setLiveSettings(cur.withTerrain(updated));
                            button.setMessage(Component.translatable("encantation.gui.fog_control.terrain_toggle", onOff(updated.enabled())));
                            refreshStatusLine();
                        })
                .bounds(left, y, HALF_WIDTH, buttonH)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.shape", terrain.shape().displayName()),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            DimensionFogSettings updated = cur.terrain().withShape(cur.terrain().shape().next());
                            FogControlManager.setLiveSettings(cur.withTerrain(updated));
                            button.setMessage(Component.translatable("encantation.gui.fog_control.shape", updated.shape().displayName()));
                            refreshStatusLine();
                        })
                .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT, terrain.startPercent(),
                v -> Component.translatable("encantation.gui.fog_control.start_percent", formatPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withTerrain(cur.terrain().withStartPercent(roundStep(v, 1.0D))));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT, terrain.endPercent(),
                v -> Component.translatable("encantation.gui.fog_control.end_percent", formatPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withTerrain(cur.terrain().withEndPercent(roundStep(v, 1.0D))));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_HORIZON_BLEND_PERCENT, FogControlSettings.MAX_HORIZON_BLEND_PERCENT, settings.horizonBlendPercent(),
                v -> Component.translatable("encantation.gui.fog_control.horizon_blend", formatPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withHorizonBlendPercent(roundStep(v, 1.0D)));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.screen_space_horizon", onOff(settings.screenSpaceHorizonFogEnabled())),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlSettings updated = cur.withScreenSpaceHorizonFogEnabled(!cur.screenSpaceHorizonFogEnabled());
                            FogControlManager.setLiveSettings(updated);
                            button.setMessage(Component.translatable(
                                    "encantation.gui.fog_control.screen_space_horizon",
                                    onOff(updated.screenSpaceHorizonFogEnabled())
                            ));
                            refreshStatusLine();
                        })
                .bounds(left, y, CONTENT_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.distant_water_opacity", onOff(settings.distantWaterOpacityEnabled())),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlSettings updated = cur.withDistantWaterOpacityEnabled(!cur.distantWaterOpacityEnabled());
                            FogControlManager.setLiveSettings(updated);
                            button.setMessage(Component.translatable(
                                    "encantation.gui.fog_control.distant_water_opacity",
                                    onOff(updated.distantWaterOpacityEnabled())
                            ));
                            refreshStatusLine();
                        })
                .bounds(left, y, CONTENT_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_DISTANT_WATER_FRESNEL_STRENGTH,
                FogControlSettings.MAX_DISTANT_WATER_FRESNEL_STRENGTH,
                settings.distantWaterFresnelStrength(),
                v -> Component.translatable("encantation.gui.fog_control.distant_water_fresnel", formatUnitPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withDistantWaterFresnelStrength(roundStep(v, 0.01D)));
                }
        ));
        y += sliderH;

        return y;
    }

    private int buildWeatherControls(
            FogControlSettings settings,
            int left,
            int y,
            int buttonH,
            int sliderH,
            int rowGap,
            int sectionGap
    ) {
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.weather_toggle", onOff(settings.weatherMultipliersEnabled())),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlSettings updated = cur.withWeatherMultipliersEnabled(!cur.weatherMultipliersEnabled());
                            FogControlManager.setLiveSettings(updated);
                            button.setMessage(Component.translatable("encantation.gui.fog_control.weather_toggle", onOff(updated.weatherMultipliersEnabled())));
                            refreshStatusLine();
                        })
                .bounds(left, y, CONTENT_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        // Dynamically lay out FogCondition selector buttons in rows of up to 3
        FogCondition[] conditions = FogCondition.cachedValues();
        int condBtnH = Math.max(14, buttonH - 2);
        int idx = 0;
        while (idx < conditions.length) {
            int remaining = conditions.length - idx;
            int rowCount = Math.min(3, remaining);
            int totalGap = (rowCount - 1) * 4;
            int btnW = (CONTENT_WIDTH - totalGap) / rowCount;
            int x = left;
            for (int col = 0; col < rowCount; col++) {
                FogCondition condition = conditions[idx++];
                int width = (col == rowCount - 1) ? (left + CONTENT_WIDTH - x) : btnW;
                Button condBtn = this.addRenderableWidget(Button.builder(
                                condition.displayName(),
                                button -> {
                                    this.selectedCondition = condition;
                                    rebuildControls();
                                    refreshStatusLine();
                                })
                        .bounds(x, y, width, condBtnH)
                        .build());
                condBtn.active = this.selectedCondition != condition;
                x += width + 4;
            }
            y += condBtnH + rowGap;
        }
        y += Math.max(0, sectionGap - rowGap);

        FogCondition target = this.selectedCondition;
        FogMultiplier currentMult = settings.multiplierFor(target);

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogMultiplier.MIN, FogMultiplier.MAX, currentMult.start(),
                v -> Component.translatable("encantation.gui.fog_control.cond_start_mult", target.displayName(), formatMultiplier(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogMultiplier updated = cur.multiplierFor(target).withStart(roundStep(v, 0.01D));
                    FogControlManager.setLiveSettings(cur.withConditionMultiplier(target, updated));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogMultiplier.MIN, FogMultiplier.MAX, currentMult.end(),
                v -> Component.translatable("encantation.gui.fog_control.cond_end_mult", target.displayName(), formatMultiplier(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogMultiplier updated = cur.multiplierFor(target).withEnd(roundStep(v, 0.01D));
                    FogControlManager.setLiveSettings(cur.withConditionMultiplier(target, updated));
                }
        ));
        y += sliderH;

        return y;
    }

    private int buildTimeControls(
            FogControlSettings settings,
            int left,
            int y,
            int buttonH,
            int sliderH,
            int rowGap
    ) {
        TimeOfDayFogSettings tod = settings.timeOfDay();
        this.addRenderableWidget(Button.builder(
                        Component.translatable("encantation.gui.fog_control.time_of_day_toggle", onOff(tod.enabled())),
                        button -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            TimeOfDayFogSettings updated = cur.timeOfDay().withEnabled(!cur.timeOfDay().enabled());
                            FogControlManager.setLiveSettings(cur.withTimeOfDay(updated));
                            button.setMessage(Component.translatable("encantation.gui.fog_control.time_of_day_toggle", onOff(updated.enabled())));
                            refreshStatusLine();
                        })
                .bounds(left, y, CONTENT_WIDTH, buttonH)
                .build());
        y += buttonH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_TIME_OFFSET_PERCENT, FogControlSettings.MAX_TIME_OFFSET_PERCENT, tod.nightStartOffsetPercent(),
                v -> Component.translatable("encantation.gui.fog_control.night_start_offset", formatSignedPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withTimeOfDay(cur.timeOfDay().withNightStartOffsetPercent(roundStep(v, 1.0D))));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                FogControlSettings.MIN_TIME_OFFSET_PERCENT, FogControlSettings.MAX_TIME_OFFSET_PERCENT, tod.nightEndOffsetPercent(),
                v -> Component.translatable("encantation.gui.fog_control.night_end_offset", formatSignedPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withTimeOfDay(cur.timeOfDay().withNightEndOffsetPercent(roundStep(v, 1.0D))));
                }
        ));
        y += sliderH + rowGap;

        this.addRenderableWidget(new LiveSlider(
                left, y, CONTENT_WIDTH, sliderH,
                TimeOfDayFogSettings.MIN_MORNING_MIST_SOFTNESS, TimeOfDayFogSettings.MAX_MORNING_MIST_SOFTNESS, tod.morningMistSoftness(),
                v -> Component.translatable("encantation.gui.fog_control.morning_mist_softness", formatUnitPercent(v)),
                v -> {
                    FogControlSettings cur = FogControlManager.getSettings();
                    FogControlManager.setLiveSettings(cur.withTimeOfDay(cur.timeOfDay().withMorningMistSoftness(roundStep(v, 0.01D))));
                }
        ));
        y += sliderH;

        return y;
    }

    private int buildEnvironmentControls(
            FogControlSettings settings,
            int left,
            int rightHalfX,
            int y,
            int buttonH,
            int sliderH,
            int rowGap,
            int sectionGap
    ) {
        int subBtnH = Math.max(14, buttonH - 2);
        int subX = left;
        addEnvSubTabButton(EnvSubTab.WATER, "encantation.gui.fog_control.env.water", subX, y, QUARTER_WIDTH, subBtnH);
        subX += QUARTER_WIDTH + QUARTER_GAP;
        addEnvSubTabButton(EnvSubTab.LIGHT, "encantation.gui.fog_control.env.light", subX, y, QUARTER_WIDTH, subBtnH);
        subX += QUARTER_WIDTH + QUARTER_GAP;
        addEnvSubTabButton(EnvSubTab.NETHER, "encantation.gui.fog_control.env.nether", subX, y, QUARTER_WIDTH, subBtnH);
        subX += QUARTER_WIDTH + QUARTER_GAP;
        addEnvSubTabButton(EnvSubTab.END, "encantation.gui.fog_control.env.end", subX, y, left + CONTENT_WIDTH - subX, subBtnH);
        y += subBtnH + sectionGap;

        switch (this.activeEnvSubTab) {
            case WATER -> {
                WaterFogSettings water = settings.water();
                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.env_toggle", onOff(water.enabled())),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    WaterFogSettings updated = cur.water().withEnabled(!cur.water().enabled());
                                    FogControlManager.setLiveSettings(cur.withWater(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.env_toggle", onOff(updated.enabled())));
                                    refreshStatusLine();
                                })
                        .bounds(left, y, HALF_WIDTH, buttonH)
                        .build());

                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.shape", water.shape().displayName()),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    WaterFogSettings updated = cur.water().withShape(cur.water().shape().next());
                                    FogControlManager.setLiveSettings(cur.withWater(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.shape", updated.shape().displayName()));
                                    refreshStatusLine();
                                })
                        .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                        .build());
                y += buttonH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_WATER_START_BLOCKS, FogControlSettings.MAX_WATER_START_BLOCKS, water.startBlocks(),
                        v -> Component.translatable("encantation.gui.fog_control.start_blocks", formatBlocks(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withStartBlocks(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_WATER_END_BLOCKS, FogControlSettings.MAX_WATER_END_BLOCKS, water.endBlocks(),
                        v -> Component.translatable("encantation.gui.fog_control.end_blocks", formatBlocks(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withEndBlocks(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_WATER_END_BLOCKS, FogControlSettings.MAX_WATER_END_BLOCKS, water.closerBiomeEndBlocks(),
                        v -> Component.translatable("encantation.gui.fog_control.closer_biome_end_blocks", formatBlocks(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withCloserBiomeEndBlocks(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH;
            }
            case LIGHT -> {
                WaterLightFogSettings light = settings.water().light();
                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.water_light_toggle", onOff(light.enabled())),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    WaterLightFogSettings updated = cur.water().light().withEnabled(!cur.water().light().enabled());
                                    FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.water_light_toggle", onOff(updated.enabled())));
                                    refreshStatusLine();
                                })
                        .bounds(left, y, CONTENT_WIDTH, buttonH)
                        .build());
                y += buttonH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        WaterLightFogMath.MIN_BRIGHT_LIGHT_LEVEL, WaterLightFogMath.MAX_BRIGHT_LIGHT_LEVEL, light.brightLightLevel(),
                        v -> Component.translatable("encantation.gui.fog_control.light_bright_level", formatLightLevel(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            WaterLightFogSettings updated = cur.water().light().withBrightLightLevel(roundStep(v, 0.5D));
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        WaterLightFogMath.MIN_DARK_LIGHT_LEVEL, WaterLightFogMath.MAX_DARK_LIGHT_LEVEL, light.darkLightLevel(),
                        v -> Component.translatable("encantation.gui.fog_control.light_dark_level", formatLightLevel(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            WaterLightFogSettings updated = cur.water().light().withDarkLightLevel(roundStep(v, 0.5D));
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        0.0D, 1.0D, light.maxDesaturation(),
                        v -> Component.translatable("encantation.gui.fog_control.light_max_desaturation", formatUnitPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            WaterLightFogSettings updated = cur.water().light().withMaxDesaturation(roundStep(v, 0.01D));
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        0.0D, 1.0D, light.minBrightness(),
                        v -> Component.translatable("encantation.gui.fog_control.light_min_brightness", formatUnitPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            WaterLightFogSettings updated = cur.water().light().withMinBrightness(roundStep(v, 0.01D));
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        WaterLightFogMath.MIN_DISTANCE_SCALE, WaterLightFogMath.MAX_DISTANCE_SCALE, light.minDistanceScale(),
                        v -> Component.translatable("encantation.gui.fog_control.light_min_distance_scale", formatUnitPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            WaterLightFogSettings updated = cur.water().light().withMinDistanceScale(roundStep(v, 0.01D));
                            FogControlManager.setLiveSettings(cur.withWater(cur.water().withLight(updated)));
                        }
                ));
                y += sliderH;
            }
            case NETHER -> {
                DimensionFogSettings nether = settings.nether();
                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.env_toggle", onOff(nether.enabled())),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    DimensionFogSettings updated = cur.nether().withEnabled(!cur.nether().enabled());
                                    FogControlManager.setLiveSettings(cur.withNether(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.env_toggle", onOff(updated.enabled())));
                                    refreshStatusLine();
                                })
                        .bounds(left, y, HALF_WIDTH, buttonH)
                        .build());

                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.shape", nether.shape().displayName()),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    DimensionFogSettings updated = cur.nether().withShape(cur.nether().shape().next());
                                    FogControlManager.setLiveSettings(cur.withNether(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.shape", updated.shape().displayName()));
                                    refreshStatusLine();
                                })
                        .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                        .build());
                y += buttonH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT, nether.startPercent(),
                        v -> Component.translatable("encantation.gui.fog_control.start_percent", formatPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withNether(cur.nether().withStartPercent(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT, nether.endPercent(),
                        v -> Component.translatable("encantation.gui.fog_control.end_percent", formatPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withNether(cur.nether().withEndPercent(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH;
            }
            case END -> {
                DimensionFogSettings end = settings.end();
                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.env_toggle", onOff(end.enabled())),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    DimensionFogSettings updated = cur.end().withEnabled(!cur.end().enabled());
                                    FogControlManager.setLiveSettings(cur.withEnd(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.env_toggle", onOff(updated.enabled())));
                                    refreshStatusLine();
                                })
                        .bounds(left, y, HALF_WIDTH, buttonH)
                        .build());

                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.shape", end.shape().displayName()),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    DimensionFogSettings updated = cur.end().withShape(cur.end().shape().next());
                                    FogControlManager.setLiveSettings(cur.withEnd(updated));
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.shape", updated.shape().displayName()));
                                    refreshStatusLine();
                                })
                        .bounds(rightHalfX, y, HALF_WIDTH, buttonH)
                        .build());
                y += buttonH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_START_PERCENT, FogControlSettings.MAX_START_PERCENT, end.startPercent(),
                        v -> Component.translatable("encantation.gui.fog_control.start_percent", formatPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withEnd(cur.end().withStartPercent(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(new LiveSlider(
                        left, y, CONTENT_WIDTH, sliderH,
                        FogControlSettings.MIN_END_PERCENT, FogControlSettings.MAX_END_PERCENT, end.endPercent(),
                        v -> Component.translatable("encantation.gui.fog_control.end_percent", formatPercent(v)),
                        v -> {
                            FogControlSettings cur = FogControlManager.getSettings();
                            FogControlManager.setLiveSettings(cur.withEnd(cur.end().withEndPercent(roundStep(v, 1.0D))));
                        }
                ));
                y += sliderH + rowGap;

                this.addRenderableWidget(Button.builder(
                                Component.translatable("encantation.gui.fog_control.end_remove_boss_fog", onOff(settings.removeEndBossFog())),
                                button -> {
                                    FogControlSettings cur = FogControlManager.getSettings();
                                    FogControlSettings updated = cur.withRemoveEndBossFog(!cur.removeEndBossFog());
                                    FogControlManager.setLiveSettings(updated);
                                    button.setMessage(Component.translatable("encantation.gui.fog_control.end_remove_boss_fog", onOff(updated.removeEndBossFog())));
                                    refreshStatusLine();
                                })
                        .bounds(left, y, CONTENT_WIDTH, buttonH)
                        .build());
                y += buttonH;
            }
        }

        return y;
    }

    private void addEnvSubTabButton(EnvSubTab subTab, String translationKey, int x, int y, int width, int height) {
        Button button = this.addRenderableWidget(Button.builder(
                        Component.translatable(translationKey),
                        btn -> {
                            this.activeEnvSubTab = subTab;
                            rebuildControls();
                            refreshStatusLine();
                        })
                .bounds(x, y, width, height)
                .build());
        button.active = this.activeEnvSubTab != subTab;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally empty: keeps the live 3D world unobstructed while previewing fog changes.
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

        guiGraphics.fill(x0, y0, x1, y1, 0xA810141C);
        guiGraphics.renderOutline(x0, y0, PANEL_WIDTH, y1 - y0, 0x70FFFFFF);

        guiGraphics.drawCenteredString(this.font, this.title, x0 + PANEL_WIDTH / 2, y0 + this.titleYOffset, 0xFFFFFF);

        super.render(guiGraphics, mouseX, mouseY, partialTick);

        if (this.statusY > 0) {
            guiGraphics.drawCenteredString(this.font, this.cachedStatusLine, x0 + PANEL_WIDTH / 2, this.statusY + 2, 0xB8C4D8);
        }

        if (inWorld) {
            int hintWidth = this.font.width(this.dragHint);
            int hintX = this.width - hintWidth - 8;
            int hintY = this.height - 16;
            if (hintX > x1 + 8) {
                guiGraphics.fill(hintX - 4, hintY - 2, hintX + hintWidth + 4, hintY + 11, 0x70000000);
                guiGraphics.drawString(this.font, this.dragHint, hintX, hintY, 0xE0E0E0, false);
            }
        }
    }

    private void refreshStatusLine() {
        ClientLevel level = this.minecraft != null ? this.minecraft.level : null;
        this.cachedStatusLine = buildStatusLine(level);
    }

    private Component buildStatusLine(@Nullable ClientLevel level) {
        FogControlSettings settings = FogControlManager.getSettings();
        if (!settings.enabled()) {
            return Component.translatable("encantation.gui.fog_control.status.disabled");
        }
        if (this.activeTab == Tab.WEATHER && level != null) {
            WeatherType weather = CloudNoiseManager.getEffectiveWeather(level);
            FogWeatherState weatherState = FogControlManager.sampleWeatherState(level, 1.0F);
            FogControlMath.CombinedMultiplier mult = FogControlMath.combinedConditionMultiplier(settings, weatherState);
            boolean bloodMoon = BloodMoonManager.getClientIntensity(level, 1.0F) > 0.01F;
            Component weatherName = bloodMoon
                    ? Component.translatable("encantation.gui.fog_control.status.weather_blood_moon", weather.displayName())
                    : weather.displayName();
            return Component.translatable(
                    "encantation.gui.fog_control.status.weather",
                    weatherName,
                    formatMultiplier(mult.start()),
                    formatMultiplier(mult.end())
            );
        }
        if (this.activeTab == Tab.TIME && level != null) {
            FogWeatherState weatherState = FogControlManager.sampleWeatherState(level, 1.0F);
            FogControlMath.TimeOfDayOffset offset = FogControlMath.timeOfDayOffset(settings, weatherState);
            return Component.translatable(
                    "encantation.gui.fog_control.status.time_shift",
                    formatSignedPercent(offset.startOffsetPercent()),
                    formatSignedPercent(offset.endOffsetPercent())
            );
        }
        if (level != null && FogControlManager.hasLastApplied()) {
            FogEnvironment env = FogControlManager.getLastAppliedEnvironment();
            return Component.translatable(
                    "encantation.gui.fog_control.status.active",
                    envDisplayName(env),
                    String.format(Locale.ROOT, "%.0f", FogControlManager.getLastAppliedStart()),
                    String.format(Locale.ROOT, "%.0f", FogControlManager.getLastAppliedEnd())
            );
        }
        return Component.translatable("encantation.gui.fog_control.status.preview_hint");
    }

    private static Component envDisplayName(FogEnvironment env) {
        return switch (env) {
            case TERRAIN -> Component.translatable("encantation.gui.fog_control.tab.terrain");
            case WATER -> Component.translatable("encantation.gui.fog_control.env.water");
            case NETHER -> Component.translatable("encantation.gui.fog_control.env.nether");
            case END -> Component.translatable("encantation.gui.fog_control.env.end");
        };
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

    private void cancelAndClose() {
        this.cancelled = true;
        if (this.loadedInitialState) {
            FogControlManager.setLiveSettings(this.initialSettings);
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public void onClose() {
        if (!this.cancelled && hasUnsavedChanges()) {
            FogControlManager.saveToConfig();
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }

    private boolean hasUnsavedChanges() {
        return this.loadedInitialState && !FogControlManager.getSettings().equals(this.initialSettings);
    }

    private static double roundStep(double value, double step) {
        return Math.round(value / step) * step;
    }

    private static String formatPercent(double value) {
        return String.format(Locale.ROOT, "%.0f%%", roundStep(value, 1.0D));
    }

    private static String formatSignedPercent(double value) {
        double rounded = roundStep(value, 1.0D);
        if (Math.abs(rounded) < 0.5D) {
            return "0%";
        }
        return String.format(Locale.ROOT, "%+.0f%%", rounded);
    }

    private static String formatUnitPercent(double value) {
        return String.format(Locale.ROOT, "%.0f%%", roundStep(value * 100.0D, 1.0D));
    }

    private static String formatBlocks(double value) {
        return String.format(Locale.ROOT, "%.0f", roundStep(value, 1.0D));
    }

    private static String formatLightLevel(double value) {
        return String.format(Locale.ROOT, "%.1f", roundStep(value, 0.5D));
    }

    private static String formatMultiplier(double value) {
        return String.format(Locale.ROOT, "%.2fx", roundStep(value, 0.01D));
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
