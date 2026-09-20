package com.example.friendlocator.render;

import net.minecraft.client.gui.DrawContext;

/** Единственное место, где используется матрица GUI (масштабирование текста). */
final class Gfx {
    private Gfx() {}

    static void pushScaled(DrawContext ctx, float x, float y, float s) {
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(x, y);
        ctx.getMatrices().scale(s, s);
    }

    static void pop(DrawContext ctx) {
        ctx.getMatrices().popMatrix();
    }
}
