package com.thresh.bsassist;

import android.graphics.Bitmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Finds red enemy blips in a screenshot. Coordinates normalised 0..1. */
public final class Vision {

    private Vision() {}

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public static List<float[]> redBlobs(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int step = Math.max(4, w / 96);
        int gw = Math.max(1, w / step);
        int gh = Math.max(1, h / step);

        boolean[] grid = new boolean[gw * gh];
        int[] pixels = new int[w];
        for (int gy = 0; gy < gh; gy++) {
            int y = Math.min(h - 1, gy * step + step / 2);
            bmp.getPixels(pixels, 0, w, 0, y, w, 1);
            for (int gx = 0; gx < gw; gx++) {
                int x = Math.min(w - 1, gx * step + step / 2);
                int c = pixels[x];
                int r = (c >> 16) & 0xff;
                int g = (c >> 8) & 0xff;
                int b = c & 0xff;
                grid[gy * gw + gx] = r > 150 && g < 95 && b < 95;
            }
        }

        boolean[] seen = new boolean[gw * gh];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        List<float[]> out = new ArrayList<>();

        for (int i = 0; i < grid.length; i++) {
            if (!grid[i] || seen[i]) continue;
            int count = 0;
            float sx = 0, sy = 0;
            queue.add(i);
            seen[i] = true;
            while (!queue.isEmpty()) {
                int c = queue.poll();
                int cx = c % gw;
                int cy = c / gw;
                count++;
                sx += cx;
                sy += cy;
                for (int[] d : DIRS) {
                    int nx = cx + d[0];
                    int ny = cy + d[1];
                    if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue;
                    int ni = ny * gw + nx;
                    if (grid[ni] && !seen[ni]) {
                        seen[ni] = true;
                        queue.add(ni);
                    }
                }
            }
            if (count >= 2) {
                float nx = (sx / count + 0.5f) / gw;
                float ny = (sy / count + 0.5f) / gh;
                out.add(new float[]{nx, ny, count});
            }
        }
        return out;
    }
}
