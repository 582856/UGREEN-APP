package dev.ugphoto.bridge;

import android.content.Context;
import android.content.res.Configuration;

/** Match the MIUIX light and dark schemes on screens hosted by Android Views. */
final class MiuixTheme {
    private static final MiuixTheme LIGHT = new MiuixTheme(false);
    private static final MiuixTheme DARK = new MiuixTheme(true);

    final boolean dark;
    final int background, surface, surfaceVariant, primary, onPrimary;
    final int primaryContainer, onPrimaryContainer, text, secondary, muted, divider, danger, ripple;

    static MiuixTheme of(Context context) {
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES ? DARK : LIGHT;
    }

    private MiuixTheme(boolean dark) {
        this.dark = dark;
        background = dark ? 0xff000000 : 0xfff7f7f7;
        surface = dark ? 0xff242424 : 0xffffffff;
        surfaceVariant = dark ? 0xff3f3f3f : 0xfff0f0f0;
        primary = dark ? 0xff277af7 : 0xff3482ff;
        onPrimary = 0xffffffff;
        primaryContainer = dark ? 0xff2b3b54 : 0xffeaf2ff;
        onPrimaryContainer = dark ? 0xff84b7ff : 0xff2164c9;
        text = dark ? 0xfff2f2f2 : 0xff000000;
        secondary = dark ? 0xb3ffffff : 0x99000000;
        muted = dark ? 0x99ffffff : 0x87000000;
        divider = dark ? 0x1fffffff : 0x14000000;
        danger = dark ? 0xffff655c : 0xffd73b2c;
        ripple = dark ? 0x26ffffff : 0x14000000;
    }
}
