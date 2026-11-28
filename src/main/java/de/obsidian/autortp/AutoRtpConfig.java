package de.obsidian.autortp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Einstellungen, gespeichert in .minecraft/config/autortp.json */
public class AutoRtpConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("autortp.json");

    /** Sekunden zwischen zwei /rtp (1–120). */
    public int intervalSeconds = 10;
    /** Ticks warten, nachdem das Menü offen ist, bevor geklickt wird (20 Ticks = 1 s). */
    public int clickDelayTicks = 5;
    /** Befehl ohne Slash. */
    public String command = "rtp";
    /** Wort im Itemnamen, nach dem gesucht wird (Groß/Klein egal). */
    public String targetName = "overworld";
    /** Fester Slot, falls der Name nicht gefunden wird (-1 = aus). */
    public int fallbackSlot = -1;
    /** Rechtsklick (true) oder Linksklick (false). */
    public boolean rightClick = true;

    /** Bei "Activity Inspector: base detected" Makro stoppen und Alarm spielen. */
    public boolean alarmOnBase = true;
    /** Alle Wörter müssen in der Meldung vorkommen (Groß/Klein egal). */
    public java.util.List<String> alarmKeywords = new java.util.ArrayList<>(java.util.List.of("activity inspector", "base detected"));
    /** Alarmdauer in Sekunden, 0 = bis zum Quittieren mit J. */
    public int alarmSeconds = 0;

    /** Wird nicht gespeichert: nach jedem Spielstart aus. */
    public transient boolean enabled = false;

    public static AutoRtpConfig load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE)) {
                    AutoRtpConfig c = GSON.fromJson(r, AutoRtpConfig.class);
                    if (c != null) return c.clamp();
                }
            }
        } catch (Exception e) {
            AutoRtpClient.LOGGER.warn("Konnte autortp.json nicht lesen, nutze Standardwerte", e);
        }
        AutoRtpConfig c = new AutoRtpConfig();
        c.save();
        return c;
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) {
                GSON.toJson(clamp(), w);
            }
        } catch (Exception e) {
            AutoRtpClient.LOGGER.warn("Konnte autortp.json nicht speichern", e);
        }
    }

    private AutoRtpConfig clamp() {
        intervalSeconds = Math.max(1, Math.min(120, intervalSeconds));
        clickDelayTicks = Math.max(0, Math.min(40, clickDelayTicks));
        if (command == null || command.isBlank()) command = "rtp";
        if (command.startsWith("/")) command = command.substring(1);
        if (alarmKeywords == null || alarmKeywords.isEmpty())
            alarmKeywords = new java.util.ArrayList<>(java.util.List.of("activity inspector", "base detected"));
        alarmSeconds = Math.max(0, Math.min(600, alarmSeconds));
        if (targetName == null || targetName.isBlank()) targetName = "overworld";
        return this;
    }
}
