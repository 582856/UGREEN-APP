package dev.ugphoto.bridge;

import java.util.ArrayList;
import java.util.List;

public final class AlbumUpload {
    // The picker collapses a fully selected local album into a folder. Feed its files
    // to the ordinary upload path before the worker calculates its last batch index.
    public static List<?> files(List<?> selection) {
        ArrayList<Object> result = null;
        int index = 0;
        for (Object value : selection) {
            StubUploadItem item = (StubUploadItem) value;
            if (item.P0()) {
                if (result == null) result = new ArrayList<>(selection.subList(0, index));
                List<StubUploadItem> children = item.h();
                if (children != null) result.addAll(files(children));
            } else if (result != null) {
                result.add(item);
            }
            index++;
        }
        return result == null ? selection : result;
    }
}
