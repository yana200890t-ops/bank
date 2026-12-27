package ru.bankmod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class BankScreen extends Screen {
    private Net.State state;

    private BankScreen(Net.State state) {
        super(Component.literal("Изумрудный банк"));
        this.state = state;
    }

    public static void accept(Net.State state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BankScreen screen) screen.state = state;
        else if (state.open()) mc.setScreen(new BankScreen(state));
    }

    private void button(int x, int y, int w, String text, int action, int amount) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> Net.toServer(action, amount))
                .bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int x = width / 2 - 150, y = height / 2 - 90;
        int[] loans = {16, 64, 128, 256};
        for (int i = 0; i < 4; i++) button(x + i * 76, y + 60, 72, "Взять " + loans[i], Bank.LOAN, loans[i]);
        button(x, y + 96, 148, "Погасить 16", Bank.REPAY, 16);
        button(x + 152, y + 96, 148, "Погасить всё", Bank.REPAY, 2304);
        button(x, y + 132, 148, "Внести 16", Bank.DEPOSIT, 16);
        button(x + 152, y + 132, 148, "Внести всё", Bank.DEPOSIT, 2304);
        button(x, y + 156, 148, "Снять 16", Bank.WITHDRAW, 16);
        button(x + 152, y + 156, 148, "Снять всё", Bank.WITHDRAW, 2304);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        int y = height / 2 - 90;
        g.drawCenteredString(font, title, width / 2, y, 0xFFD040);
        String debt = state.debt() == 0 ? "Долгов нет"
                : "Долг: " + state.debt() + (state.left() > 0
                ? "  (осталось " + (state.left() / 60 + 1) + " мин)" : "  ПРОСРОЧЕН");
        g.drawCenteredString(font, debt, width / 2, y + 18, state.debt() > 0 ? 0xFF6060 : 0x60FF60);
        g.drawCenteredString(font, "Вклад: " + state.savings() + "   Кредитный лимит: " + state.limit(),
                width / 2, y + 34, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
