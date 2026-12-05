package mindustry.editor;

import arc.struct.IntSeq;

/** Stores each stock TileOp as two words on the handheld runtime. */
final class Arm11EditorHistory {
    private final IntSeq words = new IntSeq();

    int size() {
        return words.size / 2;
    }

    boolean isEmpty() {
        return words.isEmpty();
    }

    void setSize(int entries) {
        words.setSize(entries * 2);
    }

    void add(int low, int high) {
        words.add(low, high);
    }

    int low(int index) {
        return words.get(index * 2);
    }

    int high(int index) {
        return words.get(index * 2 + 1);
    }

    void set(int index, int low, int high) {
        words.set(index * 2, low);
        words.set(index * 2 + 1, high);
    }
}
