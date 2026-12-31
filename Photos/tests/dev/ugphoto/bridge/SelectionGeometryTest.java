package dev.ugphoto.bridge;

public final class SelectionGeometryTest {
    public static void main(String[] args) {
        int cases = 0;
        for (float density : new float[]{1f, 1.5f, 2f, 2.625f, 3f, 3.5f, 4f}) {
            int overlap = (int) (2 * density);
            for (int heightDp : new int[]{320, 600, 840, 1200}) {
                int parent = Math.round(heightDp * density);
                for (int insetDp : new int[]{0, 16, 24, 48, 64}) {
                    int inset = Math.round(insetDp * density);
                    assert SelectionGeometry.lift(0, overlap, inset, density) == 0;
                    assert SelectionGeometry.visible(parent, Float.NaN) == 0;
                    assert SelectionGeometry.visible(parent, parent + 5f) == 0;
                    for (int dp : new int[]{60, 66, 76, 84, 100, 190, 224}) {
                        int visible = Math.round(dp * density);
                        float anchor = parent - visible + .25f;
                        int row = SelectionGeometry.visible(parent, anchor);
                        int top = (int) anchor + overlap - SelectionGeometry.lift(row, overlap, inset, density);
                        assert row == visible;
                        assert parent - top - row == inset + Math.round(10 * density);
                        // Applying the same native anchor on a Compose restart must not stack offsets.
                        assert SelectionGeometry.lift(row, overlap, inset, density)
                                == SelectionGeometry.lift(SelectionGeometry.visible(parent, anchor), overlap, inset, density);
                        cases++;
                    }
                    int prev = 0;
                    for (int h = 0; h <= 60 * density; h++) {
                        int lift = SelectionGeometry.lift(h, overlap, inset, density);
                        assert lift >= prev;
                        assert lift <= overlap + inset + Math.round(10 * density);
                        prev = lift;
                    }
                }
            }
        }
        System.out.println("Selection sheet bounds and dismissal passed for " + cases + " configurations.");
    }
}
