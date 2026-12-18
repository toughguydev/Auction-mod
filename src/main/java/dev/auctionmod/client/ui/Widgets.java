package dev.auctionmod.client.ui;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Eigene, flache Bedienelemente im Stil der Tafel. */
public final class Widgets {
    private Widgets() {
    }

    /** Rechteck mit 1 px abgerundeten Ecken. */
    public static void round(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 1, y1, x2 - 1, y2, color);
        g.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        g.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** Nur Rahmen, 1 px, mit abgerundeten Ecken. */
    public static void outline(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 1, y1, x2 - 1, y1 + 1, color);
        g.fill(x1 + 1, y2 - 1, x2 - 1, y2, color);
        g.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        g.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    public enum Style { PRIMARY, GHOST, DANGER, SUBTLE }

    /** Flacher Button mit weichem Hover. */
    public static final class FlatButton extends AbstractButton {
        private final Runnable action;
        private Style style;
        private int accent;
        private float hover;
        private Supplier<Component> label;

        public FlatButton(int x, int y, int w, int h, Component text, Style style, int accent, Runnable action) {
            super(x, y, w, h, text);
            this.action = action;
            this.style = style;
            this.accent = accent;
        }

        public FlatButton dynamicLabel(Supplier<Component> label) {
            this.label = label;
            return this;
        }

        public void setStyle(Style style, int accent) {
            this.style = style;
            this.accent = accent;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void renderContents(GuiGraphics g, int mx, int my, float pt) {
            float target = isHoveredOrFocused() && active ? 1f : 0f;
            hover += (target - hover) * 0.35f;
            int x1 = getX(), y1 = getY(), x2 = x1 + width, y2 = y1 + height;
            int textColor;
            switch (style) {
                case PRIMARY -> {
                    int base = active ? accent : Theme.FAINT;
                    round(g, x1, y1, x2, y2, Theme.opaque(Theme.lerp(base, 0xFFFFFF, hover * 0.18f)));
                    textColor = active ? 0x0E1116 : Theme.MUTED;
                }
                case DANGER -> {
                    round(g, x1, y1, x2, y2, Theme.argb(Theme.RED, (int) (0x30 + hover * 0x40)));
                    outline(g, x1, y1, x2, y2, Theme.argb(Theme.RED, 0xA0));
                    textColor = Theme.lerp(Theme.RED, 0xFFFFFF, hover * 0.4f);
                }
                case SUBTLE -> {
                    round(g, x1, y1, x2, y2, Theme.argb(0xFFFFFF, (int) (hover * 0x18)));
                    textColor = Theme.lerp(Theme.MUTED, Theme.TEXT, hover);
                }
                default -> {
                    round(g, x1, y1, x2, y2, Theme.opaque(Theme.lerp(0x161B24, 0x222A38, hover)));
                    outline(g, x1, y1, x2, y2, Theme.opaque(Theme.lerp(0x262E3B, accent, hover * 0.8f)));
                    textColor = active ? Theme.lerp(Theme.TEXT, accent, hover * 0.5f) : Theme.FAINT;
                }
            }
            Font font = Minecraft.getInstance().font;
            Component text = label != null ? label.get() : getMessage();
            int tw = font.width(text);
            g.drawString(font, text, x1 + (width - tw) / 2, y1 + (height - 8) / 2, Theme.opaque(textColor), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Schalter mit gleitendem Knopf. */
    public static final class Toggle extends AbstractButton {
        private final Supplier<Boolean> getter;
        private final Consumer<Boolean> setter;
        private final int accent;
        private float knob;

        public Toggle(int x, int y, int w, Component label, int accent, Supplier<Boolean> getter, Consumer<Boolean> setter) {
            super(x, y, w, 14, label);
            this.getter = getter;
            this.setter = setter;
            this.accent = accent;
            this.knob = getter.get() ? 1 : 0;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            setter.accept(!getter.get());
        }

        @Override
        protected void renderContents(GuiGraphics g, int mx, int my, float pt) {
            boolean on = getter.get();
            knob += ((on ? 1 : 0) - knob) * 0.3f;
            Font font = Minecraft.getInstance().font;
            int x = getX(), y = getY();
            g.drawString(font, getMessage(), x, y + 3, Theme.opaque(isHoveredOrFocused() ? Theme.TEXT : 0xC4CAD6), false);
            int tx = x + width - 24;
            round(g, tx, y + 2, tx + 24, y + 12, Theme.opaque(Theme.lerp(0x262E3B, accent, knob)));
            int kx = tx + 1 + Math.round(knob * 13);
            round(g, kx, y + 3, kx + 10, y + 11, Theme.opaque(Theme.lerp(0x8A93A6, 0xFFFFFF, knob)));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Eingabefeld ohne Vanilla-Rahmen; den Rahmen zeichnet {@link #frame}. */
    public static EditBox field(Font font, int x, int y, int w, String value, String hint, int maxLen) {
        EditBox box = new EditBox(font, x + 5, y + 4, w - 10, 10, Component.literal(hint));
        box.setBordered(false);
        box.setMaxLength(maxLen);
        box.setValue(value == null ? "" : value);
        box.setHint(Theme.text(hint, Theme.FAINT));
        box.setTextColor(Theme.opaque(Theme.TEXT));
        return box;
    }

    /** Rahmen und Beschriftung eines Feldes aus {@link #field}. */
    public static void frame(GuiGraphics g, Font font, EditBox box, String label, int accent) {
        int x1 = box.getX() - 5, y1 = box.getY() - 4, x2 = box.getX() + box.getWidth() + 5, y2 = y1 + 18;
        boolean focus = box.isFocused();
        round(g, x1, y1, x2, y2, Theme.opaque(focus ? 0x1B2230 : 0x141922));
        outline(g, x1, y1, x2, y2, Theme.opaque(focus ? accent : 0x262E3B));
        if (label != null) {
            g.drawString(font, label, x1, y1 - 10, Theme.opaque(Theme.MUTED), false);
        }
    }
}
