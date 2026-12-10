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

    @Test
    void endDomeFlipsLatitudeLongitudeAndRotatesOppositeToOverworld() {
        double owLat = 49.9935D;
        double owLon = 36.2304D;
        double endLat = CelestialSphereMath.oppositeLatitude(owLat);
        double endLon = CelestialSphereMath.oppositeLongitude(owLon);

        assertEquals(-49.9935D, endLat, 1.0e-6D);
        assertEquals(-143.7696D, endLon, 1.0e-6D);
        assertEquals(180.0D, CelestialSphereMath.oppositeLongitude(0.0D), 1.0e-6D);
        assertEquals(0.0D, CelestialSphereMath.oppositeLongitude(180.0D), 1.0e-6D);
        assertEquals(0.0D, CelestialSphereMath.oppositeLongitude(-180.0D), 1.0e-6D);

        // At Day 0 Noon (6000), End zenith is exact antipode (-zenith) of Overworld zenith, flipping every star's altitude
        double owLst0 = CelestialSphereMath.localSiderealTimeRadians(6000L, 0.0F, owLon);
        double endLst0 = CelestialSphereMath.endLocalSiderealTimeRadians(6000L, 0.0F, owLon);
        Vector3f owZenith = CelestialSphereMath.zenithInEquatorial(owLat, owLst0);
        Vector3f endZenith = CelestialSphereMath.zenithInEquatorial(endLat, endLst0);
        assertEquals(-owZenith.x, endZenith.x, EPS);
        assertEquals(-owZenith.y, endZenith.y, EPS);
        assertEquals(-owZenith.z, endZenith.z, EPS);

        // Advancing time moves Overworld LST forward and End LST backward by the exact same angular delta
        double owLstLater = CelestialSphereMath.localSiderealTimeRadians(9000L, 0.0F, owLon);
        double endLstLater = CelestialSphereMath.endLocalSiderealTimeRadians(9000L, 0.0F, owLon);
        double owDelta = ((owLstLater - owLst0) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        double endBackDelta = ((endLst0 - endLstLater) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        assertEquals(owDelta, endBackDelta, 1.0e-5D);
        assertTrue(owDelta > 0.5D, "Expected significant sidereal rotation over 3000 ticks");

        // End rotation matrix remains a proper SO(3) rotation (det = +1)
        Matrix4f endRot = CelestialSphereMath.buildCelestialRotation(endLat, endLstLater);
        Matrix3f endRot3 = new Matrix3f();
        endRot.get3x3(endRot3);
        assertEquals(1.0F, endRot3.determinant(), EPS);
    }

    @Test
    void endStarPaletteProducesPurplePinkAndRareBlueShades() {
        int purpleCount = 0;
        int pinkCount = 0;
        int blueCount = 0;
        int total = 4000;
        float[] rgb = new float[3];

        for (int i = 0; i < total; i++) {
            float kelvin = 3000.0F + (i % 12) * 1500.0F;
            CelestialSphereMath.endStarColor(kelvin, i, rgb);
            float[] alloc = CelestialSphereMath.endStarColor(kelvin, i);
            assertEquals(alloc[0], rgb[0], EPS);
            assertEquals(alloc[1], rgb[1], EPS);
            assertEquals(alloc[2], rgb[2], EPS);

            assertTrue(rgb[0] >= 0.0F && rgb[0] <= 1.0F);
            assertTrue(rgb[1] >= 0.0F && rgb[1] <= 1.0F);
            assertTrue(rgb[2] >= 0.0F && rgb[2] <= 1.0F);

            if (rgb[2] > rgb[1] && rgb[1] > rgb[0]) {
                blueCount++;
            } else if (rgb[0] >= rgb[2] && rgb[2] > rgb[1]) {
                pinkCount++;
            } else if (rgb[2] > rgb[0] && rgb[0] > rgb[1]) {
                purpleCount++;
            }
        }

        double purpleFrac = (double) purpleCount / total;
        double pinkFrac = (double) pinkCount / total;
        double blueFrac = (double) blueCount / total;

        assertTrue(purpleFrac > 0.45D && purpleFrac < 0.60D, "Expected ~52% purple stars, got " + purpleFrac);
        assertTrue(pinkFrac > 0.28D && pinkFrac < 0.44D, "Expected ~36% pink stars, got " + pinkFrac);
        assertTrue(blueFrac > 0.07D && blueFrac < 0.18D, "Expected ~12% rare blue stars, got " + blueFrac);
        assertEquals(total, purpleCount + pinkCount + blueCount, "Every End star must fall cleanly into purple, pink, or blue");
    }

    @Test
    void cubeFaceOfMatchesSpatialSortKeyFaceBitsAcrossSphere() {
        Vector3f unit = new Vector3f();
        for (int ra = 0; ra < 360; ra += 15) {
            for (int dec = -85; dec <= 85; dec += 17) {
                CelestialSphereMath.equatorialToUnitVector(ra, dec, unit);
                int expectedFace = CelestialSphereMath.spatialSortKey(unit.x, unit.y, unit.z) >>> 8;
                int actualFace = CelestialSphereMath.cubeFaceOf(unit.x, unit.y, unit.z);
                assertEquals(expectedFace, actualFace,
                        "cubeFaceOf must match spatialSortKey >>> 8 at RA=" + ra + ", Dec=" + dec);
            }
        }
    }

    @Test
    void findIsolatedBrightStarIndicesRejectsNeighborsAcrossCubeFaceSeams() {
        // Star 0 (+X face) and Star 1 (+Y face) sit 0.15 deg apart right across the |x| == |y| cube-face seam.
        double seamAngleA = Math.toRadians(44.925D);
        double seamAngleB = Math.toRadians(45.075D);
        // Star 2 is well isolated on the -Z face.
        // Star 3 is faint (mag 6.0 > maxMagnitude 5.2), so it is excluded from candidates.
        // Star 4 is bright on +Z face with faint Star 5 sitting 0.10 deg away (should still disqualify Star 4).
        double poleOffset = Math.toRadians(0.10D);

        float[] unitCoords = {
                (float) Math.cos(seamAngleA), (float) Math.sin(seamAngleA), 0.0F,
                (float) Math.cos(seamAngleB), (float) Math.sin(seamAngleB), 0.0F,
                0.0F, 0.0F, -1.0F,
                -1.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F,
                (float) Math.sin(poleOffset), 0.0F, (float) Math.cos(poleOffset)
        };
        float[] magnitudes = {2.0F, 2.5F, 1.5F, 6.0F, 1.8F, 6.4F};

        // Sanity-check that Star 0 and Star 1 truly lie on different cube faces
        assertNotEquals(
                CelestialSphereMath.cubeFaceOf(unitCoords[0], unitCoords[1], unitCoords[2]),
                CelestialSphereMath.cubeFaceOf(unitCoords[3], unitCoords[4], unitCoords[5])
        );

        float cos040 = (float) Math.cos(Math.toRadians(0.40D));
        int[] isolated = CelestialSphereMath.findIsolatedBrightStarIndices(unitCoords, magnitudes, 6, 5.2F, cos040);

        assertEquals(1, isolated.length, "Only the genuinely isolated bright star (index 2) should pass");
        assertEquals(2, isolated[0]);
    }

    @Test
    void renderableCatalogFilterRemovesVeryDimTinyStarsAndPreservesLandmarks() throws IOException {
        try (InputStream stream = CelestialSphereMathTest.class.getResourceAsStream(
                "/assets/encantation/stars/bsc5_stars.tsv")) {
            assertNotNull(stream);
            List<CelestialStarCatalog.StarEntry> raw = CelestialStarCatalog.parse(stream);
            List<CelestialStarCatalog.StarEntry> filtered = CelestialStarCatalog.filterRenderable(raw);

            assertTrue(filtered.size() < raw.size() / 2,
                    "Filtering V <= 5.5 should remove more than half of the dim BSC5 catalog, got " + filtered.size());
            assertTrue(filtered.size() > 2000 && filtered.size() < 3500,
                    "Expected ~2,887 renderable stars at V <= 5.5, got " + filtered.size());

            int[] perFaceCounts = new int[CelestialSphereMath.CUBE_FACE_COUNT];
            Vector3f unit = new Vector3f();
            for (CelestialStarCatalog.StarEntry star : filtered) {
                assertTrue(star.magnitude() <= CelestialSphereMath.MAX_RENDERED_STAR_MAGNITUDE,
                        "Filtered star exceeded magnitude cutoff: " + star.magnitude());
                CelestialSphereMath.equatorialToUnitVector(star.raDeg(), star.decDeg(), unit);
                perFaceCounts[CelestialSphereMath.cubeFaceOf(unit.x, unit.y, unit.z)]++;
            }
            for (int face = 0; face < perFaceCounts.length; face++) {
                assertTrue(perFaceCounts[face] > 200,
                        "Each cube face should retain ample stars for balanced sky coverage, face " + face + " had " + perFaceCounts[face]);
            }

            // Key bright landmarks remain intact
            assertEquals(-1.46F, filtered.get(0).magnitude(), 0.05F);
            assertTrue(filtered.stream().anyMatch(s -> s.decDeg() > 89.0F && s.magnitude() < 2.5F), "Polaris must remain");
            assertTrue(filtered.stream().anyMatch(s -> Math.abs(s.raDeg() - 186.65F) < 0.5F && s.magnitude() < 1.6F), "Acrux must remain");

            // Cutoff boundary & non-finite handling
            assertTrue(CelestialSphereMath.isRenderableStarMagnitude(CelestialSphereMath.MAX_RENDERED_STAR_MAGNITUDE));
            assertFalse(CelestialSphereMath.isRenderableStarMagnitude(CelestialSphereMath.MAX_RENDERED_STAR_MAGNITUDE + 0.01F));
            assertFalse(CelestialSphereMath.isRenderableStarMagnitude(Float.NaN));
            assertFalse(CelestialSphereMath.isRenderableStarMagnitude(Float.NEGATIVE_INFINITY));
        }
    }

    @Test
    void starVisibilityScaleDimsRemainingStarsUniformlyAndClampsInputs() {
        assertEquals(0.0F, CelestialSphereMath.scaleStarVisibility(0.0F), EPS);
        assertEquals(0.0F, CelestialSphereMath.scaleStarVisibility(-0.5F), EPS);
        assertEquals(0.0F, CelestialSphereMath.scaleStarVisibility(Float.NaN), EPS);
        assertEquals(CelestialSphereMath.STAR_BRIGHTNESS_SCALE, CelestialSphereMath.scaleStarVisibility(1.0F), EPS);
        assertEquals(CelestialSphereMath.STAR_BRIGHTNESS_SCALE, CelestialSphereMath.scaleStarVisibility(2.0F), EPS);
        assertEquals(0.5F * CelestialSphereMath.STAR_BRIGHTNESS_SCALE, CelestialSphereMath.scaleStarVisibility(0.5F), EPS);
        assertTrue(CelestialSphereMath.STAR_BRIGHTNESS_SCALE > 0.65F && CelestialSphereMath.STAR_BRIGHTNESS_SCALE < 0.90F,
                "Remaining stars should be slightly dimmer without disappearing");
    }

    @Test
    void moonDepthOccluderMatchesOpaqueBodyProjectionAndStaysInFrontOfStars() {
        assertEquals(5.0F, CelestialSphereMath.moonOpaqueHalfSize(20.0F), EPS);
        assertEquals(7.5F, CelestialSphereMath.moonOpaqueHalfSize(30.0F), EPS);
        assertEquals(0.0F, CelestialSphereMath.moonOpaqueHalfSize(0.0F), EPS);
        assertEquals(0.0F, CelestialSphereMath.moonOpaqueHalfSize(-20.0F), EPS);
        assertEquals(0.0F, CelestialSphereMath.moonOpaqueHalfSize(Float.NaN), EPS);
        assertEquals(0.0F, CelestialSphereMath.moonOpaqueHalfSize(Float.POSITIVE_INFINITY), EPS);

        float occY = CelestialSphereMath.moonOccluderY();
        assertEquals(-90.0F, occY, EPS);

        for (float moonQuadSize : new float[]{20.0F, 30.0F, 40.0F, 60.0F}) {
            float bodyHalf = CelestialSphereMath.moonOpaqueHalfSize(moonQuadSize);
            float occHalf = CelestialSphereMath.moonOccluderHalfSize(moonQuadSize);

            // Perspective projection (x / |y|) must match the exact 8x8 Moon body at y = -100
            assertEquals(bodyHalf / CelestialSphereMath.MOON_QUAD_DISTANCE, occHalf / Math.abs(occY), EPS);

            // Even the farthest corner of the occluder quad must lie strictly closer than the radius-100 star sphere
            float cornerDist = (float) Math.sqrt((double) occY * occY + 2.0D * occHalf * occHalf);
            assertTrue(cornerDist < CelestialSphereMath.STAR_SPHERE_RADIUS - 1.0F,
                    "Moon occluder corner must remain strictly inside the star sphere, got " + cornerDist);
        }
    }

    @Test
    void precisionSafeSiderealOverloadsMatchLegacyAndStayMonotonicAt100MTicks() {
        double lon = 36.2304D;
        for (long dayTime : new long[]{0L, 6000L, 18000L, 23999L, 123456L}) {
            double legacy = CelestialSphereMath.localSiderealTimeRadians(dayTime, 0.5F, lon);
            double split = CelestialSphereMath.localSiderealTimeRadians(dayTime, 0.5D, lon);
            assertEquals(legacy, split, 1.0E-12D);

            double legacyEnd = CelestialSphereMath.endLocalSiderealTimeRadians(dayTime, 0.5F, lon);
            double splitEnd = CelestialSphereMath.endLocalSiderealTimeRadians(dayTime, 0.5D, lon);
            assertEquals(legacyEnd, splitEnd, 1.0E-12D);
        }

        long huge = 100_000_000L;
        double lst0 = CelestialSphereMath.localSiderealTimeRadians(huge, 0.0D, lon);
        double lstHalf = CelestialSphereMath.localSiderealTimeRadians(huge, 0.5D, lon);
        double lst1 = CelestialSphereMath.localSiderealTimeRadians(huge, 1.0D, lon);
        double step1 = ((lstHalf - lst0) % (Math.PI * 2.0D) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        double step2 = ((lst1 - lstHalf) % (Math.PI * 2.0D) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        assertTrue(step1 > 0.0D && step2 > 0.0D, "Sidereal time must advance smoothly at 100M ticks");
        assertEquals(step1, step2, 1.0E-10D, "Equal sub-tick increments must produce equal sidereal steps");
    }
}
