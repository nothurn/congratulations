package com.horrortricks.fakeachievementtoast;

import net.minecraft.util.Mth;

/**
 * The timing of what happens after 7/7, in client ticks: the sound fades out, the torches in view flicker and go out,
 * the last toast appears in the dark, then light and sound come back. All of it is display and volume, never a block.
 */
public final class FakeAchievementToastFinale {
   public static final int SOUND_FADES = 50;
   public static final int SOUND_GONE = 80;
   public static final int TORCHES_FLICKER = 90;
   public static final int TORCHES_OUT = 162;
   public static final int LAST_TOAST = 186;
   public static final int TORCHES_BACK = 222;
   public static final int TORCHES_STEADY = 234;
   public static final int SOUND_RETURNS = 250;
   public static final int END = 310;

   /** Tick and brightness. Slower than two dips a second, so it never turns into a strobe. */
   private static final float[][] FLICKER = {
      {TORCHES_FLICKER, 1.0F}, {96, 0.55F}, {100, 0.9F}, {108, 0.7F}, {112, 1.0F}, {124, 0.35F}, {128, 0.8F}, {136, 0.5F}, {142, 0.95F},
      {150, 0.25F}, {154, 0.6F}, {TORCHES_OUT, 0.0F}, {TORCHES_BACK, 0.0F}, {225, 0.6F}, {228, 0.35F}, {TORCHES_STEADY, 1.0F}
   };
   /** For players who turned lightning flashes off: the light only fades out and back in once. */
   private static final float[][] CALM = {{TORCHES_FLICKER, 1.0F}, {TORCHES_OUT, 0.0F}, {TORCHES_BACK, 0.0F}, {SOUND_RETURNS, 1.0F}};
   private static final float[][] SOUND = {{SOUND_FADES, 1.0F}, {SOUND_GONE, 0.0F}, {SOUND_RETURNS, 0.0F}, {END, 1.0F}};

   private FakeAchievementToastFinale() {
   }

   public static float torchBrightness(int tick, boolean calm) {
      return at(calm ? CALM : FLICKER, tick);
   }

   public static float soundVolume(int tick) {
      return at(SOUND, tick);
   }

   private static float at(float[][] curve, int tick) {
      if (tick <= curve[0][0]) {
         return curve[0][1];
      }
      for (int i = 1; i < curve.length; i++) {
         if (tick <= curve[i][0]) {
            float[] from = curve[i - 1];
            float[] to = curve[i];
            return Mth.lerp((tick - from[0]) / (to[0] - from[0]), from[1], to[1]);
         }
      }
      return curve[curve.length - 1][1];
   }
}
