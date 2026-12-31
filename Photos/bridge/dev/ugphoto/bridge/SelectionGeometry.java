package dev.ugphoto.bridge;

/** Geometry for the visible part of the vertically anchored action sheet, in physical pixels. */
final class SelectionGeometry {
    static final int GAP_DP = 10;

    static int visible(int parentHeight, float anchor) {
        if (Float.isNaN(anchor)) return 0;
        return Math.max(0, parentHeight - Math.max(0, (int) anchor));
    }

    static int lift(int visible, int overlap, int inset, float density) {
        // The original offset places the sheet 2dp below its anchor. Do not leave an
        // invisible touch target in the navigation area when the sheet is dismissed.
        float progress = Math.min(1f, visible / (48f * density));
        return Math.round((Math.round(GAP_DP * density) + inset + overlap) * progress);
    }
}
