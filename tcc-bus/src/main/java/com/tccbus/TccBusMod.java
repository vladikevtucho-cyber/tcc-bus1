package com.tccbus;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;

/**
 * Клиентский мем-мод: когда рядом умирает любой моб, на экране
 * проезжает бусик «ТЦК», «пакует» игрока (затемнение + надпись) и уезжает.
 * Ничего не меняет в игре и на сервере, только рисует оверлей.
 */
public class TccBusMod implements ClientModInitializer {

    private static int totalTicks = 100;

    private static int animTick = -1;           // -1 = не активна
    private static final Set<Integer> seenDead = new HashSet<>();
    private static ClientLevel lastLevel;

    @Override
    public void onInitializeClient() {
        TccConfig.load();
        ClientTickEvents.END_CLIENT_TICK.register(TccBusMod::tick);

        // Кнопка в меню «Настройки»
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof OptionsScreen) {
                Screens.getButtons(screen).add(
                        Button.builder(Component.literal("ТЦК Бусик..."),
                                        b -> client.setScreen(new TccConfigScreen(screen)))
                                .bounds(6, 6, 110, 20).build());
            }
        });

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("tccbus", "bus_overlay"),
                (graphics, tickCounter) -> render(graphics, tickCounter.getGameTimeDeltaPartialTick(false))
        );
    }

    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        Player me = mc.player;
        if (level == null || me == null) {
            animTick = -1;
            seenDead.clear();
            lastLevel = null;
            return;
        }
        if (level != lastLevel) {
            lastLevel = level;
            seenDead.clear();
            animTick = -1;
        }

        TccConfig cfg = TccConfig.get();
        if (animTick >= 0) {
            animTick++;
            if (animTick >= totalTicks) animTick = -1;
        }
        if (!cfg.enabled) return;

        double r2 = (double) cfg.radius * cfg.radius;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e instanceof Player) continue;
            if (!le.isDeadOrDying()) continue;
            if (!seenDead.add(le.getId())) continue;       // уже считали эту смерть
            if (me.distanceToSqr(le) > r2) continue;
            if (animTick < 0) start(mc);
        }
        if (seenDead.size() > 1024) seenDead.clear();
    }

    private static void start(Minecraft mc) {
        TccConfig cfg = TccConfig.get();
        totalTicks = Math.max(20, cfg.durationSec * 20);
        animTick = 0;
        if (cfg.sound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.IRON_DOOR_CLOSE, 0.7f));
        }
    }

    /** Запуск вручную (кнопка «Проверить бусик» в настройках). */
    public static void startNow() {
        start(Minecraft.getInstance());
    }

    // ---------------------------------------------------------------- рендер

    private static float easeInOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    private static void render(GuiGraphics g, float partial) {
        if (animTick < 0) return;
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();
        float t = (animTick + partial) / totalTicks;      // 0..1

        // Фазы: 0–0.3 заезд, 0.3–0.75 стоит и пакует, 0.75–1 уезжает
        float busX;
        int busW = Math.max(140, w / 3);
        int stopX = w / 2 - busW / 2;
        if (t < 0.30f) {
            busX = -busW + (stopX + busW) * easeInOut(t / 0.30f);
        } else if (t < 0.75f) {
            busX = stopX;
        } else {
            busX = stopX + (w - stopX) * easeInOut((t - 0.75f) / 0.25f);
        }

        // Затемнение: нарастает, пока бусик стоит, и спадает при отъезде
        float dark;
        if (t < 0.30f) dark = 0f;
        else if (t < 0.45f) dark = (t - 0.30f) / 0.15f;
        else if (t < 0.65f) dark = 1f;
        else if (t < 0.85f) dark = 1f - (t - 0.65f) / 0.20f;
        else dark = 0f;
        int alpha = (int) (dark * 255 * TccConfig.get().darkness / 100f);
        if (alpha > 0) g.fill(0, 0, w, h, alpha << 24);

        drawBus(g, (int) busX, (int) (h * 0.55f), busW, animTick);

        // Надпись пока экран тёмный
        if (dark > 0.6f) {
            g.drawCenteredString(mc.font, "ВАС УПАКОВАЛИ", w / 2, h / 2 - 20, 0xFFFF5555);
            g.drawCenteredString(mc.font, "ТЦК · бусик уже выехал", w / 2, h / 2 - 6, 0xFFAAAAAA);
        }
    }

    private static void drawBus(GuiGraphics g, int x, int y, int bw, int tick) {
        int bh = (int) (bw * 0.46f);
        int body = 0xFF3F5A3A;     // оливковый
        int dark = 0xFF2A3D27;
        int glass = 0xFF9CC7E6;

        // кузов
        g.fill(x, y, x + bw, y + bh, body);
        // нижняя полоса
        g.fill(x, y + (int) (bh * 0.72f), x + bw, y + bh, dark);
        // кабина (справа — едет вправо)
        g.fill(x + (int) (bw * 0.80f), y, x + bw, y + bh, dark);
        // окна
        int wy1 = y + (int) (bh * 0.12f), wy2 = y + (int) (bh * 0.45f);
        int ww = (int) (bw * 0.14f);
        for (int i = 0; i < 4; i++) {
            int wx = x + (int) (bw * 0.05f) + i * (ww + (int) (bw * 0.04f));
            g.fill(wx, wy1, wx + ww, wy2, glass);
        }
        g.fill(x + (int) (bw * 0.83f), wy1, x + (int) (bw * 0.98f), wy2, glass); // лобовое
        // фара
        g.fill(x + bw - 4, y + (int) (bh * 0.60f), x + bw, y + (int) (bh * 0.68f), 0xFFFFE066);
        // мигалка
        boolean flip = (tick / 3) % 2 == 0;
        int lx = x + (int) (bw * 0.40f);
        g.fill(lx, y - 6, lx + 14, y, flip ? 0xFFFF2222 : 0xFF661111);
        g.fill(lx + 16, y - 6, lx + 30, y, flip ? 0xFF112266 : 0xFF2244FF);
        // колёса
        int wr = (int) (bh * 0.22f);
        int wyy = y + bh - wr / 2;
        for (int cx : new int[]{x + (int) (bw * 0.18f), x + (int) (bw * 0.72f)}) {
            g.fill(cx - wr, wyy - wr / 2, cx + wr, wyy + wr, 0xFF111111);
            g.fill(cx - wr / 2, wyy, cx + wr / 2, wyy + wr / 2, 0xFF888888);
        }
        // надпись ТЦК на борту
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + bw * 0.10f, y + bh * 0.52f);
        pose.scale(3f, 3f);
        g.drawString(Minecraft.getInstance().font, "ТЦК", 0, 0, 0xFFFFFFFF);
        pose.popMatrix();
    }
}
