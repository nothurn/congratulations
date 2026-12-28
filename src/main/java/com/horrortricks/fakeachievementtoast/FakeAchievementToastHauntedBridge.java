package com.horrortricks.fakeachievementtoast;

import java.lang.reflect.Method;
import java.util.UUID;
import javax.annotation.Nullable;
import net.neoforged.fml.ModList;

/**
 * Zero-dependency optional bridge to HauntedCoreConfig & PresenceState.
 * Safe on both Dedicated Server and Client whether hauntedcore is installed or absent.
 */
final class FakeAchievementToastHauntedBridge {
   private static volatile boolean initialized = false;
   private static Method isMasterEnabledMethod;
   private static Method getGlobalIntensityMethod;
   private static Method scaleIntervalTicksMethod;
   private static Method getFakeNameMethod;

   private FakeAchievementToastHauntedBridge() {
   }

   private static void ensureInit() {
      if (initialized) {
         return;
      }
      initialized = true;
      if (!ModList.get().isLoaded("hauntedcore")) {
         return;
      }
      try {
         Class<?> cfg = Class.forName("com.horrortricks.hauntedcore.HauntedCoreConfig");
         isMasterEnabledMethod = cfg.getMethod("isMasterEnabled");
         getGlobalIntensityMethod = cfg.getMethod("getGlobalIntensity");
         scaleIntervalTicksMethod = cfg.getMethod("scaleIntervalTicks", int.class);
      } catch (ReflectiveOperationException ignored) {
         isMasterEnabledMethod = null;
         getGlobalIntensityMethod = null;
         scaleIntervalTicksMethod = null;
      }
      try {
         Class<?> presence = Class.forName("com.horrortricks.hauntedcore.presence.PresenceState");
         getFakeNameMethod = presence.getMethod("getFakeName", UUID.class);
      } catch (ReflectiveOperationException ignored) {
         getFakeNameMethod = null;
      }
   }

   static boolean isAutoTriggerAllowed() {
      ensureInit();
      if (isMasterEnabledMethod == null || getGlobalIntensityMethod == null) {
         return true;
      }
      try {
         boolean enabled = (Boolean) isMasterEnabledMethod.invoke(null);
         double intensity = (Double) getGlobalIntensityMethod.invoke(null);
         return enabled && intensity > 0.0;
      } catch (ReflectiveOperationException ignored) {
         return true;
      }
   }

   static int scaleIntervalTicks(int baseTicks) {
      ensureInit();
      if (scaleIntervalTicksMethod == null) {
         return Math.max(20, baseTicks);
      }
      try {
         return (Integer) scaleIntervalTicksMethod.invoke(null, baseTicks);
      } catch (ReflectiveOperationException ignored) {
         return Math.max(20, baseTicks);
      }
   }

   @Nullable
   static String getActiveFakeName(@Nullable UUID playerId) {
      ensureInit();
      if (getFakeNameMethod == null || playerId == null) {
         return null;
      }
      try {
         Object res = getFakeNameMethod.invoke(null, playerId);
         return res instanceof String s && !s.isBlank() ? s : null;
      } catch (ReflectiveOperationException ignored) {
         return null;
      }
   }
}
