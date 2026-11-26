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
 * Syncs the Overworld's current weather type and target cloud coverage to clients.
 */
public record SyncWeatherCloudPayload(
        int weatherId,
        double coverage
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncWeatherCloudPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_weather_cloud"));

    public static final StreamCodec<ByteBuf, SyncWeatherCloudPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SyncWeatherCloudPayload::weatherId,
            ByteBufCodecs.DOUBLE,
            SyncWeatherCloudPayload::coverage,
            SyncWeatherCloudPayload::new
    );

    @FunctionalInterface
    public interface ClientHandler {
        void onWeatherCloudSync(WeatherType weather, double coverage);
    }

    @Nullable
    private static volatile ClientHandler clientHandler;

    public static void setClientHandler(@Nullable ClientHandler handler) {
        clientHandler = handler;
    }

    public static SyncWeatherCloudPayload of(WeatherType weather) {
        WeatherType safeWeather = weather != null ? weather : WeatherType.CLEAR;
        return new SyncWeatherCloudPayload(
                safeWeather.id(),
                WeatherCloudCoverage.coverageFor(safeWeather)
        );
    }

    public static void handleClient(SyncWeatherCloudPayload payload, IPayloadContext context) {
        ClientHandler handler = clientHandler;
        if (handler == null) {
            return;
        }
        WeatherType weather = WeatherType.byId(payload.weatherId());
        double coverage = payload.coverage();
        context.enqueueWork(() -> handler.onWeatherCloudSync(weather, coverage));
    }

    @Override
    public Type<SyncWeatherCloudPayload> type() {
        return TYPE;
    }
}
