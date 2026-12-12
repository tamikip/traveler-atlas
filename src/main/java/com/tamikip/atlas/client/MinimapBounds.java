package com.tamikip.atlas.client;

import com.tamikip.atlas.data.NavigationMath.Box;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import java.lang.reflect.*;

final class MinimapBounds {
    private static boolean checked;
    private static Field instance;
    private static Method hud, manager, get, session, x, y, width, height;
    static Box read() {
        try {
            if (!checked) {
                checked = true;
                Class<?> mod = Class.forName("xaero.common.HudMod"), modules = Class.forName("xaero.hud.module.ModuleManager");
                Class<?> module = Class.forName("xaero.hud.module.HudModule"), state = Class.forName("xaero.hud.module.ModuleSession");
                instance = mod.getField("INSTANCE"); hud = mod.getMethod("getHud");
                manager = hud.getReturnType().getMethod("getModuleManager"); get = modules.getMethod("get", ResourceLocation.class);
                session = module.getMethod("getCurrentSession"); x = state.getMethod("getEffectiveX", int.class, double.class);
                y = state.getMethod("getEffectiveY", int.class, double.class); width = state.getMethod("getWidth", double.class);
                height = state.getMethod("getHeight", double.class);
            }
            if (height == null) return null;
            Object mod = instance.get(null); if (mod == null) return null;
            Object module = get.invoke(manager.invoke(hud.invoke(mod)), ResourceLocation.fromNamespaceAndPath("xaerominimap", "minimap"));
            if (module == null) return null;
            Object current = session.invoke(module); if (current == null) return null;
            var window = Minecraft.getInstance().getWindow(); double scale = window.getGuiScale();
            // Reserve space for the coordinate/info lines below the map as well.
            return new Box((int) x.invoke(current, window.getGuiScaledWidth(), scale),
                (int) y.invoke(current, window.getGuiScaledHeight(), scale),
                (int) width.invoke(current, scale), (int) height.invoke(current, scale) + (int) Math.ceil(60 / scale));
        } catch (ReflectiveOperationException | LinkageError e) {
            height = null; return null;
        }
    }
}
