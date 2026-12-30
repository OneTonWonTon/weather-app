package io.github.onetonwonton.weatherwidget;

/** The same rule as static/outlook.js: that day and the two after it dry, and not freezing. */
final class CarWash {
    /**
     * The first good day in the next 10 (0 = today), or -1 if there is none.
     * chance: daily % of precipitation; high: daily °F. NaN means unknown.
     */
    static int bestDay(double[] chance, double[] high) {
        for (int i = 0; i < Math.min(10, chance.length); i++) {
            if (high[i] <= 32) continue;
            int run = 0;
            while (i + run < chance.length && chance[i + run] < 40) run++; // NaN ends the run
            if (run >= 3) return i;
        }
        return -1;
    }
}
