package com.encantation.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

public final class WetTintBufferSource implements MultiBufferSource {
    private final MultiBufferSource delegate;
    private final float shade;

    public WetTintBufferSource(MultiBufferSource delegate, float shade) {
        this.delegate = delegate;
        this.shade = shade;
    }

    public static VertexConsumer wrap(VertexConsumer delegate, float shade) {
        return new TintingVertexConsumer(delegate, shade);
    }

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return wrap(this.delegate.getBuffer(renderType), this.shade);
    }

    private static final class TintingVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float shade;

        private TintingVertexConsumer(VertexConsumer delegate, float shade) {
            this.delegate = delegate;
            this.shade = shade;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public void addVertex(
                float x,
                float y,
                float z,
                int color,
                float u,
                float v,
                int packedOverlay,
                int packedLight,
                float normalX,
                float normalY,
                float normalZ
        ) {
            int r = Mth.clamp(Math.round(FastColor.ARGB32.red(color) * this.shade), 0, 255);
            int g = Mth.clamp(Math.round(FastColor.ARGB32.green(color) * this.shade), 0, 255);
            int b = Mth.clamp(Math.round(FastColor.ARGB32.blue(color) * this.shade), 0, 255);
            int a = FastColor.ARGB32.alpha(color);
            this.delegate.addVertex(
                    x,
                    y,
                    z,
                    FastColor.ARGB32.color(a, r, g, b),
                    u,
                    v,
                    packedOverlay,
                    packedLight,
                    normalX,
                    normalY,
                    normalZ
            );
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            int r = Mth.clamp(Math.round(red * this.shade), 0, 255);
            int g = Mth.clamp(Math.round(green * this.shade), 0, 255);
            int b = Mth.clamp(Math.round(blue * this.shade), 0, 255);
            this.delegate.setColor(r, g, b, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            this.delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            this.delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            this.delegate.setNormal(normalX, normalY, normalZ);
            return this;
        }

        @Override
        public VertexConsumer misc(VertexFormatElement element, int... rawData) {
            this.delegate.misc(element, rawData);
            return this;
        }
    }
}
