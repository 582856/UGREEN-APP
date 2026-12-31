package dev.ugphoto.bridge;

import com.ugreen.modulesbase.cpbase.base.ComposeBaseActivity;

/** Original 1.22.0 activity supplies UgreenTheme, lifecycle, language and window handling. */
public final class FolderSortSettingsActivity extends ComposeBaseActivity {
    private FolderSortNative screen;

    @Override public void p1(StubPadding padding, StubComposer composer, int flags) {
        if (screen == null) screen = new FolderSortNative(this);
        screen.render(padding, composer, flags);
    }

    @Override public void onBackPressed() {
        if (screen == null || !screen.back()) super.onBackPressed();
    }
}
