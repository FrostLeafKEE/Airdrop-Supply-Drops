package com.prtsnote.airdrop.config;

import com.google.gson.JsonParser;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FabricConfigTest {
    @TempDir Path dir;

    @Test void onlyAcceptBuiltMinecraftVersion() throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/fabric.mod.json"), StandardCharsets.UTF_8)) {
            var metadata = JsonParser.parseReader(reader).getAsJsonObject();
            String target = metadata.get("version").getAsString().split("\\+fabric-")[1];
            var requirement = VersionPredicate.parse(metadata.getAsJsonObject("depends").get("minecraft").getAsString());
            assertTrue(requirement.test(Version.parse(target)));
            assertFalse(requirement.test(Version.parse(target.substring(0, target.lastIndexOf('.') + 1) + "2")));
        }
    }

    @Test void preserveExistingTextAndFillMissingKeysInTheirOwnTables() throws IOException {
        var config = new TomlConfig();
        var enabled = config.define("", "enabled", "", true);
        config.define("", "new_key", "New option", true);
        var dims = config.defineStringList("", "dimensions", "", List.of(), x -> true);
        config.define("signal_tube", "visible", "", true);
        config.define("extra", "marker", "", false);
        Path path = dir.resolve("test.toml");
        String root = "\uFEFF# User note\r\nenabled = false # keep\r\ncustom = 42\r\n"
                + "dimensions = [\r\n  \"#test:allowed\", # tag\r\n  \"minecraft:overworld\"\r\n]\r\n";
        String signal = "[signal_tube] # do not duplicate\r\nrange = 77.0\r\n";
        String other = "[third_party]\r\nkey = \"#abc\"";
        String original = root + signal + other;
        Files.writeString(path, original);
        config.load(path);
        assertFalse(enabled.get());
        assertEquals(List.of("#test:allowed", "minecraft:overworld"), dims.get());
        String merged = Files.readString(path);
        assertTrue(merged.contains(root + "# New option\r\nnew_key = true\r\n" + signal + "visible = true\r\n" + other));
        assertTrue(merged.contains("[extra]\r\nmarker = false\r\n"));
        assertEquals(original, Files.readString(dir.resolve("test.toml.bak")));
        config.load(path);
        assertEquals(merged, Files.readString(path));
        try (var files = Files.list(dir)) {
            assertEquals(2, files.count());
        }
    }

    @Test void createCompleteConfigOnce() throws IOException {
        var config = new TomlConfig();
        config.define("", "enabled", "", true);
        config.define("signal_tube", "active", "", false);
        Path path = dir.resolve("serverconfig/server.toml");
        config.load(path);
        assertEquals("enabled = true\n\n[signal_tube]\nactive = false\n", Files.readString(path));
        config.load(path);
        assertFalse(Files.exists(path.resolveSibling("server.toml.bak")));
    }

    @Test void doNotOverwriteUnreadableOrAmbiguousInput() throws IOException {
        var config = new TomlConfig();
        config.define("", "enabled", "", true);
        Path path = dir.resolve("client.toml");
        for (String source : List.of("unknown = [\n", "broken header\n", "unknown = \"\"\"\n[section]\n\"\"\"")) {
            Files.writeString(path, source);
            config.load(path);
            assertEquals(source, Files.readString(path));
        }
        byte[] invalidUtf8 = {(byte) 0xff, (byte) 0x80};
        Files.write(path, invalidUtf8);
        config.load(path);
        assertArrayEquals(invalidUtf8, Files.readAllBytes(path));
    }

    @Test void preservePriorBackupAndInvalidUserValue() throws IOException {
        Path path = dir.resolve("client.toml");
        Files.writeString(dir.resolve("client.toml.bak"), "older backup");
        Files.writeString(path, "enabled = bad # keep");
        var config = new TomlConfig();
        var enabled = config.define("", "enabled", "", true);
        config.define("", "other", "", false);
        config.load(path);
        assertTrue(enabled.get());
        assertEquals("enabled = bad # keep\nother = false\n", Files.readString(path));
        assertEquals("older backup", Files.readString(dir.resolve("client.toml.bak")));
    }
}