package com.tamikip.atlas.data;

public record AncientQuest(int stage, int x, int y, int z, long origin, int progress) {
    public AncientQuest(int stage, int x, int y, int z, long origin) { this(stage, x, y, z, origin, 0); }
    public static final int AVAILABLE = 0, SEARCHING = 1, ACTIVE = 2, COMPLETE = 3, NOT_FOUND = 4;
    public static final AncientQuest EMPTY = new AncientQuest(AVAILABLE, 0, 0, 0, 0);
    public boolean reached(boolean overworld, boolean insidePiece, long structureOrigin) {
        return stage == ACTIVE && overworld && insidePiece && origin == structureOrigin;
    }
    public AncientQuest complete() { return new AncientQuest(COMPLETE, x, y, z, origin, progress); }
    public AncientQuest progress(int value) { return new AncientQuest(stage, x, y, z, origin, value); }
}
