package com.horrortricks.fakeachievementtoast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Stands in for Haunted Core, which is not part of this project. Same methods, same scaling. */
public final class HauntedCoreStub {
   private static boolean enabled;
   private static double intensity;

   private HauntedCoreStub() {
   }

   public static boolean isMasterEnabled() {
      return enabled;
   }

   public static double getGlobalIntensity() {
      return intensity;
   }

   public static int scaleIntervalTicks(int ticks) {
      return !enabled || intensity <= 0.0 ? Integer.MAX_VALUE : Math.max(20, (int) (ticks / intensity));
   }

   static void install(boolean masterEnabled, double globalIntensity) {
      enabled = masterEnabled;
      intensity = globalIntensity;
      try {
         set("initialized", true);
         set("isMasterEnabledMethod", HauntedCoreStub.class.getMethod("isMasterEnabled"));
         set("getGlobalIntensityMethod", HauntedCoreStub.class.getMethod("getGlobalIntensity"));
         set("scaleIntervalTicksMethod", HauntedCoreStub.class.getMethod("scaleIntervalTicks", int.class));
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   static void remove() {
      try {
         set("isMasterEnabledMethod", (Method) null);
         set("getGlobalIntensityMethod", (Method) null);
         set("scaleIntervalTicksMethod", (Method) null);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   private static void set(String name, Object value) throws ReflectiveOperationException {
      Field field = FakeAchievementToastHauntedBridge.class.getDeclaredField(name);
      field.setAccessible(true);
      field.set(null, value);
   }
}
