import arc.Core;
import arc.files.Fi;
import arc.util.Strings;
import mindustry.Vars;

/** Renders Variant C's dual-screen Slate & Amber menus (Title, Lists, Pause Bottom Deck). */
final class VariantCMenu {
    private static final float ROW_X = 8f;
    private static final float ROW_Y = 30f;
    private static final float ROW_W = 304f;
    private static final float LIST_HEIGHT = 172f;
    private static final float FOOTER_Y = 206f;
    private static final float FOOTER_H = 30f;

    private static float rowStep(int count) {
        return count <= 6 ? 28f : LIST_HEIGHT / Math.max(1, count);
    }

    private static float rowHeight(float step) {
        return Math.max(14f, step - 2f);
    }

    private VariantCMenu() {}

    static void drawScreen(UpstreamTerrainRenderProbe target, Fi atlasFile, boolean showLogo,
                           String title, String[] headings, String[] options, int selected,
                           String[] footerLabels) {
        String cleanTitle = Strings.stripColors(title == null ? "" : title);
        // 1. Top Screen (400 x 240): Showcase / Logo / Context Card
        target.begin(0, 0, UpstreamTerrainDrawProbe.VIEW_WIDTH, UpstreamTerrainDrawProbe.VIEW_HEIGHT);
        try {
            target.uiBeginScreen(VariantCTheme.TOP_SCREEN, VariantCTheme.BG_DEEP);
            drawTopBackdrop(target);

            var logo = showLogo ? VariantCTheme.logoRegion(atlasFile) : null;
            float cardTop;
            if (showLogo && logo != null) {
                float drawW = 256f;
                float drawH = drawW * logo.height() / Math.max(1f, logo.width());
                target.uiAtlasSprite(logo.page(), logo.left(), logo.top(), logo.width(), logo.height(),
                    (400f - drawW) * 0.5f, 14f, drawW, drawH, -1);
                target.uiBox(108f, 54f, 184f, 18f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, 0);
                VariantCTheme.drawText(target, "v160.8  ·  NEW NINTENDO 3DS", 200f, 56f, 176f, 0.52f,
                    VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);
                cardTop = 80f;
            } else {
                target.uiBox(16f, 10f, 368f, 28f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_AMBER);
                VariantCTheme.drawText(target, cleanTitle, 28f, 16f, 344f, 0.72f,
                    VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);
                cardTop = 46f;
            }

            float cardH = 224f - cardTop;
            target.uiBox(16f, cardTop, 368f, cardH, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, 0);
            float ty = cardTop + 8f;
            if (selected >= 0 && options != null && selected < options.length) {
                String activeLabel = Strings.stripColors(options[selected]);
                target.uiBox(24f, ty, 352f, 22f, VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER, VariantCTheme.BORDER_AMBER);
                VariantCTheme.drawText(target, activeLabel, 34f, ty + 4f, 332f, 0.66f,
                    VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);
                ty += 28f;
            }
            if (headings != null) {
                for (int i = 0; i < headings.length && ty + 15f < cardTop + cardH - 18f; i++) {
                    String h = headings[i];
                    if (h == null || h.isEmpty()) continue;
                    VariantCTheme.drawText(target, Strings.stripColors(h), 26f, ty, 348f, 0.58f,
                        VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_PRIMARY);
                    ty += 16f;
                }
            }
            VariantCTheme.drawText(target, "Tap bottom card  ·  D-Pad + A: Select  ·  B: Back",
                200f, cardTop + cardH - 18f, 350f, 0.50f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_MUTED);

            // 2. Bottom Screen (320 x 240): Touch-Friendly Action Cards
            drawListBottomContents(target, cleanTitle, options, selected, footerLabels);
        } finally {
            target.end();
        }
    }

    static void drawListBottomContents(UpstreamTerrainRenderProbe target, String title,
                                       String[] options, int selected, String[] footerLabels) {
        String cleanTitle = Strings.stripColors(title == null ? "" : title);
        target.uiBeginScreen(VariantCTheme.BOTTOM_SCREEN, VariantCTheme.BG_DEEP);
        target.uiBox(4f, 3f, 312f, 23f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_AMBER);
        VariantCTheme.drawText(target, cleanTitle, 14f, 7f, 294f, 0.64f,
            VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);

        if (options != null) {
            int maxRows = Math.min(9, options.length);
            float step = rowStep(maxRows);
            float rh = rowHeight(step);
            float textScale = maxRows <= 6 ? 0.62f : 0.52f;
            float textOff = Math.max(2f, (rh - (maxRows <= 6 ? 14f : 11f)) * 0.5f);
            for (int i = 0; i < maxRows; i++) {
                float ry = ROW_Y + i * step;
                boolean active = i == selected;
                target.uiBox(ROW_X, ry, ROW_W, rh,
                    active ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                    active ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                    active ? VariantCTheme.BORDER_AMBER : 0);
                String label = Strings.stripColors(options[i]);
                VariantCTheme.drawText(target, label, ROW_X + 12f, ry + textOff, ROW_W - 36f, textScale,
                    VariantCTheme.ALIGN_LEFT, active ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
                if (active) {
                    VariantCTheme.drawText(target, ">", ROW_X + ROW_W - 10f, ry + textOff, 16f, textScale,
                        VariantCTheme.ALIGN_RIGHT, VariantCTheme.TEXT_AMBER);
                }
            }
        }

        if (footerLabels != null && footerLabels.length > 0) {
            int count = Math.min(4, footerLabels.length);
            float gap = 6f;
            float totalW = 304f;
            float btnW = (totalW - (count - 1) * gap) / count;
            for (int i = 0; i < count; i++) {
                float bx = 8f + i * (btnW + gap);
                boolean primary = i == 0;
                target.uiBox(bx, FOOTER_Y, btnW, FOOTER_H,
                    primary ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                    primary ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE, 0);
                VariantCTheme.drawText(target, Strings.stripColors(footerLabels[i]),
                    bx + btnW * 0.5f, FOOTER_Y + 7f, btnW - 8f, 0.58f,
                    VariantCTheme.ALIGN_CENTER, primary ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
            }
        }
    }

    static int hitOption(int touch, int optionCount) {
        if (touch < 0 || optionCount <= 0) return -1;
        int x = touch & 0xffff, y = touch >>> 16;
        int maxRows = Math.min(9, optionCount);
        float step = rowStep(maxRows);
        float rh = rowHeight(step);
        if (x < ROW_X || x >= ROW_X + ROW_W || y < ROW_Y) return -1;
        int idx = (int)((y - ROW_Y) / step);
        float offset = (y - ROW_Y) - idx * step;
        if (idx < 0 || idx >= maxRows || offset >= rh) return -1;
        return idx;
    }

    static int hitFooter(int touch, int footerCount) {
        if (touch < 0 || footerCount <= 0) return -1;
        int x = touch & 0xffff, y = touch >>> 16;
        if (y < FOOTER_Y || y >= FOOTER_Y + FOOTER_H || x < 8 || x >= 312) return -1;
        int count = Math.min(4, footerCount);
        float gap = 6f;
        float btnW = (304f - (count - 1) * gap) / count;
        for (int i = 0; i < count; i++) {
            float bx = 8f + i * (btnW + gap);
            if (x >= bx && x < bx + btnW) return i;
        }
        return -1;
    }

    static void drawPauseBottomDeck(UpstreamTerrainRenderProbe target, UpstreamPauseMenu pauseMenu,
                                    UpstreamSettingsMenu settingsMenu, boolean settingsOpen,
                                    String[] settingsRows, boolean canHost, boolean hosting) {
        target.uiBeginScreen(VariantCTheme.BOTTOM_SCREEN, VariantCTheme.BG_DEEP);
        String header = settingsOpen ? Core.bundle.get("settings")
            : Core.bundle.get(Vars.state.isPaused() ? "paused" : "menu");
        target.uiBox(4f, 3f, 312f, 23f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_AMBER);
        VariantCTheme.drawText(target, Strings.stripColors(header), 14f, 7f, 292f, 0.64f,
            VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);

        if (settingsOpen) {
            for (int i = 0; i < settingsRows.length && i < 9; i++) {
                float ry = 30f + i * 22f;
                boolean selected = settingsMenu.selected() == i;
                target.uiBox(8f, ry, 304f, 20f,
                    selected ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                    selected ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                    selected ? VariantCTheme.BORDER_AMBER : 0);
                VariantCTheme.drawText(target, Strings.stripColors(settingsRows[i]), 16f, ry + 3f, 288f, 0.54f,
                    VariantCTheme.ALIGN_LEFT, selected ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
            }
            return;
        }

        if (pauseMenu.confirmingQuit()) {
            target.uiBox(16f, 48f, 288f, 64f, VariantCTheme.BG_ACTIVE_RED, VariantCTheme.BORDER_RED, VariantCTheme.BORDER_RED);
            VariantCTheme.drawText(target, Strings.stripColors(Core.bundle.get("quit.confirm")),
                160f, 70f, 272f, 0.64f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
            target.uiBox(16f, 132f, 138f, 40f, VariantCTheme.BG_ACTIVE_RED, VariantCTheme.BORDER_RED, 0);
            VariantCTheme.drawText(target, Core.bundle.get("ok") + " (A)", 85f, 144f, 126f, 0.62f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
            target.uiBox(166f, 132f, 138f, 40f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
            VariantCTheme.drawText(target, Core.bundle.get("cancel") + " (B)", 235f, 144f, 126f, 0.62f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
            return;
        }

        int n = pauseMenu.options();
        float rowH = n > 6 ? 22f : 26f;
        for (int i = 0; i < n; i++) {
            float ry = 30f + i * (rowH + 2f);
            boolean selected = i == pauseMenu.selected();
            target.uiBox(8f, ry, 304f, rowH,
                selected ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                selected ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                selected ? VariantCTheme.BORDER_AMBER : 0);
            String label = Strings.stripColors(Core.bundle.get(pauseMenu.actionAt(i).labelKey));
            VariantCTheme.drawText(target, label, 160f, ry + (rowH - 14f) * 0.5f, 284f, 0.60f,
                VariantCTheme.ALIGN_CENTER, selected ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
        }

        float bottomY = 208f;
        if (canHost) {
            target.uiBox(8f, bottomY, 148f, 28f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
            VariantCTheme.drawText(target, "Y  " + Core.bundle.get("database"), 82f, bottomY + 7f, 138f, 0.54f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_CYAN);
            target.uiBox(164f, bottomY, 148f, 28f,
                hosting ? VariantCTheme.BG_ACTIVE_GREEN : VariantCTheme.BG_CARD,
                hosting ? VariantCTheme.BORDER_GREEN : VariantCTheme.BORDER_SUBTLE, 0);
            String hostLabel = Strings.stripColors(Core.bundle.get(hosting ? "close" : "hostserver.mobile"));
            VariantCTheme.drawText(target, "R  " + hostLabel, 238f, bottomY + 7f, 138f, 0.54f,
                VariantCTheme.ALIGN_CENTER, hosting ? VariantCTheme.TEXT_GREEN : VariantCTheme.TEXT_PRIMARY);
        } else {
            target.uiBox(8f, bottomY, 304f, 28f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
            VariantCTheme.drawText(target, "Y  " + Core.bundle.get("database"), 160f, bottomY + 7f, 288f, 0.56f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_CYAN);
        }
    }

    /** Returns >=0 for pauseMenu row, -2 for Database, -3 for Host toggle, -4/-5 for quit confirm/cancel, -1 none. */
    static int hitPauseBottom(int touch, UpstreamPauseMenu pauseMenu, boolean settingsOpen,
                              int settingsCount, boolean canHost) {
        if (touch < 0) return -1;
        int x = touch & 0xffff, y = touch >>> 16;
        if (settingsOpen) {
            if (x >= 8 && x < 312 && y >= 30) {
                int idx = (y - 30) / 22;
                if (idx >= 0 && idx < settingsCount && (y - 30) % 22 < 20) return idx;
            }
            return -1;
        }
        if (pauseMenu.confirmingQuit()) {
            if (y >= 132 && y < 172) {
                if (x >= 16 && x < 154) return -4;
                if (x >= 166 && x < 304) return -5;
            }
            return -1;
        }
        int n = pauseMenu.options();
        float rowH = n > 6 ? 22f : 26f;
        float step = rowH + 2f;
        if (x >= 8 && x < 312 && y >= 30 && y < 30 + n * step) {
            int idx = (int)((y - 30f) / step);
            float off = (y - 30f) - idx * step;
            if (idx >= 0 && idx < n && off < rowH) return idx;
        }
        if (y >= 208 && y < 236) {
            if (canHost) {
                if (x >= 8 && x < 156) return -2;
                if (x >= 164 && x < 312) return -3;
            } else if (x >= 8 && x < 312) {
                return -2;
            }
        }
        return -1;
    }

    private static void drawTopBackdrop(UpstreamTerrainRenderProbe target) {
        int gridColor = VariantCTheme.abgr(30, 37, 47, 255);
        for (int gx = 0; gx <= 400; gx += 40) {
            target.uiRect(gx, 0f, 1f, 240f, gridColor);
        }
        for (int gy = 0; gy <= 240; gy += 40) {
            target.uiRect(0f, gy, 400f, 1f, gridColor);
        }
        target.uiRect(0f, 0f, 400f, 2f, VariantCTheme.BORDER_AMBER);
        target.uiRect(0f, 238f, 400f, 2f, VariantCTheme.BORDER_SUBTLE);
    }
}
