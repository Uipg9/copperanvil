package dev.brian.copperanvil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** 26.3 loot tables use a single {@code "condition": {"type": ...}}, not the old {@code "conditions": [...]}. */
class LootTableFormatTest {
	private static final Path BLOCKS = Path.of("src/main/resources/data/copperanvil/loot_table/blocks");

	@Test
	void everyStageHasA26_3LootTableDroppingItself() throws IOException {
		List<Path> files;
		try (Stream<Path> s = Files.list(BLOCKS)) {
			files = s.filter(p -> p.toString().endsWith(".json")).toList();
		}
		for (WearPolicy.Stage stage : WearPolicy.Stage.values()) {
			assertTrue(Files.exists(BLOCKS.resolve(stage.path() + ".json")), "missing loot table for " + stage.path());
		}
		for (Path p : files) {
			String raw = Files.readString(p);
			assertFalse(raw.contains("\"conditions\""), p + ": old \"conditions\" array");
			assertFalse(raw.matches("(?s).*\"condition\"\\s*:\\s*\"minecraft:.*"),
				p + ": old \"condition\": \"minecraft:...\" string");
			JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
			assertEquals("minecraft:block", json.get("type").getAsString(), p + " type");
			String expectedItem = "copperanvil:" + p.getFileName().toString().replace(".json", "");
			for (JsonElement poolEl : json.getAsJsonArray("pools")) {
				JsonObject pool = poolEl.getAsJsonObject();
				JsonObject condition = pool.getAsJsonObject("condition");
				assertEquals("minecraft:survives_explosion", condition.get("type").getAsString(), p + " condition");
				JsonObject entry = pool.getAsJsonArray("entries").get(0).getAsJsonObject();
				assertEquals("minecraft:item", entry.get("type").getAsString(), p + " entry type");
				assertEquals(expectedItem, entry.get("name").getAsString(), p + " should drop itself");
			}
		}
	}
}
