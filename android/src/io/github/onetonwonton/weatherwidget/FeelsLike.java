package io.github.onetonwonton.weatherwidget;

/** US National Weather Service formulas, the same as in static/app.js. */
final class FeelsLike {
    /** Temperature in °F, wind in mph, relative humidity in percent. */
    static double of(double temp, double wind, double humidity) {
        if (temp <= 50 && wind >= 3) {
            double w = Math.pow(wind, 0.16);
            return 35.74 + 0.6215 * temp - 35.75 * w + 0.4275 * temp * w;
        }
        if (temp < 80) return temp;
        double t = temp, r = humidity;
        double index = -42.379 + 2.04901523 * t + 10.14333127 * r - 0.22475541 * t * r - 0.00683783 * t * t
                - 0.05481717 * r * r + 0.00122874 * t * t * r + 0.00085282 * t * r * r
                - 0.00000199 * t * t * r * r;
        if (r < 13 && t <= 112) index -= ((13 - r) / 4) * Math.sqrt((17 - Math.abs(t - 95)) / 17);
        if (r > 85 && t <= 87) index += ((r - 85) / 10) * ((87 - t) / 5);
        return index;
    }
}
