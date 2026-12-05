package com.docuflow.ocr;

/** Pixel coordinates of text on the rendered page image (origin top-left). */
public record BoundingBox(int x, int y, int width, int height) {

    public BoundingBox union(BoundingBox o) {
        int x1 = Math.min(x, o.x), y1 = Math.min(y, o.y);
        int x2 = Math.max(x + width, o.x + o.width), y2 = Math.max(y + height, o.y + o.height);
        return new BoundingBox(x1, y1, x2 - x1, y2 - y1);
    }
}
