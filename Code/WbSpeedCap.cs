using HarmonyLib;
using System;
using UnityEngine;

namespace WbMcBridge
{
    // One WB tile covers one MC block. pElapsed is simulation time and includes
    // the WorldBox speed setting. pWalkedDistance is the budget already spent this step.
    public static class WbSpeedCap
    {
        public const float MaxTilesPerSecond=4.317f;
        public static bool Ready { get; private set; }
        public static void Install()
        {
            try
            {
                var method=AccessTools.Method(typeof(Actor),"getMovementDelta",new[]{typeof(float),typeof(float)});
                var h=new Harmony("yg.worldbox.mcbridge.speedcap");
                h.Patch(AccessTools.Method(typeof(MapBox),"Update"),prefix:new HarmonyMethod(typeof(WbSpeedCap),nameof(Frame)));
                h.Patch(method,
                    postfix:new HarmonyMethod(typeof(WbSpeedCap),nameof(Postfix)));
                Ready=true;
                Main.Log("[speed] 1x limit 4.317 blocks/s while connected");
            }
            catch(Exception e){ Main.Log("[speed] "+e); }
        }
        static volatile float _frameRatio=1f;
        // WB advances one fixed interval per render frame, including at 60/120 Hz.
        // Read Unity time on the main thread only. Keep simulation ticks and speed multipliers.
        public static void Frame()
        {
            float fixedStep=Time.fixedDeltaTime;
            _frameRatio=fixedStep>0 ? Math.Min(.125f,Time.unscaledDeltaTime)/fixedStep : 1f;
        }
        public static float Limit(float delta,float elapsed,float walked)
        {
            return Math.Min(delta,Math.Max(0,MaxTilesPerSecond*elapsed-walked));
        }
        public static void Postfix(ref float __result,float __0,float __1)
        {
            if (Main.Active)
                __result=Limit(__result,__0*_frameRatio,__1);
        }
    }
}

