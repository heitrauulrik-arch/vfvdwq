package de.obsidian.autortp;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AutoRtpClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("autortp");
    public static AutoRtpConfig CONFIG;

    private enum State { IDLE, WAITING_FOR_MENU, CLICKED }

    private static KeyBinding toggleKey;
    private static KeyBinding settingsKey;

    private static State state = State.IDLE;
    private static int ticksSinceRtp = 0;   // zählt seit letztem /rtp
    private static int stateTicks = 0;      // zählt im aktuellen Zustand
    private static int menuOpenTicks = 0;   // wie lange das Menü schon offen ist

    private static final int MENU_TIMEOUT = 100; // 5 s auf das Menü warten
    private static final int CLOSE_AFTER = 20;   // Menü nach 1 s schließen, falls es offen bleibt

    @Override
    public void onInitializeClient() {
        CONFIG = AutoRtpConfig.load();

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("autortp", "main"));
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autortp.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autortp.settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, category));

        ClientTickEvents.END_CLIENT_TICK.register(AutoRtpClient::tick);
    }

    public static void setEnabled(boolean on) {
        CONFIG.enabled = on;
        state = State.IDLE;
        // beim Einschalten sofort das erste /rtp senden
        ticksSinceRtp = on ? Integer.MAX_VALUE / 2 : 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud != null) {
            mc.inGameHud.setOverlayMessage(Text.literal("Auto RTP: ")
                    .append(on ? Text.literal("AN").formatted(Formatting.GREEN)
                               : Text.literal("AUS").formatted(Formatting.RED)), false);
        }
    }

    /** Vom Base-Alarm aufgerufen: Makro sofort anhalten und ein offenes RTP-Menü schließen. */
    public static void stopForAlarm() {
        boolean wasWaiting = state != State.IDLE;
        CONFIG.enabled = false;
        state = State.IDLE;
        ticksSinceRtp = 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (wasWaiting && mc.player != null && mc.currentScreen instanceof HandledScreen<?>) {
            mc.player.closeHandledScreen();
        }
    }

    private static void tick(MinecraftClient mc) {
        while (toggleKey.wasPressed()) {
            // J beendet zuerst einen laufenden Alarm, erst danach schaltet es wieder ein
            if (BaseAlarm.isActive()) BaseAlarm.stop();
            else setEnabled(!CONFIG.enabled);
        }
        BaseAlarm.tick(mc);
        while (settingsKey.wasPressed()) mc.setScreen(new AutoRtpScreen(mc.currentScreen));

        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) {
            state = State.IDLE;
            return;
        }
        if (!CONFIG.enabled) return;

        ticksSinceRtp++;
        stateTicks++;

        switch (state) {
            case IDLE -> {
                // Pausieren, solange Chat, Pausemenü oder Einstellungen offen sind
                if (mc.currentScreen != null) return;
                if (ticksSinceRtp >= CONFIG.intervalSeconds * 20) {
                    mc.getNetworkHandler().sendChatCommand(CONFIG.command);
                    ticksSinceRtp = 0;
                    menuOpenTicks = 0;
                    enter(State.WAITING_FOR_MENU);
                }
            }
            case WAITING_FOR_MENU -> {
                if (mc.currentScreen instanceof HandledScreen<?> screen) {
                    menuOpenTicks++;
                    if (menuOpenTicks < CONFIG.clickDelayTicks) return; // Items laden lassen
                    ScreenHandler handler = screen.getScreenHandler();
                    Slot target = findTarget(handler);
                    if (target != null) {
                        int button = CONFIG.rightClick ? 1 : 0;
                        mc.interactionManager.clickSlot(handler.syncId, target.id, button,
                                SlotActionType.PICKUP, mc.player);
                        enter(State.CLICKED);
                        return;
                    }
                }
                if (stateTicks > MENU_TIMEOUT) {
                    LOGGER.info("Kein RTP-Menü / kein Overworld-Slot gefunden, nächster Versuch beim nächsten Intervall");
                    enter(State.IDLE);
                }
            }
            case CLICKED -> {
                // Server schließt das Menü meist selbst; sonst nach kurzer Zeit schließen
                if (mc.currentScreen instanceof HandledScreen<?>) {
                    if (stateTicks >= CLOSE_AFTER) {
                        mc.player.closeHandledScreen();
                        enter(State.IDLE);
                    }
                } else {
                    enter(State.IDLE);
                }
            }
        }
    }

    private static void enter(State s) {
        state = s;
        stateTicks = 0;
    }

    /** Sucht im geöffneten Menü (ohne Spielerinventar) den Slot mit "Overworld" im Namen. */
    private static Slot findTarget(ScreenHandler handler) {
        String wanted = CONFIG.targetName.toLowerCase();
        for (Slot slot : handler.slots) {
            if (slot.inventory instanceof PlayerInventory) continue;
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) continue;
            String name = stack.getName().getString().toLowerCase();
            if (name.contains(wanted)) return slot;
        }
        if (CONFIG.fallbackSlot >= 0 && CONFIG.fallbackSlot < handler.slots.size()) {
            Slot slot = handler.slots.get(CONFIG.fallbackSlot);
            if (!(slot.inventory instanceof PlayerInventory)) return slot;
        }
        return null;
    }
}
