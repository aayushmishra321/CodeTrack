package dev.codetrack.common;

import java.util.List;

public record ApiPage<T>(List<T> items, long total, int page, int size) {
    public static int clampSize(Integer size) {
        return size == null ? 25 : Math.max(1, Math.min(size, 100));
    }
    public static int clampPage(Integer page) {
        return page == null ? 0 : Math.max(0, page);
    }
}
