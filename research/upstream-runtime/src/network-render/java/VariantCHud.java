import arc.Core;
import arc.util.Strings;
import java.util.List;
import mindustry.Vars;
import mindustry.core.UI;
import mindustry.game.Team;
import mindustry.gen.Unit;
import mindustry.graphics.Pal;

/** Renders Variant C's Tactical Slate & Amber HUD on the 400x240 top screen. */
final class VariantCHud {
    private int lastStatusWave = -1;
    private int lastStatusEnemies = -1;
    private int lastStatusCopper = -1;
    private int lastCoreItemCount = -1;
    private int lastCoreItemDrawn = -1;
    private int lastObjCount = -1;
    private String lastObjFirst;

    void reset() {
        lastStatusWave = -1;
        lastStatusEnemies = -1;
        lastStatusCopper = -1;
        lastCoreItemCount = -1;
        lastCoreItemDrawn = -1;
        lastObjCount = -1;
        lastObjFirst = null;
    }

    float drawTopStatus(UpstreamTerrainRenderProbe target, Team winner, float frameSeconds,
                        boolean logLiveStatus) {
        var state = Vars.state;
        var rules = state.rules;
        var unit = Vars.player == null ? null : Vars.player.unit();
        var core = Vars.player == null || Vars.player.team() == null ? null : Vars.player.team().core();
        int copper = core == null ? 0 : core.items.get(mindustry.content.Items.copper);
        int enemies = Math.max(0, state.enemies);

        if (logLiveStatus && (state.wave != lastStatusWave || enemies != lastStatusEnemies || copper != lastStatusCopper)) {
            lastStatusWave = state.wave;
            lastStatusEnemies = enemies;
            lastStatusCopper = copper;
            System.out.println("UPSTREAM_STATUS_HUD wave=" + state.wave
                + " enemies=" + enemies + " copper=" + copper + " rows=4");
        }

        // Collect primary status text using stock UpstreamStatusRows rules.
        int enemyCores = 0;
        if (rules.attackMode && Vars.player != null && state.teams != null) {
            var playerTeam = Vars.player.team();
            for (var data : state.teams.present) {
                if (data.team != playerTeam) enemyCores += data.cores.size;
            }
        }

        String primaryLeft = "";
        String primaryRight = "";
        if (winner != null) {
            primaryLeft = Strings.stripColors(UpstreamStatusHud.roundTitle(winner));
            if (rules.waves) primaryRight = Core.bundle.get("stats.wave") + " " + state.wave;
        } else if (rules.waves) {
            primaryLeft = rules.winWave > 1 && rules.winWave >= state.wave
                ? Core.bundle.format("wave.cap", state.wave, rules.winWave)
                : Core.bundle.format("wave", state.wave);
            if (rules.waveTimer) {
                primaryRight = rules.waveTimer && Vars.logic.isWaitingWave()
                    ? Core.bundle.get("wave.waveInProgress")
                    : UpstreamStatusRows.formatTime((int)(state.wavetime / 60f));
            } else if (enemies == 0) {
                primaryRight = Core.bundle.get("waiting");
            }
        } else if (rules.attackMode) {
            primaryLeft = Core.bundle.format(enemyCores > 1 ? "wave.enemycores" : "wave.enemycore", Math.max(1, enemyCores));
        } else if (state.isCampaign()) {
            primaryLeft = Core.bundle.get("sector.curcapture");
        } else {
            primaryLeft = state.map != null ? Strings.stripColors(state.map.name()) : "Mindustry";
        }
        primaryLeft = Strings.stripColors(primaryLeft);
        primaryRight = Strings.stripColors(primaryRight);

        boolean showEnemyRow = enemies > 0;
        boolean showHp = unit != null && unit.maxHealth() > 0;
        boolean showAmmo = unit != null && unit.type != null && unit.type.ammoCapacity > 0;
        boolean showFps = Core.settings != null && Core.settings.getBool("showperformance", false);

        float cardX = 4f, cardY = 4f, cardW = 152f;
        float contentH = 18f;
        if (showEnemyRow) contentH += 13f;
        if (showHp) contentH += 14f;
        if (showAmmo) contentH += 9f;
        if (showFps) contentH += 12f;

        boolean alert = showEnemyRow || UpstreamNotification.current() != null;
        int accent = alert ? VariantCTheme.BORDER_RED : VariantCTheme.BORDER_AMBER;
        target.uiBox(cardX, cardY, cardW, contentH, VariantCTheme.BG_HUD, VariantCTheme.BORDER_SUBTLE, accent);

        float ty = cardY + 3f;
        VariantCTheme.drawText(target, primaryLeft, cardX + 7f, ty,
            primaryRight.isEmpty() ? cardW - 12f : 86f, 0.64f, VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);
        if (!primaryRight.isEmpty()) {
            VariantCTheme.drawText(target, primaryRight, cardX + cardW - 5f, ty + 1f,
                54f, 0.56f, VariantCTheme.ALIGN_RIGHT, VariantCTheme.TEXT_PRIMARY);
        }
        ty += 14f;

        if (showEnemyRow) {
            String enemyText = Strings.stripColors(Core.bundle.format(enemies == 1 ? "wave.enemy" : "wave.enemies", enemies));
            VariantCTheme.drawText(target, enemyText, cardX + 7f, ty,
                cardW - 12f, 0.56f, VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_RED);
            ty += 13f;
        }

        if (showHp) {
            float hpFrac = Math.max(0f, Math.min(1f, unit.health / unit.maxHealth()));
            int hpColor = hpFrac > 0.5f ? VariantCTheme.BORDER_GREEN
                : hpFrac > 0.25f ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_RED;
            VariantCTheme.drawProgressBar(target, cardX + 7f, ty, cardW - 12f, 11f, hpFrac, hpColor, VariantCTheme.BORDER_SUBTLE);
            String hpText = Math.round(unit.health) + "/" + Math.round(unit.maxHealth());
            VariantCTheme.drawText(target, hpText, cardX + 7f + (cardW - 12f) * 0.5f, ty,
                cardW - 16f, 0.52f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
            ty += 14f;
        }

        if (showAmmo) {
            float ammoFrac = Math.max(0f, Math.min(1f, unit.ammof()));
            VariantCTheme.drawProgressBar(target, cardX + 7f, ty, cardW - 12f, 6f, ammoFrac,
                VariantCTheme.BORDER_CYAN, VariantCTheme.BORDER_SUBTLE);
            ty += 9f;
        }

        if (showFps) {
            int fps = frameSeconds > 0f ? Math.round(1f / frameSeconds) : 0;
            VariantCTheme.drawText(target, "FPS " + fps, cardX + 7f, ty,
                cardW - 12f, 0.52f, VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_MUTED);
        }

        float nextY = cardY + contentH + 3f;
        String notice = UpstreamNotification.current();
        if (notice != null && !notice.isEmpty()) {
            String cleanNotice = Strings.stripColors(notice);
            target.uiBox(158f, 4f, 174f, 18f, VariantCTheme.BG_ACTIVE_RED, VariantCTheme.BORDER_RED, VariantCTheme.BORDER_RED);
            VariantCTheme.drawText(target, cleanNotice, 245f, 6f, 162f, 0.56f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
        }
        return nextY;
    }

    float drawObjectives(UpstreamTerrainRenderProbe target, float y, boolean logChanges) {
        var rows = UpstreamObjectiveHud.collect(Vars.state.rules);
        String first = rows.isEmpty() ? null : rows.get(0).text();
        boolean changed = rows.size() != lastObjCount || (first != null && !first.equals(lastObjFirst));
        if (changed) {
            lastObjCount = rows.size();
            lastObjFirst = first;
        }
        for (int i = 0; i < rows.size() && y + 18f < 210f; i++) {
            var row = rows.get(i);
            String text = row.text();
            int lines = 1;
            for (int k = 0; k < text.length(); k++) {
                if (text.charAt(k) == '\n') lines++;
            }
            float h = Math.max(18f, lines * 12f + 6f);
            target.uiBox(4f, y, 152f, h, VariantCTheme.BG_HUD, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_CYAN);
            float tx = 10f;
            float maxW = 138f;
            if (row.icon() != null && row.icon().found()) {
                var icon = row.icon();
                target.uiAtlasSprite(UpstreamTerrainDrawProbe.pageIndex(icon), icon.getX(), icon.getY(),
                    icon.width, icon.height, 9f, y + (h - 14f) * 0.5f, 14f, 14f, -1);
                tx = 26f;
                maxW = 122f;
            }
            VariantCTheme.drawText(target, text, tx, y + 3f, maxW, 0.56f, VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_PRIMARY);
            if (logChanges && changed) {
                System.out.println("UPSTREAM_OBJECTIVE_HUD icon=" + row.contentName()
                    + " text=" + row.text().replace('\n', '|'));
            }
            y += h + 2f;
        }
        return y;
    }

    void drawCoreItems(UpstreamTerrainRenderProbe target, UpstreamCoreItems.Tracker tracker) {
        if (Core.settings != null && !Core.settings.getBool("coreitems", true)) return;
        List<UpstreamCoreItems.Entry> items = tracker.live();
        int count = items.size();
        boolean compact3 = count > 8;
        int cols = compact3 ? 3 : 2;
        float chipW = 54f, chipH = 16f, gap = 2f;
        float rightEdge = (Core.settings == null || Core.settings.getBool("minimap", true)) ? 334f : 396f;
        float startX = rightEdge - cols * (chipW + gap);
        float y = 4f;
        int drawn = 0;
        for (int i = 0; i < count; i++) {
            int col = i % cols;
            int row = i / cols;
            float cx = startX + col * (chipW + gap);
            float cy = y + row * (chipH + gap);
            if (cy + chipH > 100f) break;
            var entry = items.get(i);
            var item = entry.item();
            if (item.uiIcon == null) item.loadIcon();
            target.uiBox(cx, cy, chipW, chipH, VariantCTheme.BG_HUD, VariantCTheme.BORDER_SUBTLE, 0);
            if (item.uiIcon != null && item.uiIcon.found()) {
                var icon = item.uiIcon;
                target.uiAtlasSprite(UpstreamTerrainDrawProbe.pageIndex(icon), icon.getX(), icon.getY(),
                    icon.width, icon.height, cx + 2f, cy + 2f, 12f, 12f, -1);
            }
            VariantCTheme.drawText(target, entry.formatted(), cx + chipW - 3f, cy + 2f,
                chipW - 18f, 0.54f, VariantCTheme.ALIGN_RIGHT,
                entry.amount() == 0 ? VariantCTheme.TEXT_MUTED : VariantCTheme.TEXT_PRIMARY);
            drawn++;
        }
        int usedCols = count == 0 ? 0 : Math.min(cols, count);
        if (count != lastCoreItemCount || drawn != lastCoreItemDrawn) {
            lastCoreItemCount = count;
            lastCoreItemDrawn = drawn;
            System.out.println("UPSTREAM_ITEM_ROWS items=" + count + " drawn=" + drawn + " columns=" + usedCols);
        }
    }

    void drawPositionBadge(UpstreamTerrainRenderProbe target) {
        if (Core.settings == null || !Core.settings.getBool("position", false)) return;
        Unit unit = Vars.player == null ? null : Vars.player.unit();
        if (unit == null) return;
        float bx = 336f, by = 66f;
        target.uiBox(bx, by, 60f, 15f, VariantCTheme.BG_HUD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, unit.tileX() + "," + unit.tileY(), bx + 30f, by + 2f,
            54f, 0.52f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_CYAN);
    }

    void drawBossBar(UpstreamTerrainRenderProbe target) {
        var boss = UpstreamBossHud.collect();
        if (boss == null) return;
        float bx = 60f, by = 212f, bw = 280f, bh = 22f;
        target.uiBox(bx, by, bw, bh, VariantCTheme.BG_HUD, VariantCTheme.BORDER_RED, VariantCTheme.BORDER_RED);
        VariantCTheme.drawProgressBar(target, bx + 6f, by + 13f, bw - 12f, 6f, boss.fraction(),
            VariantCTheme.BORDER_RED, VariantCTheme.BORDER_SUBTLE);
        VariantCTheme.drawText(target, boss.markup(), bx + bw * 0.5f, by + 1f,
            bw - 16f, 0.52f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
    }

    void drawPauseTopOverlay(UpstreamTerrainRenderProbe target, UpstreamPauseMenu pauseMenu,
                             UpstreamSettingsMenu settingsMenu, boolean settingsOpen,
                             String[] settingsRows, boolean canHost, boolean hosting) {
        target.uiRect(0f, 0f, 400f, 240f, VariantCTheme.BG_SCRIM);
        float px = 64f, py = 14f, pw = 272f, ph = 212f;
        target.uiBox(px, py, pw, ph, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_BRIGHT, VariantCTheme.BORDER_AMBER);

        String title = Core.bundle.get(Vars.state.isPaused() ? "paused" : "menu");
        VariantCTheme.drawText(target, title, px + pw * 0.5f, py + 7f, pw - 20f, 0.78f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);

        var sector = Vars.state.rules.sector;
        String subtitle = sector != null
            ? sector.planet.localizedName + " / " + sector.name()
            : (Vars.state.map != null ? Strings.stripColors(Vars.state.map.name()) : "");
        if (!subtitle.isEmpty()) {
            VariantCTheme.drawText(target, subtitle, px + pw * 0.5f, py + 24f, pw - 24f, 0.56f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_MUTED);
        }

        if (settingsOpen) {
            float ry = py + 42f;
            float rowH = 17f;
            for (int i = 0; i < settingsRows.length && i < 9; i++) {
                boolean selected = settingsMenu.selected() == i;
                target.uiBox(px + 12f, ry, pw - 24f, rowH - 2f,
                    selected ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD_ALT,
                    selected ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                    selected ? VariantCTheme.BORDER_AMBER : 0);
                VariantCTheme.drawText(target, settingsRows[i], px + 20f, ry + 2f, pw - 40f, 0.52f,
                    VariantCTheme.ALIGN_LEFT, selected ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
                ry += rowH;
            }
            return;
        }

        float ry = py + 44f;
        float rowH = pauseMenu.options() > 6 ? 19f : 22f;
        for (int i = 0; i < pauseMenu.options(); i++) {
            boolean selected = i == pauseMenu.selected();
            String label = Core.bundle.get(pauseMenu.actionAt(i).labelKey);
            target.uiBox(px + 16f, ry, pw - 32f, rowH - 3f,
                selected ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                selected ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                selected ? VariantCTheme.BORDER_AMBER : 0);
            VariantCTheme.drawText(target, label, px + pw * 0.5f, ry + 2f, pw - 44f, 0.60f,
                VariantCTheme.ALIGN_CENTER, selected ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
            ry += rowH;
        }

        if (pauseMenu.confirmingQuit()) {
            target.uiBox(px + 12f, py + ph - 28f, pw - 24f, 22f,
                VariantCTheme.BG_ACTIVE_RED, VariantCTheme.BORDER_RED, VariantCTheme.BORDER_RED);
            VariantCTheme.drawText(target, Strings.stripColors(Core.bundle.get("quit.confirm")),
                px + pw * 0.5f, py + ph - 24f, pw - 36f, 0.56f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
        } else {
            String hint = "Y  " + Core.bundle.get("database");
            if (canHost) {
                hint += "   |   R  " + Strings.stripColors(Core.bundle.get(hosting ? "close" : "hostserver.mobile"));
            }
            VariantCTheme.drawText(target, hint, px + pw * 0.5f, py + ph - 18f, pw - 20f, 0.52f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_MUTED);
        }
    }

    void drawListTopOverlay(UpstreamTerrainRenderProbe target, String title, String subtitle,
                            String[] options, int selected, String hint) {
        target.uiRect(0f, 0f, 400f, 240f, VariantCTheme.BG_SCRIM);
        float px = 64f, py = 20f, pw = 272f, ph = 200f;
        target.uiBox(px, py, pw, ph, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_BRIGHT, VariantCTheme.BORDER_AMBER);
        VariantCTheme.drawText(target, Strings.stripColors(title), px + pw * 0.5f, py + 8f, pw - 20f, 0.76f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);
        if (subtitle != null && !subtitle.isEmpty()) {
            VariantCTheme.drawText(target, Strings.stripColors(subtitle), px + pw * 0.5f, py + 26f, pw - 24f, 0.54f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_MUTED);
        }
        float ry = py + 48f;
        for (int i = 0; i < options.length && i < 6; i++) {
            boolean active = i == selected;
            target.uiBox(px + 18f, ry, pw - 36f, 21f,
                active ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                active ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
                active ? VariantCTheme.BORDER_AMBER : 0);
            VariantCTheme.drawText(target, Strings.stripColors(options[i]), px + pw * 0.5f, ry + 3f, pw - 48f, 0.60f,
                VariantCTheme.ALIGN_CENTER, active ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
            ry += 24f;
        }
        if (hint != null && !hint.isEmpty()) {
            VariantCTheme.drawText(target, Strings.stripColors(hint), px + pw * 0.5f, py + ph - 18f, pw - 24f, 0.52f,
                VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_MUTED);
        }
    }
}
