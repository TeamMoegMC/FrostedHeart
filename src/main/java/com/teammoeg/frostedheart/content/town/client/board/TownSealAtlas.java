/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.town.client.board;

import static com.teammoeg.frostedheart.content.town.TeamTownData.SEAL_SIZE;

import java.util.BitSet;

import org.jetbrains.annotations.Nullable;

import com.teammoeg.frostedheart.FHMain;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.TextureAtlasHolder;
import net.minecraft.resources.ResourceLocation;

/** Two GUI sprites: the default frame and a reusable slot for the current team's saved seal. */
public final class TownSealAtlas extends TextureAtlasHolder {
    private static final ResourceLocation FRAME = FHMain.rl("gui/town/stamp_square");
    private static final ResourceLocation CUSTOM = FHMain.rl("gui/town/seal_custom");
    public static final TownSealAtlas INSTANCE = new TownSealAtlas();

    private TextureAtlasSprite uploadedSprite;
    private BitSet uploadedMask;

    private TownSealAtlas() {
        super(Minecraft.getInstance().getTextureManager(), FHMain.rl("textures/atlas/town_seals.png"), FHMain.rl("town_seals"));
    }

    /** A reload replaces the sprite. TeamTownData likewise replaces the saved mask instead of mutating it. */
    void draw(GuiGraphics g, @Nullable BitSet pixels, int x, int y, int size) {
        TextureAtlasSprite sprite = getSprite(pixels == null ? FRAME : CUSTOM);
        if (pixels != null && (sprite != uploadedSprite || pixels != uploadedMask)) {
            var contents = sprite.contents();
            if (!CUSTOM.equals(contents.name()) || contents.width() != SEAL_SIZE || contents.height() != SEAL_SIZE) {
                BoardDraw.pixelSeal(g, pixels, x, y, size);
                return;
            }
            var image = contents.getOriginalImage();
            for (int i = 0; i < SEAL_SIZE * SEAL_SIZE; i++)
                image.setPixelRGBA(i % SEAL_SIZE, i / SEAL_SIZE, pixels.get(i) ? 0xFFFFFFFF : 0);
            Minecraft.getInstance().getTextureManager().bindForSetup(sprite.atlasLocation());
            sprite.uploadFirstFrame();
            uploadedSprite = sprite;
            uploadedMask = pixels;
        }
        int red = NoticeBoardTheme.RED;
        g.blit(x, y, 0, size, size, sprite, (red >> 16 & 255) / 255f, (red >> 8 & 255) / 255f, (red & 255) / 255f, 1f);
    }
}
