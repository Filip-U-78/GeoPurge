package net.wlodek.geopurge;

/**
 * Szacuje kierunek do beacona na podstawie tego, jak zmienia się siła
 * sygnału przy obracaniu się użytkownika.
 *
 * BLE nie podaje kierunku, ale ciało człowieka tłumi sygnał o kilka–kilkanaście
 * dB. Gdy trzymasz telefon przed sobą i stoisz przodem do beacona, sygnał jest
 * najsilniejszy; gdy beacon jest za plecami — najsłabszy. Zbieramy więc RSSI
 * w 12 sektorach kompasu (co 30°) i wyznaczamy ważony kierunek maksimum.
 */
public class DirectionEstimator {

    private static final int BINS = 12;
    private static final float BIN_DEG = 360f / BINS;
    private static final long MAX_AGE_MS = 15000;   // stare pomiary wygasają, bo się przemieszczasz
    private static final double ALPHA = 0.3;        // wygładzanie w obrębie sektora
    private static final int MIN_BINS = 5;          // ile sektorów trzeba "obejrzeć"
    private static final double MIN_SPREAD_DB = 3;  // różnica max-min, poniżej której to szum

    private final double[] value = new double[BINS];
    private final long[] time = new long[BINS];
    private final boolean[] has = new boolean[BINS];

    public void add(float heading, int rssi, long now) {
        int b = (int) (normalize(heading) / BIN_DEG) % BINS;
        if (!has[b] || now - time[b] > MAX_AGE_MS) {
            value[b] = rssi;
            has[b] = true;
        } else {
            value[b] += ALPHA * (rssi - value[b]);
        }
        time[b] = now;
    }

    private boolean fresh(int i, long now) {
        return has[i] && now - time[i] <= MAX_AGE_MS;
    }

    /** Liczba sektorów z aktualnymi pomiarami (0..12). */
    public int coverage(long now) {
        int n = 0;
        for (int i = 0; i < BINS; i++) if (fresh(i, now)) n++;
        return n;
    }

    /** Kierunek do beacona w stopniach (0 = północ) albo null, gdy za mało danych. */
    public Float bearing(long now) {
        double max = -999, min = 999;
        int count = 0;
        for (int i = 0; i < BINS; i++) {
            if (!fresh(i, now)) continue;
            count++;
            max = Math.max(max, value[i]);
            min = Math.min(min, value[i]);
        }
        if (count < MIN_BINS || max - min < MIN_SPREAD_DB) return null;

        // Wagi wykładnicze: sektory bliskie maksimum dominują wynik.
        double x = 0, y = 0;
        for (int i = 0; i < BINS; i++) {
            if (!fresh(i, now)) continue;
            double w = Math.pow(10, (value[i] - max) / 5.0);
            double a = Math.toRadians(i * BIN_DEG + BIN_DEG / 2);
            x += w * Math.sin(a);
            y += w * Math.cos(a);
        }
        if (Math.hypot(x, y) < 1e-6) return null;
        return normalize((float) Math.toDegrees(Math.atan2(x, y)));
    }

    public static float normalize(float deg) {
        float d = deg % 360f;
        return d < 0 ? d + 360f : d;
    }
}
