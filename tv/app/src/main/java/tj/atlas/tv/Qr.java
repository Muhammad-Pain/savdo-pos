package tj.atlas.tv;

import java.nio.charset.Charset;

/** QR (байт, сатҳи M, версияҳои 4–6 — то 106 ҳарф). */
final class Qr {
    private static final int[] EXP = new int[512], LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x;
            LOG[x] = i;
            x <<= 1;
            if (x > 255) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }

    private Qr() {}

    private static int[] ecc(int[] data, int n) {
        int[] g = new int[n + 1];
        g[0] = 1;
        for (int i = 0; i < n; i++) for (int j = i + 1; j > 0; j--) g[j] ^= g[j - 1] == 0 ? 0 : EXP[LOG[g[j - 1]] + i];
        int[] r = new int[data.length + n];
        System.arraycopy(data, 0, r, 0, data.length);
        for (int i = 0; i < data.length; i++) {
            int c = r[i];
            if (c == 0) continue;
            for (int j = 0; j <= n; j++) if (g[j] != 0) r[i + j] ^= EXP[LOG[g[j]] + LOG[c]];
        }
        int[] e = new int[n];
        System.arraycopy(r, data.length, e, 0, n);
        return e;
    }

    private static boolean inv(int k, int a, int b) {
        switch (k) {
            case 0: return (a + b) % 2 == 0;
            case 1: return a % 2 == 0;
            case 2: return b % 3 == 0;
            case 3: return (a + b) % 3 == 0;
            case 4: return (a / 2 + b / 3) % 2 == 0;
            case 5: return a * b % 2 + a * b % 3 == 0;
            case 6: return (a * b % 2 + a * b % 3) % 2 == 0;
            default: return (a * b % 3 + (a + b) % 2) % 2 == 0;
        }
    }

    static boolean[][] make(String text) {
        byte[] t = text.getBytes(Charset.forName("UTF-8"));
        int v, blocks, dc, ec, pos;
        if (t.length <= 62) { v = 4; blocks = 2; dc = 32; ec = 18; pos = 26; }
        else if (t.length <= 84) { v = 5; blocks = 2; dc = 43; ec = 24; pos = 30; }
        else { v = 6; blocks = 4; dc = 27; ec = 16; pos = 34; }
        int cap = blocks * dc, bit = 0;
        int[] buf = new int[cap];
        int[][] parts = new int[t.length + 2][];
        parts[0] = new int[] {4, 4};
        parts[1] = new int[] {t.length, 8};
        for (int i = 0; i < t.length; i++) parts[i + 2] = new int[] {t[i] & 255, 8};
        for (int[] p : parts) for (int i = p[1] - 1; i >= 0; i--) { if (((p[0] >> i) & 1) == 1) buf[bit >> 3] |= 128 >> (bit & 7); bit++; }
        if (bit + 4 <= cap * 8) bit += 4;
        bit = (bit + 7) / 8 * 8;
        for (int i = bit / 8, k = 0; i < cap; i++, k++) buf[i] = k % 2 == 0 ? 236 : 17;
        int[][] d = new int[blocks][], e = new int[blocks][];
        for (int i = 0; i < blocks; i++) { d[i] = new int[dc]; System.arraycopy(buf, i * dc, d[i], 0, dc); e[i] = ecc(d[i], ec); }
        int[] all = new int[blocks * (dc + ec)];
        int n = 0;
        for (int j = 0; j < dc; j++) for (int i = 0; i < blocks; i++) all[n++] = d[i][j];
        for (int j = 0; j < ec; j++) for (int i = 0; i < blocks; i++) all[n++] = e[i][j];
        int sz = v * 4 + 17, bestP = Integer.MAX_VALUE;
        boolean[][] best = null;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] m = new boolean[sz][sz], f = new boolean[sz][sz];
            int[][] q = {{0, 0}, {0, sz - 7}, {sz - 7, 0}};
            for (int[] o : q) for (int r = -1; r <= 7; r++) for (int c = -1; c <= 7; c++)
                set(m, f, o[0] + r, o[1] + c, r >= 0 && r <= 6 && (c == 0 || c == 6) || c >= 0 && c <= 6 && (r == 0 || r == 6) || r >= 2 && r <= 4 && c >= 2 && c <= 4);
            for (int r = -2; r <= 2; r++) for (int c = -2; c <= 2; c++) set(m, f, pos + r, pos + c, Math.max(Math.abs(r), Math.abs(c)) != 1);
            for (int i = 8; i < sz - 8; i++) { if (!f[6][i]) set(m, f, 6, i, i % 2 == 0); if (!f[i][6]) set(m, f, i, 6, i % 2 == 0); }
            int rem = mask;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
            int bits = ((mask << 10) | rem) ^ 0x5412;
            for (int i = 0; i < 15; i++) {
                boolean on = ((bits >> i) & 1) == 1;
                if (i < 6) set(m, f, i, 8, on); else if (i < 8) set(m, f, i + 1, 8, on); else set(m, f, sz - 15 + i, 8, on);
                if (i < 8) set(m, f, 8, sz - 1 - i, on); else if (i < 9) set(m, f, 8, 7, on); else set(m, f, 8, 14 - i, on);
            }
            set(m, f, sz - 8, 8, true);
            int k = 0, dir = -1, row = sz - 1;
            for (int col = sz - 1; col > 0; col -= 2) {
                if (col == 6) col--;
                for (; row >= 0 && row < sz; row += dir) for (int w = 0; w < 2; w++) {
                    int c = col - w;
                    if (f[row][c]) continue;
                    boolean on = k < all.length * 8 && ((all[k >> 3] >> (7 - (k & 7))) & 1) == 1;
                    k++;
                    m[row][c] = on ^ inv(mask, row, c);
                }
                dir = -dir;
                row += dir;
            }
            int pen = 0, dark = 0;
            for (int r = 0; r < sz; r++) {
                int h = 0, w = 0;
                for (int c = 0; c < sz; c++) {
                    if (m[r][c]) dark++;
                    h = c > 0 && m[r][c] == m[r][c - 1] ? h + 1 : 1;
                    if (h == 5) pen += 3; else if (h > 5) pen++;
                    w = c > 0 && m[c][r] == m[c - 1][r] ? w + 1 : 1;
                    if (w == 5) pen += 3; else if (w > 5) pen++;
                }
            }
            for (int r = 0; r < sz - 1; r++) for (int c = 0; c < sz - 1; c++) if (m[r][c] == m[r + 1][c] && m[r][c] == m[r][c + 1] && m[r][c] == m[r + 1][c + 1]) pen += 3;
            pen += Math.abs(dark * 20 / (sz * sz) - 10) * 10;
            if (pen < bestP) { bestP = pen; best = m; }
        }
        return best;
    }

    private static void set(boolean[][] m, boolean[][] f, int r, int c, boolean on) {
        if (r >= 0 && c >= 0 && r < m.length && c < m.length) { m[r][c] = on; f[r][c] = true; }
    }
}
