package com.horrortricks.fakeachievementtoast;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class FakeAchievementToastLanguageTest {
   private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d\\$)?s");

   private static JsonObject load(String language) throws IOException {
      String path = "/assets/fakeachievementtoast/lang/" + language + ".json";
      try (Reader reader = new InputStreamReader(FakeAchievementToastLanguageTest.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
         return JsonParser.parseReader(reader).getAsJsonObject();
      }
   }

   @Test
   void englishAndGermanFitTogether() throws IOException {
      JsonObject english = load("en_us");
      JsonObject german = load("de_de");
      assertEquals(english.keySet(), german.keySet());
      for (String key : english.keySet()) {
         assertEquals(placeholders(english, key), placeholders(german, key), key);
         for (JsonObject texts : List.of(english, german)) {
            String text = texts.get(key).getAsString();
            assertFalse(text.isBlank(), key);
            assertFalse(text.contains("\u2013") || text.contains("\u2014"), "dash in " + key);
            assertTrue(text.chars().allMatch(c -> c < 0x2000), "odd character in " + key);
         }
      }
   }

   private static Set<String> placeholders(JsonObject texts, String key) {
      Set<String> found = new TreeSet<>();
      Matcher matcher = PLACEHOLDER.matcher(texts.get(key).getAsString());
      while (matcher.find()) {
         found.add(matcher.group());
      }
      return found;
   }

   /** Every name the code asks for has a title and a description, and nothing is left over. */
   @Test
   void everyToastHasBothTexts() throws IOException {
      JsonObject english = load("en_us");
      Set<String> used = new TreeSet<>();
      for (FakeAchievementToastEntries.Entry entry : FakeAchievementToastEntries.entries()) {
         used.add(entry.key());
         assertEquals(entry.title().replace("{fake}", "%s"), english.get("fakeachievementtoast.toast." + entry.key()).getAsString());
         assertEquals(entry.description().replace("{fake}", "%s"), english.get("fakeachievementtoast.toast." + entry.key() + ".description").getAsString());
      }
      for (FakeAchievementToastPredictions.Kind kind : FakeAchievementToastPredictions.Kind.values()) {
         used.add("prediction." + kind.id());
      }
      Pattern series = Pattern.compile("\"(series\\.[a-z_]+)\"");
      try (Stream<Path> files = Files.walk(Path.of(System.getProperty("sources")))) {
         for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
            Matcher matcher = series.matcher(Files.readString(file));
            while (matcher.find()) {
               used.add(matcher.group(1));
            }
         }
      }
      Set<String> written = new TreeSet<>();
      for (String key : english.keySet()) {
         if (key.startsWith("fakeachievementtoast.toast.") && !key.endsWith(".description")) {
            assertTrue(english.has(key + ".description"), key + " has no description");
            written.add(key.substring("fakeachievementtoast.toast.".length()));
         }
      }
      assertEquals(used, written);
   }

   /**
    * A title that needs a second line only appears after 1.5 seconds. The early advancements are true by then,
    * so their titles have to fit into one line.
    */
   @Test
   void earlyAdvancementsCanBeReadInTime() throws IOException {
      for (String language : List.of("en_us", "de_de")) {
         JsonObject texts = load(language);
         for (FakeAchievementToastPredictions.Kind kind : FakeAchievementToastPredictions.Kind.values()) {
            String title = texts.get("fakeachievementtoast.toast.prediction." + kind.id()).getAsString();
            assertTrue(width(title) <= 125, language + ": " + title + " is " + width(title) + " wide");
         }
      }
   }

   /** Width in the normal font of the game. */
   private static int width(String text) {
      return text.chars().map(c -> switch (c) {
         case 'i', '!', '.', ',', ':', '\'' -> 2;
         case 'l' -> 3;
         case 't', 'I', ' ' -> 4;
         case 'f', 'k' -> 5;
         default -> 6;
      }).sum();
   }
}
