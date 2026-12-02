package com.encantation.client.render;

import com.encantation.Encantation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import javax.annotation.Nullable;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Loads the bundled Yale Bright Star Catalog (BSC5, J2000.0) star positions, apparent
 * visual magnitudes, and color temperatures from {@code assets/encantation/stars/bsc5_stars.tsv}.
 */
public final class CelestialStarCatalog {
    public static final ResourceLocation CATALOG_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "stars/bsc5_stars.tsv");

    private CelestialStarCatalog() {
    }

    public record StarEntry(double raDeg, double decDeg, float magnitude, float kelvin) {
    }

    @Nullable
    public static List<StarEntry> load(ResourceManager resourceManager) {
        Optional<Resource> resourceOpt = resourceManager.getResource(CATALOG_LOCATION);
        if (resourceOpt.isEmpty()) {
            Encantation.LOGGER.warn("Could not find {} for celestial starfield; falling back to vanilla stars.", CATALOG_LOCATION);
            return null;
        }
        try (InputStream stream = resourceOpt.get().open()) {
            List<StarEntry> stars = filterRenderable(parse(stream));
            if (stars.isEmpty()) {
                Encantation.LOGGER.warn("Star catalog {} contained no valid stars; falling back to vanilla stars.", CATALOG_LOCATION);
                return null;
            }
            return stars;
        } catch (IOException | RuntimeException ex) {
            Encantation.LOGGER.warn("Failed to load star catalog {}; falling back to vanilla stars.", CATALOG_LOCATION, ex);
            return null;
        }
    }

    /**
     * Filters a parsed catalog to stars bright enough to render cleanly without dim, sub-pixel sky noise
     * ({@code magnitude <= CelestialSphereMath.MAX_RENDERED_STAR_MAGNITUDE}).
     */
    public static List<StarEntry> filterRenderable(List<StarEntry> stars) {
        if (stars == null || stars.isEmpty()) {
            return List.of();
        }
        List<StarEntry> filtered = new ArrayList<>(Math.min(stars.size(), 3000));
        for (StarEntry star : stars) {
            if (CelestialSphereMath.isRenderableStarMagnitude(star.magnitude())) {
                filtered.add(star);
            }
        }
        return filtered;
    }

    public static List<StarEntry> parse(InputStream stream) throws IOException {
        List<StarEntry> result = new ArrayList<>(9100);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int t1 = trimmed.indexOf('\t');
                if (t1 <= 0) {
                    continue;
                }
                int t2 = trimmed.indexOf('\t', t1 + 1);
                if (t2 <= t1 + 1) {
                    continue;
                }
                int t3 = trimmed.indexOf('\t', t2 + 1);
                if (t3 <= t2 + 1 || t3 + 1 >= trimmed.length()) {
                    continue;
                }
                int t4 = trimmed.indexOf('\t', t3 + 1);
                int end4 = t4 >= 0 ? t4 : trimmed.length();
                if (end4 <= t3 + 1) {
                    continue;
                }
                try {
                    double raDeg = Double.parseDouble(trimmed.substring(0, t1));
                    double decDeg = Double.parseDouble(trimmed.substring(t1 + 1, t2));
                    float magnitude = Float.parseFloat(trimmed.substring(t2 + 1, t3));
                    float kelvin = Float.parseFloat(trimmed.substring(t3 + 1, end4));
                    if (Double.isFinite(raDeg) && Double.isFinite(decDeg)
                            && Float.isFinite(magnitude) && Float.isFinite(kelvin)) {
                        result.add(new StarEntry(raDeg, decDeg, magnitude, kelvin));
                    }
                } catch (NumberFormatException ignored) {
                    // Skip malformed row cleanly
                }
            }
        }
        return result;
    }
}
