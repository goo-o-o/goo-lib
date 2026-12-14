package com.goo.goo_lib.client.text.effect;

import com.goo.goo_lib.client.particle.gui.GuiParticleSystem;
import com.goo.goo_lib.client.particle.gui.LightningGuiParticle;
import com.goo.goo_lib.client.shader.runtime.RenderContext;
import com.goo.goo_lib.client.text.GlyphVertexData;
import com.goo.goo_lib.util.GLCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import lombok.Builder;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Text effect that spawns crackling, blooming {@link LightningGuiParticle} arcs across and around glyphs
 * via {@link GuiParticleSystem}, composing cleanly with any other {@link TextEffect}.
 */
public class LightningEffect implements TextEffect<LightningEffect.Config> {

    @Override
    public void applyEffect(
            BakedGlyph glyph, GlyphVertexData vertexData, Matrix4f matrix, Style style,
            boolean dropShadow, int index, Font font, float pX, float pY, float dimFactor,
            int codePoint, Config config
    ) {
        if (dropShadow || RenderContext.isRenderingWorld()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        long charHash = Double.doubleToLongBits(pX) ^ Double.doubleToLongBits(pY) ^ (long) index * 31L ^ codePoint;
        long currentTick = System.currentTimeMillis() / 50L;
        if (((currentTick + Math.abs(charHash)) % 3L) != 0L) return;

        if (random.nextFloat() > config.chance()) return;

        Vector3f[] pos = vertexData.positions;
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        Vector3f tmp = new Vector3f();
        for (int i = 0; i < 4; i++) {
            matrix.transformPosition(pos[i].x, pos[i].y, pos[i].z, tmp);
            if (tmp.x < minX) minX = tmp.x;
            if (tmp.x > maxX) maxX = tmp.x;
            if (tmp.y < minY) minY = tmp.y;
            if (tmp.y > maxY) maxY = tmp.y;
        }

        if (maxX - minX < 0.5F || maxY - minY < 0.5F) return;

        float scaleX = Mth.sqrt(matrix.m00() * matrix.m00() + matrix.m01() * matrix.m01());
        float scaleY = Mth.sqrt(matrix.m10() * matrix.m10() + matrix.m11() * matrix.m11());
        float scale = Math.max(0.25F, 0.5F * (scaleX + scaleY));

        float sx = random.nextFloat(minX, maxX);
        float sy = random.nextFloat(minY, maxY);
        float angle = random.nextFloat(0.0F, Mth.TWO_PI);
        float len = config.length() * scale * random.nextFloat(0.65F, 1.35F);
        float ex = sx + Mth.cos(angle) * len;
        float ey = sy + Mth.sin(angle) * len;

        LightningGuiParticle particle = new LightningGuiParticle(
                sx, sy, ex, ey, 402,
                config.lifetime(),
                config.thickness() * scale,
                config.coreColor(),
                config.outerColor(),
                config.coreRatio(),
                2.2F,
                config.additive(),
                config.bloomIntensity(),
                1.0F
        );
        GuiParticleSystem.getInstance().add(particle);
    }

    @Override
    public MapCodec<Config> codec() {
        return Config.CODEC;
    }

    @Builder
    public record Config(
            Integer coreColor,
            Integer outerColor,
            float chance,
            float thickness,
            float length,
            int lifetime,
            float bloomIntensity,
            float coreRatio,
            boolean additive
    ) {
        public static final MapCodec<Config> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                GLCodecs.UNIVERSAL_COLOR_CODEC.optionalFieldOf("core_color", 0xFFFFFFFF).forGetter(Config::coreColor),
                GLCodecs.UNIVERSAL_COLOR_CODEC.optionalFieldOf("outer_color", 0xFF38D6FF).forGetter(Config::outerColor),
                Codec.FLOAT.optionalFieldOf("chance", 0.04F).forGetter(Config::chance),
                Codec.FLOAT.optionalFieldOf("thickness", 1.2F).forGetter(Config::thickness),
                Codec.FLOAT.optionalFieldOf("length", 10.0F).forGetter(Config::length),
                Codec.INT.optionalFieldOf("lifetime", 4).forGetter(Config::lifetime),
                Codec.FLOAT.optionalFieldOf("bloom_intensity", 0.75F).forGetter(Config::bloomIntensity),
                Codec.FLOAT.optionalFieldOf("core_ratio", 0.42F).forGetter(Config::coreRatio),
                Codec.BOOL.optionalFieldOf("additive", true).forGetter(Config::additive)
        ).apply(inst, Config::new));
    }
}
