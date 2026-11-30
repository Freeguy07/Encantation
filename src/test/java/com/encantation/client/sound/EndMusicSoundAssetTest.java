package com.encantation.client.sound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EndMusicSoundAssetTest {

    private static final FileToIdConverter SOUND_LISTER = new FileToIdConverter("sounds", ".ogg");

    @Test
    void endMusicAppendsStreamedOggVorbisTrackWithoutReplacingVanillaPool() throws IOException {
        ClassLoader classLoader = EndMusicSoundAssetTest.class.getClassLoader();
        JsonObject root;
        try (InputStream stream = classLoader.getResourceAsStream("assets/minecraft/sounds.json")) {
            assertNotNull(stream, "assets/minecraft/sounds.json must exist on the classpath");
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(reader).getAsJsonObject();
            }
        }

        assertTrue(root.has("music.end"), "music.end entry must be defined in assets/minecraft/sounds.json");
        JsonObject endMusic = root.getAsJsonObject("music.end");
        assertFalse(
                endMusic.has("replace") && endMusic.get("replace").getAsBoolean(),
                "music.end must append to vanilla's End music pool rather than replacing it"
        );

        JsonArray sounds = endMusic.getAsJsonArray("sounds");
        assertNotNull(sounds, "music.end must contain a sounds array");

        ResourceLocation expectedLocation = ResourceLocation.fromNamespaceAndPath("encantation", "music/end/tanki_online_moon");
        JsonObject moonEntry = null;
        for (JsonElement element : sounds) {
            if (element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                if (expectedLocation.equals(ResourceLocation.parse(obj.get("name").getAsString()))) {
                    moonEntry = obj;
                    break;
                }
            }
        }

        assertNotNull(moonEntry, "Expected Tanki Online Moon track to be registered under music.end");
        assertTrue(
                moonEntry.has("stream") && moonEntry.get("stream").getAsBoolean(),
                "End music track should be streamed to avoid decoding the whole song into RAM"
        );
        if (moonEntry.has("type")) {
            assertEquals("file", moonEntry.get("type").getAsString());
        }

        ResourceLocation soundFile = SOUND_LISTER.idToFile(expectedLocation);
        String resourcePath = "assets/" + soundFile.getNamespace() + "/" + soundFile.getPath();
        try (InputStream oggStream = classLoader.getResourceAsStream(resourcePath)) {
            assertNotNull(oggStream, "Sound file must exist at " + resourcePath);
            byte[] header = oggStream.readNBytes(128);
            assertTrue(header.length >= 36, "Ogg file header is unexpectedly short");
            assertEquals("OggS", new String(header, 0, 4, StandardCharsets.US_ASCII), "Audio file must have OggS container magic");
            String headerAscii = new String(header, StandardCharsets.ISO_8859_1);
            assertTrue(headerAscii.contains("\u0001vorbis"), "Audio file must use Ogg Vorbis encoding supported by Minecraft");
        }
    }
}
