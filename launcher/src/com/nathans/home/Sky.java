package com.nathans.home;

/** Weather scenes drawn behind the home screen, as AGSL shaders. */
enum Sky {
    NONE("None", null, 4),
    RAIN("Rain", Shaders.RAIN, 2),
    STORM("Thunderstorm", Shaders.RAIN, 2),
    SNOW("Snow", Shaders.SNOW, 3),
    FOG("Fog", Shaders.FOG, 6),
    CLOUDS("Clouds", Shaders.FOG, 6),
    SUN("Sun rays", Shaders.SUN, 4),
    STARS("Starry night", Shaders.STARS, 3);

    final String label;
    final String shader;
    /** Drawn at 1/divisor of screen size; soft scenes need far fewer pixels. */
    final int divisor;

    Sky(String label, String shader, int divisor) {
        this.label = label;
        this.shader = shader;
        this.divisor = divisor;
    }

    /** Scene for a WMO weather code. */
    static Sky of(int code, boolean day) {
        if (code <= 2) return day ? SUN : STARS;
        if (code == 3) return CLOUDS;
        if (code <= 48) return FOG;
        if (code <= 67) return RAIN;
        if (code <= 77) return SNOW;
        if (code <= 82) return RAIN;
        if (code <= 86) return SNOW;
        return STORM;
    }

    /** How strong the scene should be, 0 to 1, for a WMO weather code. */
    static float strength(int code) {
        switch (code) {
            case 2: return 0.6f;              // partly cloudy
            case 51: case 56: case 61: case 71: case 80: case 85: return 0.45f; // light
            case 53: case 63: case 66: case 73: case 81: return 0.7f;
            default: return 1f;
        }
    }
}
