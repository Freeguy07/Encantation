package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CelestialSphereMathTest {
    private static final float EPS = 1.0e-4F;

    @Test
    void skyConfigDefaultsToRealCelestialStarsAtKharkivCoordinates() {
        assertTrue(EncantationConfig.getLocalRealCelestialStarsEnabled());
        assertEquals(49.9935D, EncantationConfig.getLocalObserverLatitude(), 1.0e-6D);
        assertEquals(36.2304D, EncantationConfig.getLocalObserverLongitude(), 1.0e-6D);
    }

    @Test
    void bundledBsc5CatalogLoadsRealStarsIncludingKeyLandmarks() throws IOException {
        try (InputStream stream = CelestialSphereMathTest.class.getResourceAsStream(
                "/assets/encantation/stars/bsc5_stars.tsv")) {
            assertNotNull(stream, "Bundled BSC5 star catalog resource must exist");
            List<CelestialStarCatalog.StarEntry> stars = CelestialStarCatalog.parse(stream);

            assertTrue(stars.size() > 9000, "Expected full Yale BSC5 catalog (>9000 stars), got " + stars.size());

            // Brightest star in the sky: Sirius (RA ~ 101.29 deg, Dec ~ -16.72 deg, V ~ -1.46)
            CelestialStarCatalog.StarEntry brightest = stars.get(0);
            assertEquals(-1.46F, brightest.magnitude(), 0.05F);
            assertEquals(101.29F, brightest.raDeg(), 0.25F);
            assertEquals(-16.72F, brightest.decDeg(), 0.25F);

            // Verify Polaris (Dec > 89 deg, V ~ 2.0) and Acrux (RA ~ 186.65, Dec ~ -63.1, V ~ 1.3) exist
            boolean hasPolaris = stars.stream()
                    .anyMatch(s -> s.decDeg() > 89.0F && s.magnitude() < 2.5F);
            boolean hasAcrux = stars.stream()
                    .anyMatch(s -> Math.abs(s.raDeg() - 186.65F) < 0.5F
                            && Math.abs(s.decDeg() + 63.10F) < 0.5F
                            && s.magnitude() < 1.6F);
            boolean hasBetelgeuse = stars.stream()
                    .anyMatch(s -> Math.abs(s.raDeg() - 88.79F) < 0.5F
                            && Math.abs(s.decDeg() - 7.41F) < 0.5F
                            && s.kelvin() < 4200.0F);
            boolean hasRigel = stars.stream()
                    .anyMatch(s -> Math.abs(s.raDeg() - 78.63F) < 0.5F
                            && Math.abs(s.decDeg() + 8.20F) < 0.5F
                            && s.kelvin() > 9000.0F);

            assertTrue(hasPolaris, "Catalog must include Polaris near North Celestial Pole");
            assertTrue(hasAcrux, "Catalog must include Acrux in Crux");
            assertTrue(hasBetelgeuse, "Catalog must include warm red supergiant Betelgeuse");
            assertTrue(hasRigel, "Catalog must include hot blue-white supergiant Rigel");
        }
    }

    @Test
    void celestialRotationIsProperOrthonormalRotation() {
        double[] latitudes = {-90.0D, -35.0D, 0.0D, 40.0D, 90.0D};
        double[] lstDegrees = {0.0D, 63.5D, 180.0D, 295.25D};

        for (double lat : latitudes) {
            for (double lstDeg : lstDegrees) {
                Matrix4f rot4 = CelestialSphereMath.buildCelestialRotation(lat, Math.toRadians(lstDeg));
                Matrix3f rot3 = new Matrix3f();
                rot4.get3x3(rot3);

                assertEquals(1.0F, rot3.determinant(), EPS, "Celestial rotation must preserve handedness (det = +1)");

                Matrix3f transpose = new Matrix3f(rot3).transpose();
                Matrix3f product = transpose.mul(rot3);
                assertEquals(1.0F, product.m00, EPS);
                assertEquals(1.0F, product.m11, EPS);
                assertEquals(1.0F, product.m22, EPS);
                assertEquals(0.0F, product.m01, EPS);
                assertEquals(0.0F, product.m02, EPS);
                assertEquals(0.0F, product.m12, EPS);
            }
        }
    }

    @Test
    void northCelestialPoleLandsDueNorthAtObserverLatitude() {
        Vector3f ncp = CelestialSphereMath.equatorialToUnitVector(0.0D, 90.0D);

        // At +40 deg N, NCP is due North (-Z) at altitude 40 deg regardless of sidereal time
        Matrix4f rot40 = CelestialSphereMath.buildCelestialRotation(40.0D, Math.toRadians(123.0D));
        Vector3f ncpAt40 = new Vector3f(ncp);
        rot40.transformDirection(ncpAt40);
        assertEquals(0.0F, ncpAt40.x, EPS);
        assertEquals((float) Math.sin(Math.toRadians(40.0D)), ncpAt40.y, EPS);
        assertEquals((float) -Math.cos(Math.toRadians(40.0D)), ncpAt40.z, EPS);

        // At North Pole (+90 deg), NCP is directly at zenith (+Y)
        Matrix4f rot90 = CelestialSphereMath.buildCelestialRotation(90.0D, Math.toRadians(45.0D));
        Vector3f ncpAt90 = new Vector3f(ncp);
        rot90.transformDirection(ncpAt90);
        assertEquals(0.0F, ncpAt90.x, EPS);
        assertEquals(1.0F, ncpAt90.y, EPS);
        assertEquals(0.0F, ncpAt90.z, EPS);

        // At Equator (0 deg), NCP sits right on the northern horizon (0, 0, -1)
        Matrix4f rot0 = CelestialSphereMath.buildCelestialRotation(0.0D, Math.toRadians(210.0D));
        Vector3f ncpAt0 = new Vector3f(ncp);
        rot0.transformDirection(ncpAt0);
        assertEquals(0.0F, ncpAt0.x, EPS);
        assertEquals(0.0F, ncpAt0.y, EPS);
        assertEquals(-1.0F, ncpAt0.z, EPS);
    }

    @Test
    void equatorialStarsRiseDueEastCulminateOverheadAtEquatorAndSetDueWest() {
        double lstRad = Math.toRadians(90.0D);
        Matrix4f eqRot = CelestialSphereMath.buildCelestialRotation(0.0D, lstRad);

        // RA = LST + 90 deg (Hour Angle = -90 deg) -> Rising due East (+X)
        Vector3f rising = CelestialSphereMath.equatorialToUnitVector(180.0D, 0.0D);
        eqRot.transformDirection(rising);
        assertEquals(1.0F, rising.x, EPS);
        assertEquals(0.0F, rising.y, EPS);
        assertEquals(0.0F, rising.z, EPS);

        // RA = LST (Hour Angle = 0 deg) -> Zenith (+Y) at Equator
        Vector3f zenith = CelestialSphereMath.equatorialToUnitVector(90.0D, 0.0D);
        eqRot.transformDirection(zenith);
        assertEquals(0.0F, zenith.x, EPS);
        assertEquals(1.0F, zenith.y, EPS);
        assertEquals(0.0F, zenith.z, EPS);

        // RA = LST - 90 deg (Hour Angle = +90 deg) -> Setting due West (-X)
        Vector3f setting = CelestialSphereMath.equatorialToUnitVector(0.0D, 0.0D);
        eqRot.transformDirection(setting);
        assertEquals(-1.0F, setting.x, EPS);
        assertEquals(0.0F, setting.y, EPS);
        assertEquals(0.0F, setting.z, EPS);
    }

    @Test
    void southernConstellationVisibilityDependsOnObserverLatitude() {
        Vector3f acrux = CelestialSphereMath.equatorialToUnitVector(186.65D, -63.10D);

        for (int deg = 0; deg < 360; deg += 30) {
            double lst = Math.toRadians(deg);

            // At +40 N, Acrux (dec -63.1) never rises above the horizon
            Vector3f northView = new Vector3f(acrux);
            CelestialSphereMath.buildCelestialRotation(40.0D, lst).transformDirection(northView);
            assertTrue(northView.y < -0.1F, "Acrux should stay below the horizon at 40N");

            // At -35 S (e.g. Sydney/Buenos Aires), Acrux is circumpolar and always above the southern horizon
            Vector3f southView = new Vector3f(acrux);
            CelestialSphereMath.buildCelestialRotation(-35.0D, lst).transformDirection(southView);
            assertTrue(southView.y > 0.1F, "Acrux should remain above the horizon at 35S");
            assertTrue(southView.z > 0.0F, "Acrux should lie toward the South (+Z) sky at 35S");
        }
    }

    @Test
    void longitudeShiftsLocalSiderealTimeAndZenithDotMatchesAltitudeSin() {
        long midnight = 18000L;
        double lstPrime = CelestialSphereMath.localSiderealTimeRadians(midnight, 0.0F, 0.0D);
        double lstEast90 = CelestialSphereMath.localSiderealTimeRadians(midnight, 0.0F, 90.0D);
        double lstWest45 = CelestialSphereMath.localSiderealTimeRadians(midnight, 0.0F, -45.0D);

        double diffEast = ((lstEast90 - lstPrime) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        double diffWest = ((lstPrime - lstWest45) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        assertEquals(Math.toRadians(90.0D), diffEast, 1.0e-5D);
        assertEquals(Math.toRadians(45.0D), diffWest, 1.0e-5D);

        // Verify zenithInEquatorial dot product equals the rotated world Y coordinate
        double lat = 34.05D;
        Vector3f star = CelestialSphereMath.equatorialToUnitVector(101.29D, -16.72D);
        Vector3f zenithEq = CelestialSphereMath.zenithInEquatorial(lat, lstWest45);
        Vector3f rotated = new Vector3f(star);
        CelestialSphereMath.buildCelestialRotation(lat, lstWest45).transformDirection(rotated);

        assertEquals(rotated.y, star.dot(zenithEq), EPS);
    }

    @Test
    void magnitudeScalingAndSpectralTintBehavePhysically() {
        assertTrue(CelestialSphereMath.starHalfSize(-1.46F) > CelestialSphereMath.starHalfSize(2.0F));
        assertTrue(CelestialSphereMath.starHalfSize(2.0F) > CelestialSphereMath.starHalfSize(6.0F));

        assertTrue(CelestialSphereMath.starBaseBrightness(-1.46F) > CelestialSphereMath.starBaseBrightness(2.0F));
        assertTrue(CelestialSphereMath.starBaseBrightness(2.0F) > CelestialSphereMath.starBaseBrightness(6.0F));

        float[] rigelRgb = CelestialSphereMath.starColorFromKelvin(14000.0F);
        float[] betelgeuseRgb = CelestialSphereMath.starColorFromKelvin(3350.0F);

        assertTrue(rigelRgb[2] > rigelRgb[0], "Hot blue star should have higher blue than red channel");
        assertTrue(betelgeuseRgb[0] > betelgeuseRgb[2], "Cool red star should have higher red than blue channel");
    }

    @Test
    void starShimmerFadesBelowHorizonAndCausesIntermittentDisappearAndReappear() {
        // Below horizon always invisible
        assertEquals(0.0F, CelestialSphereMath.starShimmerVisibility(12.0F, 0.35F, 0.2F, -0.05F), EPS);

        // Faint star (high dropout susceptibility) stays mostly lit, but occasionally disappears (== 0) and reappears (> 0.6)
        float faintPhase = CelestialSphereMath.starPhase(5000);
        float faintDropout = CelestialSphereMath.starDropoutSusceptibility(6.0F, 5000);
        int totalSteps = 1200;
        int visibleSteps = 0;
        boolean sawZero = false;
        boolean sawBright = false;
        for (int step = 0; step < totalSteps; step++) {
            float t = step * 0.25F;
            float vis = CelestialSphereMath.starShimmerVisibility(t, faintPhase, faintDropout, 0.65F);
            if (vis <= 0.001F) {
                sawZero = true;
            }
            if (vis >= 0.5F) {
                visibleSteps++;
            }
            if (vis >= 0.6F) {
                sawBright = true;
            }
        }
        assertTrue(sawZero, "Faint star should occasionally disappear");
        assertTrue(sawBright, "Faint star should reappear cleanly");
        assertTrue(visibleSteps > totalSteps * 0.65, "Faint star should stay steadily visible most of the time");

        // Bright landmark star (e.g. Sirius, mag -1.46) shimmers gently while staying brightly visible overhead
        float brightPhase = CelestialSphereMath.starPhase(0);
        float brightDropout = CelestialSphereMath.starDropoutSusceptibility(-1.46F, 0);
        float minVis = Float.MAX_VALUE;
        float maxVis = 0.0F;
        for (int step = 0; step < 300; step++) {
            float t = step * 0.1F;
            float vis = CelestialSphereMath.starShimmerVisibility(t, brightPhase, brightDropout, 0.75F);
            minVis = Math.min(minVis, vis);
            maxVis = Math.max(maxVis, vis);
        }
        assertTrue(minVis > 0.7F, "Bright landmark star should stay steadily bright overhead");
        assertTrue(maxVis - minVis > 0.10F, "Bright landmark star should still visibly shimmer");
    }

    @Test
    void catalogParserSkipsCommentsBlankRowsMalformedAndNonFiniteEntries() throws IOException {
        String tsv = String.join("\n",
                "# Comment header",
                "",
                "   ",
                "101.2871\t-16.7161\t-1.46\t9750",
                "88.7929\t7.4069\t0.50\t3350\textra_ignored_col",
                "only\ttwo\tcols",
                "bad\t10.0\t1.0\t5000",
                "NaN\t10.0\t1.0\t5000",
                "10.0\tInfinity\t1.0\t5000",
                "10.0\t20.0\t-Infinity\t5000",
                "10.0\t20.0\t1.0\tNaN",
                "\t10.0\t1.0\t5000"
        );
        try (InputStream stream = new ByteArrayInputStream(tsv.getBytes(StandardCharsets.UTF_8))) {
            List<CelestialStarCatalog.StarEntry> entries = CelestialStarCatalog.parse(stream);
            assertEquals(2, entries.size());
            assertEquals(101.2871D, entries.get(0).raDeg(), 1.0e-6D);
            assertEquals(-16.7161D, entries.get(0).decDeg(), 1.0e-6D);
            assertEquals(-1.46F, entries.get(0).magnitude(), EPS);
            assertEquals(9750.0F, entries.get(0).kelvin(), EPS);

            assertEquals(88.7929D, entries.get(1).raDeg(), 1.0e-6D);
            assertEquals(3350.0F, entries.get(1).kelvin(), EPS);
        }
    }

    @Test
    void allocationFreeOverloadsMatchReturningOverloadsBitForBit() {
        Vector3f unitOut = new Vector3f();
        Vector3f unitAlloc = CelestialSphereMath.equatorialToUnitVector(123.45D, -37.8D);
        CelestialSphereMath.equatorialToUnitVector(123.45D, -37.8D, unitOut);
        assertEquals(unitAlloc, unitOut);

        Matrix4f rotOut = new Matrix4f();
        Matrix4f rotAlloc = CelestialSphereMath.buildCelestialRotation(42.5D, 1.85D);
        CelestialSphereMath.buildCelestialRotation(42.5D, 1.85D, rotOut);
        assertEquals(rotAlloc, rotOut);

        Vector3f zenithOut = new Vector3f();
        Vector3f zenithAlloc = CelestialSphereMath.zenithInEquatorial(-33.8D, 4.12D);
        CelestialSphereMath.zenithInEquatorial(-33.8D, 4.12D, zenithOut);
        assertEquals(zenithAlloc, zenithOut);

        float[] rgbScratch = new float[3];
        for (float k : new float[]{2200.0F, 3500.0F, 5800.0F, 10000.0F, 30000.0F}) {
            float[] rgbAlloc = CelestialSphereMath.starColorFromKelvin(k);
            CelestialSphereMath.starColorFromKelvin(k, rgbScratch);
            assertEquals(rgbAlloc[0], rgbScratch[0], EPS);
            assertEquals(rgbAlloc[1], rgbScratch[1], EPS);
            assertEquals(rgbAlloc[2], rgbScratch[2], EPS);
        }
    }

    @Test
    void spatialSortKeyCoversAllSixCubeFacesAndClustersNearbyStars() {
        boolean[] seenFaces = new boolean[6];
        Vector3f[] faceDirs = {
                new Vector3f(1.0F, 0.0F, 0.0F),
                new Vector3f(-1.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 1.0F, 0.0F),
                new Vector3f(0.0F, -1.0F, 0.0F),
                new Vector3f(0.0F, 0.0F, 1.0F),
                new Vector3f(0.0F, 0.0F, -1.0F)
        };
        for (Vector3f dir : faceDirs) {
            int key = CelestialSphereMath.spatialSortKey(dir.x, dir.y, dir.z);
            assertTrue(key >= 0 && key < CelestialSphereMath.SPATIAL_BUCKET_COUNT);
            seenFaces[key >>> 8] = true;
        }
        for (boolean seen : seenFaces) {
            assertTrue(seen, "All 6 cube faces must map to distinct face buckets");
        }

        Vector3f starA = CelestialSphereMath.equatorialToUnitVector(88.8D, 7.4D);
        Vector3f starNear = CelestialSphereMath.equatorialToUnitVector(89.1D, 7.6D);
        Vector3f starAntipodal = CelestialSphereMath.equatorialToUnitVector(268.8D, -7.4D);

        int keyA = CelestialSphereMath.spatialSortKey(starA.x, starA.y, starA.z);
        int keyNear = CelestialSphereMath.spatialSortKey(starNear.x, starNear.y, starNear.z);
        int keyAntipodal = CelestialSphereMath.spatialSortKey(starAntipodal.x, starAntipodal.y, starAntipodal.z);

        assertEquals(keyA, keyNear, "Nearby stars within a ~10 deg patch should share a spatial bucket");
        assertNotEquals(keyA >>> 8, keyAntipodal >>> 8, "Antipodal stars must map to opposite cube faces");
    }

    @Test
    void clampingAndKelvinBoundsHandleNonFiniteAndExtremeInputs() {
        assertEquals(49.9935D, CelestialSphereMath.clampLatitude(Double.NaN), 1.0e-6D);
        assertEquals(49.9935D, CelestialSphereMath.clampLatitude(Double.POSITIVE_INFINITY), 1.0e-6D);
        assertEquals(-90.0D, CelestialSphereMath.clampLatitude(-150.0D), 1.0e-6D);
        assertEquals(90.0D, CelestialSphereMath.clampLatitude(150.0D), 1.0e-6D);

        assertEquals(36.2304D, CelestialSphereMath.clampLongitude(Double.NaN), 1.0e-6D);
        assertEquals(36.2304D, CelestialSphereMath.clampLongitude(Double.NEGATIVE_INFINITY), 1.0e-6D);
        assertEquals(-180.0D, CelestialSphereMath.clampLongitude(-250.0D), 1.0e-6D);
        assertEquals(180.0D, CelestialSphereMath.clampLongitude(250.0D), 1.0e-6D);

        float[] clampedLow = CelestialSphereMath.starColorFromKelvin(500.0F);
        float[] minBound = CelestialSphereMath.starColorFromKelvin(2200.0F);
        assertEquals(minBound[0], clampedLow[0], EPS);
        assertEquals(minBound[1], clampedLow[1], EPS);
        assertEquals(minBound[2], clampedLow[2], EPS);

        float[] clampedHigh = CelestialSphereMath.starColorFromKelvin(99999.0F);
        float[] maxBound = CelestialSphereMath.starColorFromKelvin(35000.0F);
        assertEquals(maxBound[0], clampedHigh[0], EPS);
        assertEquals(maxBound[1], clampedHigh[1], EPS);
        assertEquals(maxBound[2], clampedHigh[2], EPS);

        float[] nanColor = CelestialSphereMath.starColorFromKelvin(Float.NaN);
        assertTrue(Float.isFinite(nanColor[0]) && Float.isFinite(nanColor[1]) && Float.isFinite(nanColor[2]));
    }

    @Test
    void starTangentAxesAreOrthonormalAndFaceInwardIncludingAtPoles() {
        double[][] coords = {
                {0.0D, 90.0D},     // North Celestial Pole
                {0.0D, -90.0D},    // South Celestial Pole
                {0.0D, 89.95D},    // Near NCP (Polaris zone)
                {0.0D, 0.0D},      // Vernal Equinox (+X)
                {90.0D, 0.0D},     // RA 6h (+Y)
                {101.29D, -16.72D} // Sirius
        };
        float[] rolls = {0.0F, 0.7F, 2.35F, 5.1F};

        Vector3f unit = new Vector3f();
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        Vector3f cross = new Vector3f();

        for (double[] coord : coords) {
            CelestialSphereMath.equatorialToUnitVector(coord[0], coord[1], unit);
            for (float roll : rolls) {
                CelestialSphereMath.buildStarTangentAxes(unit.x, unit.y, unit.z, roll, right, up);

                assertEquals(1.0F, right.length(), EPS, "Right axis must be unit length");
                assertEquals(1.0F, up.length(), EPS, "Up axis must be unit length");
                assertEquals(0.0F, right.dot(up), EPS, "Tangent axes must be orthogonal");
                assertEquals(0.0F, right.dot(unit), EPS, "Right axis must lie in tangent plane");
                assertEquals(0.0F, up.dot(unit), EPS, "Up axis must lie in tangent plane");

                right.cross(up, cross);
                // Inward-facing CCW quad normal points opposite outward unit direction (-unit)
                assertEquals(-1.0F, cross.dot(unit), EPS, "Quad normal must face inward toward origin");
            }
        }
    }

    @Test
    void frustumSidePlanesCullBehindAndOutsideWhilePreservingVisibleAndFarSpheres() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0D), 16.0F / 9.0F, 0.05F, 128.0F);
        float[] planes = new float[16];
        CelestialSphereMath.extractFrustumSidePlanes(projection, planes);

        // Directly ahead on the celestial sphere
        assertTrue(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 0.0F, -100.0F, 15.0F));
        // Beyond far plane (128): omitted near/far planes keep sky dome immune to low render distance
        assertTrue(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 0.0F, -500.0F, 15.0F));
        // Directly behind the camera
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 0.0F, 100.0F, 15.0F));
        // Far to the left, right, top, and bottom (90 deg off-axis)
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, -100.0F, 0.0F, 0.0F, 15.0F));
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 100.0F, 0.0F, 0.0F, 15.0F));
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 100.0F, 0.0F, 15.0F));
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, -100.0F, 0.0F, 15.0F));

        // Sphere straddling the top frustum edge (vertical half-FOV = 35 deg -> y/z = tan(35) ~ 0.7002 at z=-100)
        assertTrue(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 75.0F, -100.0F, 12.0F));
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(planes, 0.0F, 95.0F, -100.0F, 5.0F));

        // Combined with celestial rotation: looking straight up toward zenith (+Y world) maps +Y to -Z view
        Matrix4f lookUpView = new Matrix4f().rotateX((float) Math.toRadians(-90.0D));
        Matrix4f celestialRot = CelestialSphereMath.buildCelestialRotation(40.0D, Math.toRadians(120.0D));
        Matrix4f clip = new Matrix4f(projection).mul(lookUpView).mul(celestialRot);
        CelestialSphereMath.extractFrustumSidePlanes(clip, planes);

        Vector3f zenithEq = CelestialSphereMath.zenithInEquatorial(40.0D, Math.toRadians(120.0D));
        assertTrue(CelestialSphereMath.isSphereInFrustumSidePlanes(
                planes, zenithEq.x * 100.0F, zenithEq.y * 100.0F, zenithEq.z * 100.0F, 12.0F));
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(
                planes, -zenithEq.x * 100.0F, -zenithEq.y * 100.0F, -zenithEq.z * 100.0F, 12.0F));

        // Looking straight down toward nadir (-Y world) rejects zenith and accepts nadir
        Matrix4f lookDownView = new Matrix4f().rotateX((float) Math.toRadians(90.0D));
        clip.set(projection).mul(lookDownView).mul(celestialRot);
        CelestialSphereMath.extractFrustumSidePlanes(clip, planes);
        assertFalse(CelestialSphereMath.isSphereInFrustumSidePlanes(
                planes, zenithEq.x * 100.0F, zenithEq.y * 100.0F, zenithEq.z * 100.0F, 12.0F));
        assertTrue(CelestialSphereMath.isSphereInFrustumSidePlanes(
                planes, -zenithEq.x * 100.0F, -zenithEq.y * 100.0F, -zenithEq.z * 100.0F, 12.0F));
    }
}
