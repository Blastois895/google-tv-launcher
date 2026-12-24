package com.nathans.home;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** Current conditions for a US ZIP code from open-meteo.com (free, no account). */
final class Weather {
    final String place;
    final String summary;
    final int now, high, low;
    final Sky sky;
    final float strength;

    private Weather(String place, String summary, int now, int high, int low,
            Sky sky, float strength) {
        this.place = place;
        this.summary = summary;
        this.now = now;
        this.high = high;
        this.low = low;
        this.sky = sky;
        this.strength = strength;
    }

    /** Returns null when the ZIP code is unknown. */
    static Weather load(String zip) throws IOException, JSONException {
        JSONObject geo = new JSONObject(Net.text(
                "https://geocoding-api.open-meteo.com/v1/search?count=10&countryCode=US&name=" + zip));
        JSONArray results = geo.optJSONArray("results");
        JSONObject match = null;
        for (int i = 0; results != null && match == null && i < results.length(); i++) {
            JSONArray codes = results.getJSONObject(i).optJSONArray("postcodes");
            for (int j = 0; codes != null && j < codes.length(); j++) {
                if (zip.equals(codes.getString(j))) match = results.getJSONObject(i);
            }
        }
        if (match == null) return null;

        JSONObject forecast = new JSONObject(Net.text(
                "https://api.open-meteo.com/v1/forecast?latitude=" + match.getDouble("latitude")
                        + "&longitude=" + match.getDouble("longitude")
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min"
                        + "&temperature_unit=fahrenheit&timezone=auto&forecast_days=1"));
        JSONObject current = forecast.getJSONObject("current");
        JSONObject daily = forecast.getJSONObject("daily");
        int code = current.getInt("weather_code");
        boolean day = current.getInt("is_day") == 1;
        return new Weather(match.getString("name"), describe(code),
                round(current.getDouble("temperature_2m")),
                round(daily.getJSONArray("temperature_2m_max").getDouble(0)),
                round(daily.getJSONArray("temperature_2m_min").getDouble(0)),
                Sky.of(code, day), Sky.strength(code));
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }

    /** WMO weather codes in words. */
    private static String describe(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code <= 48) return "Fog";
        if (code <= 57) return "Drizzle";
        if (code <= 67) return "Rain";
        if (code <= 77) return "Snow";
        if (code <= 82) return "Showers";
        if (code <= 86) return "Snow showers";
        return "Thunderstorms";
    }
}
