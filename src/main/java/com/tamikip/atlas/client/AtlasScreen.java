package com.tamikip.atlas.client;

import com.mojang.math.Axis;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import static com.tamikip.atlas.client.AtlasUi.*;

public final class AtlasScreen extends Screen {
    private record Place(Component name, int x, int z, int kind, long waypoint, UUID anchor, String dimension) {
        Place(Component name, int x, int z, int kind, long waypoint) { this(name, x, z, kind, waypoint, null, AtlasClient.dimension()); }
    }
    public final MapView view;
    private MapTextures textures;
    private final MapFog fog = AtlasClient.mapFog();
    private AtlasData current;
    private RegionOverlay currentRegions;
    private boolean dragging, zoomDragging, journalOpen, waypointOpen;
    private Place selected, hovered;
    private final List<Place> listed = new ArrayList<>(), results = new ArrayList<>();
    private int panelX, panelHeight, zoomY, zoomHeight, searchWidth, titleWidth, journalOffset, searchCursor, resultOffset;
    private EditBox search;
    private List<Long> searchRegions = List.of();
    private final Set<String> searchKeys = new HashSet<>();
    private String query = "";
    private final List<BiomeRegion> hoverCache = new ArrayList<>();
    private BiomeRegion.Search regionSearch;
    private BiomeRegion raisedRegion;
    private String hoveredBiome;
    private long hoverRevision = -1, hoverRefresh, hoverFrame;
    private double hoverAmount;
    private boolean contextOpen;
    private int contextX, contextY, contextWorldX, contextWorldZ, pointerX, pointerZ;
    private Place contextPlace;
    private static final int MENU_WIDTH = 166, MENU_HEIGHT = 105;
    private Control teleport;
    private Object anchors;

    public AtlasScreen() {
        super(Component.translatable("atlas.title"));
        var player = Minecraft.getInstance().player;
        view = new MapView(player == null ? 0 : player.getX(), player == null ? 0 : player.getZ(), .9);
    }
    @Override protected void init() {
        titleWidth = Math.min(164, width - 188); searchWidth = Math.min(188, width - 32);
        panelX = width - Math.min(206, width - 24); panelHeight = Math.min(266, height - 148);
        zoomHeight = height < 320 ? 98 : 128;
        zoomY = Math.max(103, Math.min(180, height - zoomHeight - 60));
        addRenderableWidget(new Control(width - 38, 18, 26, 26, Component.translatable("gui.close"), Sprite.CLOSE, true, b -> onClose()));
        addRenderableWidget(new Control(width - 92, 63, 80, 25, Component.translatable("atlas.journal"), Sprite.BOOK, false,
            b -> { journalOpen = !journalOpen; setFocused(null); }));
        addRenderableWidget(new Control(20, zoomY + 3, 22, 22, Component.literal("+"), null, true,
            b -> zoom(1.35, width / 2.0, height / 2.0)));
        addRenderableWidget(new Control(20, zoomY + zoomHeight - 26, 22, 22, Component.literal("−"), null, true,
            b -> zoom(1 / 1.35, width / 2.0, height / 2.0)));
        addRenderableWidget(new Control(width - 144, height - 48, 128, 31, Component.translatable("atlas.recenter"), Sprite.TARGET, false, b -> recenter()));
        teleport = addRenderableWidget(new Control(panelX + 13, 96 + anchorHeight() - 37, width - panelX - 38, 27,
            Component.translatable("atlas.anchor.teleport"), null, false, b -> { if (selected != null && selected.anchor() != null) AnchorClient.teleport(selected.anchor()); }));
        teleport.visible = false; AnchorClient.refresh();
        String value = search == null ? "" : search.getValue();
        contextOpen = false;
        search = new InkEditBox(font, 44, 77, searchWidth - 45, 13, Component.translatable("atlas.search"));
        search.setBordered(false); search.setTextColor(INK); search.setTextShadow(false); search.setMaxLength(64);
        search.setHint(Component.translatable("atlas.search")); search.setValue(value); search.setResponder(this::startSearch);
        addRenderableWidget(search); startSearch(value);
    }
    public void recenter() {
        if (minecraft.player != null) { view.x = minecraft.player.getX(); view.z = minecraft.player.getZ(); }
    }
    @Override public boolean isPauseScreen() { return false; }
    public int readyDetailDensity() { return textures == null ? 0 : textures.readyDensity(); }
    public String hoveredBiome() { return hoveredBiome; }
    public double biomeLift() { return hoverAmount * 4; }
    public boolean journalOpen() { return journalOpen; }
    public int searchResultCount() { return results.size(); }
    public boolean contextOpen() { return contextOpen; }
    public int pointerX() { return pointerX; }
    public int pointerZ() { return pointerZ; }
    private int coordsWidth() { return Math.max(99, font.width("X " + pointerX + "   Z " + pointerZ) + 24); }
    private int coordsLeft() { return width >= 540 ? width - 151 - coordsWidth() : 16; }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partialTick) {}
    @Override public void removed() { if (!waypointOpen && textures != null) textures.suspend(); if (current != null) current.flush(); }
    void finishWaypoint(boolean returning) { waypointOpen = false; if (!returning && textures != null) textures.suspend(); }
    @Override public void tick() {
        if (current == null || query.isEmpty()) return;
        for (int n = 0; n < 2 && searchCursor < searchRegions.size(); n++) {
            long key = searchRegions.get(searchCursor++);
            var tile = current.tile((int) (key >> 32), (int) key, false);
            if (tile == null) continue;
            for (var label : current.labels(tile)) {
                var name = Names.region(label.biome());
                if (matches(name, label.biome()) && searchKeys.add(label.biome()))
                    results.add(new Place(name, label.x(), label.z(), 2, 0));
            }
            var checked = new HashSet<String>();
            for (int i = 0; i < tile.cells.length; i++) {
                var cell = tile.cells[i];
                if (cell == null || cell.isVoid()) continue;
                int x = tile.x * AtlasData.SPAN + i % AtlasData.SIZE * AtlasData.CELL + 2;
                int z = tile.z * AtlasData.SPAN + i / AtlasData.SIZE * AtlasData.CELL + 2;
                String id = current.regionId(x, z);
                if (searchKeys.contains(id) || !checked.add(id)) continue;
                var name = Names.region(id);
                if (matches(name, id) && searchKeys.add(id)) results.add(new Place(name, x, z, 2, 0));
            }
        }
    }
    private List<Place> places() {
        var all = new ArrayList<Place>();
        if (current != null) for (var marker : current.markers())
            all.add(new Place(Names.structure(marker.id()), marker.x(), marker.z(), 0, 0));
        if (AtlasClient.waypoints() != null) for (var point : AtlasClient.waypoints().points())
            all.add(new Place(Component.literal(point.name()), point.x(), point.z(), 1, point.id()));
        for (var a : AnchorClient.state().anchors())
            all.add(new Place(Component.literal(a.name()), a.x(), a.z(), 3, 0, a.id(), a.dimension()));
        return all;
    }
    private void startSearch(String text) {
        query = text.strip().toLowerCase(Locale.ROOT); results.clear(); searchKeys.clear(); searchCursor = resultOffset = 0;
        if (query.isEmpty() || current == null) { searchRegions = List.of(); return; }
        for (var place : places()) if (matches(place.name(), "")) results.add(place);
        searchRegions = new ArrayList<>(current.regionKeys());
        searchRegions.sort(Comparator.comparingDouble(key -> Math.hypot((int) (key >> 32) * AtlasData.SPAN - view.x,
            (int) (long) key * AtlasData.SPAN - view.z)));
    }
    private boolean matches(Component name, String id) {
        return name.getString().toLowerCase(Locale.ROOT).contains(query) || id.toLowerCase(Locale.ROOT).contains(query);
    }
    private boolean searching() { return search != null && search.isFocused() && !query.isEmpty(); }
    private int searchRows() { return Math.min(6, Math.max(1, (height - 138) / 25)); }
    private int searchHeight() { return 26 + Math.min(searchRows(), results.size()) * 25; }
    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }
    private boolean blocked(double x, double y) {
        return inside(x, y, 7, 4, titleWidth + 22, 59) || inside(x, y, 16, 68, searchWidth, 27)
            || inside(x, y, width - 154, 13, 145, 38) || inside(x, y, width - 95, 60, 87, 32)
            || inside(x, y, 14, zoomY, 36, zoomHeight)
            || (zoomY >= 163 && inside(x, y, 14, zoomY - 71, 36, 67))
            || inside(x, y, width - 148, height - 51, 136, 37)
            || inside(x, y, coordsLeft(), height - 42, coordsWidth(), 22)
            || (contextOpen && inside(x, y, contextX, contextY, MENU_WIDTH, MENU_HEIGHT))
            || (journalOpen && inside(x, y, panelX, 96, width - 12 - panelX, panelHeight))
            || (anchorSelected() && inside(x, y, panelX, 96, width - 12 - panelX, anchorHeight()))
            || (searching() && inside(x, y, 16, 98, searchWidth + 20, searchHeight()));
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (contextOpen) { pointerX = contextWorldX; pointerZ = contextWorldZ; }
        else if (mouseX >= 0 && mouseX < width && mouseY >= 0 && mouseY < height) {
            pointerX = (int) Math.floor(view.worldX(mouseX, width));
            pointerZ = (int) Math.floor(view.worldZ(mouseY, height));
        }
        AtlasClient.ensureSession(); var data = AtlasClient.data();
        textures = AtlasClient.mapTextures(data);
        if (anchors != AnchorClient.state()) {
            anchors = AnchorClient.state();
            if (selected != null && selected.anchor() != null) {
                UUID id = selected.anchor(); selected = places().stream().filter(p -> id.equals(p.anchor())).findFirst().orElse(null);
            }
            startSearch(search.getValue());
        }
        teleport.visible = anchorSelected();
        teleport.active = teleport.visible && !AnchorClient.pending() && (AnchorClient.state().quick() || AnchorClient.state().stone());
        teleport.setMessage(Component.translatable(AnchorClient.pending() ? "atlas.anchor.busy" : "atlas.anchor.teleport"));
        if (current != data || currentRegions != (data == null ? null : data.regions())) {
            current = data; selected = null;
            currentRegions = data == null ? null : data.regions();
            search.setHint(Component.translatable(currentRegions == null ? "atlas.search" : "atlas.search.realms"));
            hoverCache.clear(); regionSearch = null; raisedRegion = null; hoveredBiome = null; hoverAmount = 0; hoverRevision = -1;
            startSearch(search.getValue());
        }
        fog.draw(g, view, width, height);
        hovered = null; g.enableScissor(0, 0, width, height);
        if (data != null) {
            textures.begin(view.scale * minecraft.getWindow().getGuiScale(), width, height);
            var visible = new HashSet<Long>(); var labels = new ArrayList<AtlasData.Label>();
            int minX = Math.floorDiv((int) Math.floor(view.worldX(0, width)), AtlasData.SPAN);
            int maxX = Math.floorDiv((int) Math.ceil(view.worldX(width, width)), AtlasData.SPAN);
            int minZ = Math.floorDiv((int) Math.floor(view.worldZ(0, height)), AtlasData.SPAN);
            int maxZ = Math.floorDiv((int) Math.ceil(view.worldZ(height, height)), AtlasData.SPAN);
            for (int z = minZ; z <= maxZ; z++) for (int x = minX; x <= maxX; x++) {
                var tile = data.tile(x, z, false); if (tile == null) continue;
                visible.add(AtlasData.key(x, z));
                int sx = view.screenX(x * AtlasData.SPAN, width), sy = view.screenZ(z * AtlasData.SPAN, height);
                int size = view.screenX((x + 1) * AtlasData.SPAN, width) - sx;
                int tileHeight = view.screenZ((z + 1) * AtlasData.SPAN, height) - sy;
                textures.draw(g, data, tile, sx, sy, size, tileHeight, true); labels.addAll(data.labels(tile));
            }
            textures.retain(visible); updateBiomeHover(data, mouseX, mouseY);
            textures.drawHover(g, raisedRegion, hoverAmount); drawLabels(g, labels); prepare();
            for (var place : places()) {
                if (!place.dimension().equals(AtlasClient.dimension())) continue;
                int sx = view.screenX(place.x(), width), sy = view.screenZ(place.z(), height) - liftAt(place.x(), place.z());
                if (sx < -12 || sx > width + 12 || sy < -15 || sy > height + 15) continue;
                boolean hover = !contextOpen && Math.abs(mouseX - sx) < 10 && Math.abs(mouseY - sy) < 12 && !blocked(mouseX, mouseY);
                if (hover) hovered = place;
                int size = hover || place.equals(selected) ? 19 : 16;
                if (place.anchor() != null) anchor(g, sx - (size + 8) / 2, sy - (size + 8) / 2, size + 8);
                else sprite(g, place.kind() == 1 ? Sprite.HOME : Sprite.LANDMARK, sx - size / 2, sy - size / 2, size, size + 5);
                if (place.equals(selected)) {
                    String name = font.plainSubstrByWidth(place.name().getString(), 110);
                    int w = font.width(name) + 22;
                    sprite(g, Sprite.BAR, sx + 11, sy - 8, w, 23);
                    g.drawString(font, name, sx + 22, sy, INK, false);
                }
            }
            var destination = NavigationClient.active();
            if (NavigationClient.sameDimension(destination)) {
                int sx = view.screenX(destination.x() + .5, width), sy = view.screenZ(destination.z() + .5, height) - liftAt(destination.x(), destination.z());
                QuestArt.icon(g, 15, sx - 14, sy - 14, 28, 0xC02D3949);
                QuestArt.icon(g, 11, sx - 13, sy - 13, 26, QuestScreen.GOLD);
                String name = font.plainSubstrByWidth(destination.name(), 110);
                g.drawString(font, name, sx - font.width(name) / 2, sy + 17, 0xFFFFF2CC, true);
            }
            if (minecraft.player != null) {
                int px = view.screenX(minecraft.player.getX(), width), py = view.screenZ(minecraft.player.getZ(), height)
                    - liftAt(minecraft.player.getBlockX(), minecraft.player.getBlockZ());
                g.pose().pushPose(); g.pose().translate(px, py, 0); g.pose().mulPose(Axis.ZP.rotationDegrees(minecraft.player.getYRot()));
                sprite(g, Sprite.PLAYER, -8, -8, 16, 22); g.pose().popPose();
            }
        }
        g.disableScissor(); g.pose().pushPose(); g.pose().translate(0, 0, 200); prepare(); drawChrome(g);
        if (journalOpen) drawJournal(g, mouseX, mouseY);
        else if (anchorSelected()) drawAnchorCard(g);
        super.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
        if (contextOpen) drawContext(g, mouseX, mouseY);
        else if (searching()) drawSearch(g, mouseX, mouseY);
        else if (hovered != null) g.renderTooltip(font, List.of(hovered.name().getVisualOrderText(),
            Component.literal("X " + hovered.x() + "   Z " + hovered.z()).getVisualOrderText()), mouseX, mouseY);
        else if (hoveredBiome != null) drawBiomeCard(g, mouseX, mouseY);
    }
    private void updateBiomeHover(AtlasData data, int mouseX, int mouseY) {
        long now = System.nanoTime();
        double seconds = hoverFrame == 0 ? 0 : Math.min(.05, (now - hoverFrame) / 1e9); hoverFrame = now;
        if (hoverRevision != data.revision() && now - hoverRefresh > 250_000_000L) {
            hoverCache.clear(); regionSearch = null; hoverRevision = data.revision(); hoverRefresh = now;
        }
        boolean map = !contextOpen && !dragging && !zoomDragging && mouseX >= 0 && mouseX < width && mouseY >= 0 && mouseY < height && !blocked(mouseX, mouseY);
        var point = map ? textures.pick(mouseX, mouseY) : null;
        var cell = point == null ? null : data.cell(point.x(), point.z());
        if (cell != null && cell.isVoid()) cell = null;
        hoveredBiome = cell == null ? null : data.regionId(point.x(), point.z());
        BiomeRegion target = null;
        if (cell == null) regionSearch = null;
        else {
            for (var cached : hoverCache) if (cached.biome().equals(hoveredBiome) && cached.contains(point.x(), point.z())) { target = cached; break; }
            if (target == null && data.regions() != null) {
                target = BiomeRegion.plate(hoveredBiome, data.regions()); hoverCache.add(target); regionSearch = null;
                if (hoverCache.size() > 6) hoverCache.removeFirst();
            }
            if (target == null) {
                if (regionSearch == null || !regionSearch.biome().equals(cell.biome())) regionSearch = BiomeRegion.search(data, point.x(), point.z());
                if (regionSearch != null && regionSearch.advance(data, 4096)) {
                    var result = regionSearch.result(); hoverCache.add(result); regionSearch = null;
                    if (hoverCache.size() > 6) hoverCache.removeFirst();
                    if (result.contains(point.x(), point.z())) target = result;
                }
            } else regionSearch = null;
        }
        if (target != null && target != raisedRegion) { raisedRegion = target; hoverAmount = 0; }
        boolean ready = textures.prepareHover(target);
        hoverAmount += Math.clamp((ready ? 1 : 0) - hoverAmount, -seconds * 7, seconds * 7);
        if (hoverAmount < .001 && target == null) raisedRegion = null;
    }
    private int liftAt(int x, int z) {
        return raisedRegion != null && raisedRegion.contains(x, z) ? (int) Math.round(4 * hoverAmount) : 0;
    }
    private void drawBiomeCard(GuiGraphics g, int mouseX, int mouseY) {
        int cardWidth = Math.min(211, width - 24), textWidth = cardWidth - 26;
        var name = font.split(Names.region(hoveredBiome), textWidth);
        var description = font.split(Names.regionDescription(hoveredBiome), textWidth);
        int cardHeight = 60 + (name.size() + description.size()) * font.lineHeight;
        int x = mouseX + 15, y = mouseY + 15;
        if (x + cardWidth > width - 8) x = mouseX - cardWidth - 15;
        if (y + cardHeight > height - 8) y = mouseY - cardHeight - 12;
        x = Math.clamp(x, 8, Math.max(8, width - 8 - cardWidth)); y = Math.clamp(y, 8, Math.max(8, height - 8 - cardHeight));
        g.pose().pushPose(); g.pose().translate(0, 0, 400); prepare(); panel(g, x, y, cardWidth, cardHeight);
        g.drawString(font, Component.translatable(currentRegions == null ? "atlas.biome.card" : "atlas.realm.card"), x + 13, y + 11, MUTED, false);
        int lineY = y + 27;
        for (var line : name) { g.drawString(font, line, x + 13, lineY, INK, false); lineY += font.lineHeight; }
        g.hLine(x + 13, x + cardWidth - 14, lineY + 6, 0xFFB9AB83); lineY += 15;
        for (var line : description) { g.drawString(font, line, x + 13, lineY, MUTED, false); lineY += font.lineHeight; }
        g.pose().popPose();
    }
    private void drawLabels(GuiGraphics g, List<AtlasData.Label> labels) {
        labels.sort(Comparator.comparingInt(AtlasData.Label::area).reversed());
        var placed = new ArrayList<int[]>(); var previous = new HashMap<String, List<int[]>>();
        for (var label : labels) {
            if (label.area() * view.scale * view.scale < 10) continue;
            int x = view.screenX(label.x(), width), y = view.screenZ(label.z(), height) - liftAt(label.x(), label.z());
            if (x < 60 || x > width - 55 || y < 15 || y > height - 38 || blocked(x, y)) continue;
            Component name = Names.region(label.biome()); int w = font.width(name) / 2 + 8;
            boolean overlap = false;
            for (var other : placed) if (Math.abs(x - other[0]) < w + other[2] && Math.abs(y - other[1]) < 30) { overlap = true; break; }
            for (var other : previous.getOrDefault(label.biome(), List.of())) if (currentRegions != null || Math.hypot(x - other[0], y - other[1]) < 170) overlap = true;
            if (overlap) continue;
            g.drawString(font, name, x - font.width(name) / 2, y, PAPER, true); placed.add(new int[]{x, y, w});
            previous.computeIfAbsent(label.biome(), ignored -> new ArrayList<>()).add(new int[]{x, y});
        }
    }
    private void drawChrome(GuiGraphics g) {
        sprite(g, Sprite.TITLE, 22, 14, titleWidth, 48); sprite(g, Sprite.COMPASS, 7, 5, 57, 59);
        float size = Math.min(1.4f, (titleWidth - 54f) / font.width(title));
        g.pose().pushPose(); g.pose().translate(70, 25, 0); g.pose().scale(size, size, 1);
        g.drawString(font, title, 0, 0, INK, false); g.pose().popPose();
        if (width >= 350) {
            g.pose().pushPose(); g.pose().translate(70, 44, 0); g.pose().scale(.54f, .54f, 1);
            g.drawString(font, "T R A V E L E R ' S   A T L A S", 0, 0, MUTED, false); g.pose().popPose();
        }
        sprite(g, Sprite.BAR, 16, 68, searchWidth, 27); sprite(g, Sprite.SEARCH, 24, 75, 12, 12);
        sprite(g, Sprite.BAR, width - 150, 18, 104, 27); sprite(g, Sprite.DIMENSION, width - 142, 23, 17, 17);
        g.drawString(font, font.plainSubstrByWidth(Names.dimension(AtlasClient.dimension()).getString(), 67), width - 120, 28, INK, false);
        if (zoomY >= 163) {
            sprite(g, Sprite.NORTH, 17, zoomY - 60, 28, 48); g.drawString(font, "N", 28, zoomY - 71, PAPER, true);
        }
        sprite(g, Sprite.ZOOM, 17, zoomY, 28, zoomHeight);
        g.vLine(31, zoomY + 29, zoomY + zoomHeight - 29, 0xFF9C8A5D);
        double amount = Math.log(MapView.MAX_SCALE / view.scale) / Math.log(MapView.MAX_SCALE / MapView.MIN_SCALE);
        diamond(g, 31, zoomY + 32 + (int) Math.round(amount * (zoomHeight - 66)), 4, 0xFF827653);
        int coordinateWidth = coordsWidth(), coordinateX = coordsLeft();
        sprite(g, Sprite.COORDS, coordinateX, height - 42, coordinateWidth, 22);
        String coords = "X " + pointerX + "   Z " + pointerZ;
        g.drawString(font, coords, coordinateX + (coordinateWidth - font.width(coords)) / 2, height - 35, PAPER, false);
        if (width >= 650) g.drawCenteredString(font, Component.translatable("atlas.controls"), width / 2, height - 13, PAPER);
        if (current != null && current.regionCount() == 0) g.drawCenteredString(font, Component.translatable("atlas.explore"), width / 2, height / 2, PAPER);
    }
    private void drawJournal(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, panelX, 96, width - 12 - panelX, panelHeight);
        g.drawString(font, Component.translatable("atlas.journal"), panelX + 16, 112, INK, false);
        var sorted = places(); sorted.sort(Comparator.comparingDouble(p -> Math.hypot(p.x() - view.x, p.z() - view.z)));
        g.drawString(font, Component.translatable("atlas.count", sorted.size()), panelX + 16, 130, MUTED, false);
        g.hLine(panelX + 16, width - 28, 146, 0xFFB9AB83); listed.clear();
        int capacity = Math.max(1, (panelHeight - 72) / 30);
        journalOffset = Math.clamp(journalOffset, 0, Math.max(0, sorted.size() - capacity));
        for (int i = journalOffset; i < Math.min(sorted.size(), journalOffset + capacity); i++) {
            var place = sorted.get(i); int row = 155 + listed.size() * 30;
            if (inside(mouseX, mouseY, panelX + 12, row - 3, width - panelX - 36, 28)) g.fill(panelX + 12, row - 3, width - 24, row + 25, 0x226B754A);
            if (place.anchor() != null) anchor(g, panelX + 14, row - 2, 20);
            else sprite(g, place.kind() == 1 ? Sprite.HOME : Sprite.LANDMARK, panelX + 17, row, 12, 17);
            g.drawString(font, font.plainSubstrByWidth(place.name().getString(), width - panelX - 68), panelX + 37, row, INK, false);
            String detail = place.dimension().equals(AtlasClient.dimension()) ? Math.round(Math.hypot(place.x() - view.x, place.z() - view.z)) + " m" : Names.dimension(place.dimension()).getString();
            g.drawString(font, font.plainSubstrByWidth(detail, width - panelX - 68), panelX + 37, row + 12, MUTED, false);
            listed.add(place);
        }
        if (listed.isEmpty()) g.drawWordWrap(font, Component.translatable("atlas.no_structures"), panelX + 16, 158, width - panelX - 44, MUTED);
        if (!AtlasClient.structureSupport() && height > 370) g.drawWordWrap(font, Component.translatable("atlas.no_server"), panelX + 12, 104 + panelHeight, width - panelX - 36, PAPER);
    }
    private void drawSearch(GuiGraphics g, int mouseX, int mouseY) {
        g.pose().pushPose(); g.pose().translate(0, 0, 410); prepare(); panel(g, 16, 98, searchWidth + 20, searchHeight());
        if (results.isEmpty()) g.drawString(font, Component.translatable(searchCursor < searchRegions.size() ? "atlas.searching" : "atlas.search.empty"), 29, 108, MUTED, false);
        for (int i = resultOffset; i < Math.min(results.size(), resultOffset + searchRows()); i++) {
            var place = results.get(i); int row = 111 + (i - resultOffset) * 25;
            if (inside(mouseX, mouseY, 23, row - 4, searchWidth + 6, 24)) g.fill(23, row - 4, searchWidth + 29, row + 20, 0x226B754A);
            if (place.anchor() != null) anchor(g, 26, row - 2, 20);
            else sprite(g, place.kind() == 1 ? Sprite.HOME : place.kind() == 2 ? Sprite.DIMENSION : Sprite.LANDMARK, 29, row, 12, 16);
            g.drawString(font, font.plainSubstrByWidth(place.name().getString(), searchWidth - 31), 46, row, INK, false);
            g.drawString(font, "X " + place.x() + "   Z " + place.z(), 46, row + 11, MUTED, false);
        }
        g.pose().popPose();
    }
    static void diamond(GuiGraphics g, int x, int y, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int w = radius - Math.abs(dy); g.fill(x - w, y + dy, x + w + 1, y + dy + 1, PAPER);
            if (w > 1) g.fill(x - w + 2, y + dy, x + w - 1, y + dy + 1, color);
        }
    }
    private boolean anchorSelected() { return !journalOpen && selected != null && selected.anchor() != null; }
    private int anchorHeight() { return Math.min(147, height - 150); }
    private void drawAnchorCard(GuiGraphics g) {
        int cardHeight = anchorHeight(); boolean compact = cardHeight < 140;
        panel(g, panelX, 96, width - 12 - panelX, cardHeight);
        anchor(g, panelX + 10, 101, 28);
        int textWidth = width - panelX - 42;
        g.drawString(font, font.plainSubstrByWidth(selected.name().getString(), textWidth - 30), panelX + 41, 110, INK, false);
        if (!compact) g.drawString(font, font.plainSubstrByWidth(Names.dimension(selected.dimension()).getString(), textWidth), panelX + 15, 135, MUTED, false);
        g.drawString(font, "X " + selected.x() + "   Z " + selected.z(), panelX + 15, compact ? 126 : 148, MUTED, false);
        Component message = AnchorClient.message();
        if (message == null) message = Component.translatable(AnchorClient.state().quick() || AnchorClient.state().stone() ? "atlas.anchor.costs" : "atlas.anchor.requires_stone");
        var lines = font.split(message, textWidth);
        for (int i = 0; i < Math.min(compact ? 2 : 3, lines.size()); i++) g.drawString(font, lines.get(i), panelX + 15, (compact ? 140 : 167) + i * font.lineHeight, MUTED, false);
    }
    private void select(Place place) {
        selected = place; AnchorClient.select();
        if (place.dimension().equals(AtlasClient.dimension())) { view.x = place.x(); view.z = place.z(); }
        if (place.anchor() != null) journalOpen = false;
        setFocused(null);
    }
    private Place placeAt(double x, double y) {
        Place found = null;
        for (var place : places()) if (place.dimension().equals(AtlasClient.dimension()) && Math.abs(x - view.screenX(place.x(), width)) < 10
            && Math.abs(y - view.screenZ(place.z(), height) + liftAt(place.x(), place.z())) < 12) found = place;
        return found;
    }
    private void drawContext(GuiGraphics g, int mouseX, int mouseY) {
        g.pose().pushPose(); g.pose().translate(0, 0, 450); prepare();
        panel(g, contextX, contextY, MENU_WIDTH, MENU_HEIGHT);
        g.drawString(font, "X " + contextWorldX + "   Z " + contextWorldZ, contextX + 12, contextY + 11, MUTED, false);
        if (inside(mouseX, mouseY, contextX + 7, contextY + 29, MENU_WIDTH - 14, 23))
            g.fill(contextX + 7, contextY + 29, contextX + MENU_WIDTH - 7, contextY + 52, 0x226B754A);
        g.drawString(font, Component.translatable(contextPlace == null ? "atlas.context.add" : "atlas.waypoint.edit"),
            contextX + 14, contextY + 36, INK, false);
        for (int row = 1; row <= 2; row++) {
            int top = contextY + 29 + row * 23;
            if (inside(mouseX, mouseY, contextX + 7, top, MENU_WIDTH - 14, 23)) g.fill(contextX + 7, top, contextX + MENU_WIDTH - 7, top + 23, 0x226B754A);
            g.drawString(font, Component.translatable(row == 1 ? (NavigationClient.sameDimension(NavigationClient.active()) && NavigationClient.active().x() == contextWorldX && NavigationClient.active().z() == contextWorldZ ? "navigation.cancel" : "navigation.start") : StoryClient.isStory(QuestClient.tracked()) ? "quest.ancient.fixed" : "navigation.bind"),
                contextX + 14, top + 7, row == 2 && (QuestClient.tracked() == null || StoryClient.isStory(QuestClient.tracked())) ? MUTED : INK, false);
        }
        g.pose().popPose();
    }
    private void zoom(double factor, double x, double y) { view.zoom(factor, x, y, width, height); }
    private void slider(double y) {
        double amount = Math.clamp((y - zoomY - 32) / (zoomHeight - 66.0), 0, 1);
        zoom(MapView.MAX_SCALE * Math.pow(MapView.MIN_SCALE / MapView.MAX_SCALE, amount) / view.scale, width / 2.0, height / 2.0);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (contextOpen) { contextOpen = false; return true; }
        if (searching() && inside(x, y, 16, 98, searchWidth + 20, searchHeight())) {
            resultOffset = Math.clamp(resultOffset - (int) Math.signum(vertical), 0, Math.max(0, results.size() - searchRows())); return true;
        }
        if (journalOpen && inside(x, y, panelX, 96, width - 12 - panelX, panelHeight)) {
            journalOffset = Math.max(0, journalOffset - (int) Math.signum(vertical)); return true;
        }
        if (!blocked(x, y)) zoom(Math.pow(1.2, vertical), x, y); return true;
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (contextOpen) {
            boolean choose = button == 0 && inside(x, y, contextX + 7, contextY + 29, MENU_WIDTH - 14, 23);
            int action = button == 0 && inside(x, y, contextX + 7, contextY + 52, MENU_WIDTH - 14, 46) ? ((int) y - contextY - 52) / 23 + 1 : 0;
            contextOpen = false;
            if (choose) {
                waypointOpen = true;
                minecraft.setScreen(new WaypointScreen(this, contextPlace == null ? 0 : contextPlace.waypoint(),
                    contextPlace == null ? Component.translatable("atlas.waypoint.default").getString() : contextPlace.name().getString(),
                    contextWorldX, contextWorldZ));
            }
            if (action != 0) {
                String name = contextPlace == null ? Component.translatable("navigation.destination").getString() : contextPlace.name().getString();
                var target = new NavigationClient.Target(AtlasClient.dimension(), contextPlace == null ? 0 : contextPlace.waypoint(), name, contextWorldX, contextWorldZ);
                if (action == 1) {
                    var active = NavigationClient.active();
                    if (active != null && active.dimension().equals(target.dimension()) && active.x() == target.x() && active.z() == target.z()) QuestClient.clearTracking();
                    else NavigationClient.follow(target);
                } else if (QuestClient.tracked() != null) NavigationClient.bind(target);
            }
            return true;
        }
        if (button == 0 && searching() && inside(x, y, 16, 98, searchWidth + 20, searchHeight())) {
            int row = (int) (y - 107) / 25 + resultOffset;
            if (y >= 107 && row < Math.min(results.size(), resultOffset + searchRows())) select(results.get(row)); return true;
        }
        if (super.mouseClicked(x, y, button)) return true;
        if (button == 0 && journalOpen && inside(x, y, panelX, 96, width - 12 - panelX, panelHeight)) {
            int row = (int) (y - 152) / 30; if (y >= 152 && row < listed.size()) select(listed.get(row)); return true;
        }
        if (button == 0 && inside(x, y, 17, zoomY + 28, 28, zoomHeight - 56)) { zoomDragging = true; slider(y); return true; }
        if (button == 0 && inside(x, y, 16, 68, searchWidth, 27)) { setFocused(search); return true; }
        if (blocked(x, y)) return true;
        setFocused(null);
        if (button == 1 && AtlasClient.waypoints() != null) {
            dragging = zoomDragging = false;
            contextPlace = placeAt(x, y);
            if (contextPlace != null && contextPlace.kind() != 1) contextPlace = null;
            contextWorldX = contextPlace == null ? (int) Math.floor(view.worldX(x, width)) : contextPlace.x();
            contextWorldZ = contextPlace == null ? (int) Math.floor(view.worldZ(y, height)) : contextPlace.z();
            pointerX = contextWorldX; pointerZ = contextWorldZ;
            contextX = Math.clamp((int) x, 4, width - MENU_WIDTH - 4);
            contextY = Math.clamp((int) y, 4, height - MENU_HEIGHT - 4); contextOpen = true;
            return true;
        }
        if (button != 0) return false;
        Place clicked = placeAt(x, y);
        if (clicked != null) { selected = clicked; AnchorClient.select(); return true; }
        selected = null;
        dragging = true; return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (zoomDragging && button == 0) { slider(y); return true; }
        if (dragging && button == 0) { view.x -= dx / view.scale; view.z -= dy / view.scale; return true; }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        dragging = zoomDragging = false; return super.mouseReleased(x, y, button);
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (contextOpen && key == GLFW.GLFW_KEY_ESCAPE) { contextOpen = false; return true; }
        if (key == GLFW.GLFW_KEY_F && hasControlDown()) { setFocused(search); return true; }
        if (search.isFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { setFocused(null); return true; }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !results.isEmpty()) { select(results.get(resultOffset)); return true; }
            return super.keyPressed(key, scanCode, modifiers);
        }
        if (AtlasClient.OPEN.matches(key, scanCode)) { onClose(); return true; }
        if (key == GLFW.GLFW_KEY_R) { recenter(); return true; }
        return super.keyPressed(key, scanCode, modifiers);
    }
}
