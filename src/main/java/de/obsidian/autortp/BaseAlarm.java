package de.obsidian.autortp;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.toast.Toast;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Locale;

/**
 * Erkennt "Activity Inspector: base detected", stoppt Auto RTP und spielt einen Alarm,
 * bis er mit der An/Aus-Taste (J) oder im Menü quittiert wird.
 */
public final class BaseAlarm {
    private static boolean active = false;
    private static int ticks = 0;
    private static String lastInfo = "";

    private BaseAlarm() {}

    public static boolean isActive() {
        return active;
    }

    // ---------- Erkennung ----------

    public static void checkToast(Toast toast) {
        if (toast == null) return;
        StringBuilder sb = new StringBuilder();
        Class<?> c = toast.getClass();
        // alle Text-/String-Felder der Toast-Klasse (und Oberklassen) einsammeln
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    appendValue(sb, f.get(toast));
                } catch (Throwable ignored) {
                }
            }
            c = c.getSuperclass();
        }
        checkText(sb.toString());
    }

    private static void appendValue(StringBuilder sb, Object v) {
        if (v instanceof Text t) {
            sb.append(t.getString()).append(' ');
        } else if (v instanceof String s) {
            sb.append(s).append(' ');
        } else if (v instanceof OrderedText o) {
            o.accept((index, style, codePoint) -> {
                sb.appendCodePoint(codePoint);
                return true;
            });
            sb.append(' ');
        } else if (v instanceof Collection<?> col) {
            for (Object e : col) {
                if (e instanceof Text || e instanceof String || e instanceof OrderedText) appendValue(sb, e);
            }
        }
    }

    public static void checkText(String raw) {
        if (raw == null || raw.isEmpty()) return;
        AutoRtpConfig cfg = AutoRtpClient.CONFIG;
        if (cfg == null || !cfg.alarmOnBase) return;
        String text = raw.toLowerCase(Locale.ROOT);
        for (String keyword : cfg.alarmKeywords) {
            if (!text.contains(keyword.toLowerCase(Locale.ROOT))) return;
        }
        trigger(raw.trim());
    }

    // ---------- Auslösen / Stoppen ----------

    public static void trigger(String info) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(() -> {
            boolean wasRunning = AutoRtpClient.CONFIG.enabled;
            AutoRtpClient.stopForAlarm();
            lastInfo = info;
            if (active) return; // läuft schon
            active = true;
            ticks = 0;
            if (mc.player != null) {
                mc.player.sendMessage(Text.literal("[Auto RTP] ").formatted(Formatting.GOLD)
                        .append(Text.literal("BASE ERKANNT – Makro gestoppt"
                                + (wasRunning ? "" : " (war schon aus)")).formatted(Formatting.RED, Formatting.BOLD))
                        .append(Text.literal("\n" + info).formatted(Formatting.WHITE))
                        .append(Text.literal("\nDrück J, um den Alarm zu beenden.").formatted(Formatting.GRAY)), false);
            }
            if (mc.inGameHud != null) {
                mc.inGameHud.setTitleTicks(0, 60, 10);
                mc.inGameHud.setTitle(Text.literal("BASE ERKANNT").formatted(Formatting.RED, Formatting.BOLD));
                mc.inGameHud.setSubtitle(Text.literal("Auto RTP gestoppt – J zum Quittieren").formatted(Formatting.GOLD));
            }
        });
    }

    public static void stop() {
        if (!active) return;
        active = false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud != null) {
            mc.inGameHud.setOverlayMessage(Text.literal("Alarm beendet").formatted(Formatting.GREEN), false);
        }
    }

    /** Test-Knopf im Menü. */
    public static void test() {
        trigger("Test-Alarm");
    }

    // ---------- Ton (jeden Tick aufgerufen) ----------

    public static void tick(MinecraftClient mc) {
        if (!active) return;
        ticks++;
        int maxTicks = AutoRtpClient.CONFIG.alarmSeconds * 20;
        if (maxTicks > 0 && ticks > maxTicks) {
            stop();
            return;
        }
        float vol = 1.0f;
        // Sirene: alle 4 Ticks abwechselnd hoher und tiefer Ton, dazu jede Sekunde eine Glocke
        if (ticks % 4 == 0) {
            boolean high = (ticks / 4) % 2 == 0;
            play(mc, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), high ? 2.0f : 1.4f, vol);
            play(mc, SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), high ? 2.0f : 1.4f, vol);
        }
        if (ticks % 20 == 1) {
            play(mc, SoundEvents.BLOCK_BELL_USE, 1.0f, vol);
            play(mc, SoundEvents.BLOCK_ANVIL_LAND, 1.6f, 0.6f);
        }
        // Titel stehen lassen, solange der Alarm läuft
        if (ticks % 60 == 0 && mc.inGameHud != null) {
            mc.inGameHud.setTitleTicks(0, 70, 10);
            mc.inGameHud.setTitle(Text.literal("BASE ERKANNT").formatted(Formatting.RED, Formatting.BOLD));
            mc.inGameHud.setSubtitle(Text.literal(lastInfo).formatted(Formatting.GOLD));
        }
    }

    private static void play(MinecraftClient mc, SoundEvent sound, float pitch, float volume) {
        // master() = unabhängig von der Spielerposition, Kategorie "Master"
        mc.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
    }
}
