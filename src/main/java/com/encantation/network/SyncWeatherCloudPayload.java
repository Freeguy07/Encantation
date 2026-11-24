package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.weather.WeatherCloudCoverage;
import com.encantation.weather.WeatherType;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;

/**
 * Syncs the Overworld's current weather type, consecutive-day streak, and target cloud coverage to clients.
 */
public record SyncWeatherCloudPayload(
        int weatherId,
        int streakDays,
        double coverage
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncWeatherCloudPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_weather_cloud"));

    public static final StreamCodec<ByteBuf, SyncWeatherCloudPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SyncWeatherCloudPayload::weatherId,
            ByteBufCodecs.VAR_INT,
            SyncWeatherCloudPayload::streakDays,
            ByteBufCodecs.DOUBLE,
            SyncWeatherCloudPayload::coverage,
            SyncWeatherCloudPayload::new
    );

    @FunctionalInterface
    public interface ClientHandler {
        void onWeatherCloudSync(WeatherType weather, int streakDays, double coverage);
    }

    @Nullable
    private static volatile ClientHandler clientHandler;

    public static void setClientHandler(@Nullable ClientHandler handler) {
        clientHandler = handler;
    }

    public static SyncWeatherCloudPayload of(WeatherType weather, int streakDays) {
        WeatherType safeWeather = weather != null ? weather : WeatherType.CLEAR;
        int safeDays = Math.max(1, streakDays);
        return new SyncWeatherCloudPayload(
                safeWeather.id(),
                safeDays,
                WeatherCloudCoverage.coverageFor(safeWeather, safeDays)
        );
    }

    public static void handleClient(SyncWeatherCloudPayload payload, IPayloadContext context) {
        ClientHandler handler = clientHandler;
        if (handler == null) {
            return;
        }
        WeatherType weather = WeatherType.byId(payload.weatherId());
        int safeDays = Math.max(1, payload.streakDays());
        double coverage = payload.coverage();
        context.enqueueWork(() -> handler.onWeatherCloudSync(weather, safeDays, coverage));
    }

    @Override
    public Type<SyncWeatherCloudPayload> type() {
        return TYPE;
    }
}
