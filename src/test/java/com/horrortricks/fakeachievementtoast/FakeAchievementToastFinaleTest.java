package com.horrortricks.fakeachievementtoast;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class FakeAchievementToastFinaleTest {
   @Test
   void silenceComesFirstAndEverythingIsBackAtTheEnd() {
      assertEquals(1.0F, FakeAchievementToastFinale.soundVolume(0));
      assertEquals(1.0F, FakeAchievementToastFinale.torchBrightness(FakeAchievementToastFinale.SOUND_GONE, false));
      for (int tick = FakeAchievementToastFinale.SOUND_GONE; tick <= FakeAchievementToastFinale.SOUND_RETURNS; tick++) {
         assertEquals(0.0F, FakeAchievementToastFinale.soundVolume(tick), "sound at " + tick);
      }
      for (int tick = FakeAchievementToastFinale.TORCHES_OUT; tick <= FakeAchievementToastFinale.TORCHES_BACK; tick++) {
         assertEquals(0.0F, FakeAchievementToastFinale.torchBrightness(tick, false), "light at " + tick);
         assertEquals(0.0F, FakeAchievementToastFinale.torchBrightness(tick, true), "calm light at " + tick);
      }
      assertTrue(
         FakeAchievementToastFinale.LAST_TOAST > FakeAchievementToastFinale.TORCHES_OUT
            && FakeAchievementToastFinale.LAST_TOAST < FakeAchievementToastFinale.TORCHES_BACK,
         "the last toast has to appear in the dark"
      );
      assertEquals(1.0F, FakeAchievementToastFinale.soundVolume(FakeAchievementToastFinale.END));
      assertEquals(1.0F, FakeAchievementToastFinale.torchBrightness(FakeAchievementToastFinale.END, false));
      assertEquals(1.0F, FakeAchievementToastFinale.torchBrightness(FakeAchievementToastFinale.END, true));
   }

   /** More than three flashes a second can hurt people. */
   @Test
   void flickerIsNeverAStrobe() {
      for (int start = 0; start <= FakeAchievementToastFinale.END - 20; start++) {
         assertTrue(flashes(start, false) <= 2, "flashes in the second from tick " + start + ": " + flashes(start, false));
         assertEquals(0, flashes(start, true) / 2, "the calm version flickers at " + start);
      }
   }

   private static int flashes(int start, boolean calm) {
      int flashes = 0;
      for (int tick = start + 1; tick < start + 20; tick++) {
         float before = FakeAchievementToastFinale.torchBrightness(tick - 1, calm);
         float here = FakeAchievementToastFinale.torchBrightness(tick, calm);
         float after = FakeAchievementToastFinale.torchBrightness(tick + 1, calm);
         if (here < before && here < after) {
            flashes++;
         }
      }
      return flashes;
   }
}
