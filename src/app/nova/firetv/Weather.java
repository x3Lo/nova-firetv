package app.nova.firetv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * Météo via Open-Meteo (gratuit, sans compte ni clé). Seules les coordonnées de la ville
 * choisie sont envoyées. Appels bloquants : à lancer hors du fil d'affichage.
 */
final class Weather {
    private Weather() { }

    static final class Place {
        final String name;
        final double lat, lon;

        Place(String name, double lat, double lon) { this.name = name; this.lat = lat; this.lon = lon; }
    }

    static final class Now {
        final int temp, code;
        final boolean day;

        Now(int temp, int code, boolean day) { this.temp = temp; this.code = code; this.day = day; }
    }

    /** Cherche une ville (premier résultat, en France en priorité). Null si introuvable. */
    static Place find(String city) throws Exception {
        String q = URLEncoder.encode(city.trim(), "UTF-8");
        JSONObject o = get("geocoding-api.open-meteo.com/v1/search?count=10&language=fr&name=" + q);
        JSONArray r = o.optJSONArray("results");
        if (r == null || r.length() == 0) return null;
        JSONObject best = r.getJSONObject(0);
        for (int i = 0; i < r.length(); i++) {
            if ("FR".equals(r.getJSONObject(i).optString("country_code"))) { best = r.getJSONObject(i); break; }
        }
        return new Place(best.getString("name"), best.getDouble("latitude"), best.getDouble("longitude"));
    }

    /**
     * Position approximative d'après la connexion internet (le Fire TV n'a pas de GPS) :
     * service gratuit ip-api.com, en HTTP simple (sa version gratuite n'a pas de HTTPS).
     */
    static Place locate() throws Exception {
        JSONObject o = new JSONObject(read("http://ip-api.com/json/?fields=status,city,lat,lon&lang=fr"));
        if (!"success".equals(o.optString("status"))) return null;
        return new Place(o.getString("city"), o.getDouble("lat"), o.getDouble("lon"));
    }

    static Now current(double lat, double lon) throws Exception {
        JSONObject o = get(String.format(Locale.US,
                "api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day&timezone=auto",
                lat, lon));
        JSONObject c = o.getJSONObject("current");
        return new Now((int) Math.round(c.getDouble("temperature_2m")), c.getInt("weather_code"), c.optInt("is_day", 1) == 1);
    }

    /** Code météo WMO -> texte court. */
    static String label(int code, boolean day) {
        if (code == 0) return day ? "Ensoleillé" : "Ciel dégagé";
        if (code <= 2) return "Éclaircies";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 51 && code <= 57) return "Bruine";
        if (code >= 61 && code <= 67) return "Pluie";
        if (code >= 71 && code <= 77) return "Neige";
        if (code >= 80 && code <= 82) return "Averses";
        if (code == 85 || code == 86) return "Averses de neige";
        if (code >= 95) return "Orage";
        return "";
    }

    /** Code météo WMO -> pictogramme. */
    static int icon(int code, boolean day) {
        if (code == 0) return day ? R.drawable.ic_w_sun : R.drawable.ic_w_moon;
        if (code <= 2) return day ? R.drawable.ic_w_partly : R.drawable.ic_w_cloud;
        if (code == 3) return R.drawable.ic_w_cloud;
        if (code == 45 || code == 48) return R.drawable.ic_w_fog;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.drawable.ic_w_snow;
        if (code >= 95) return R.drawable.ic_w_storm;
        return R.drawable.ic_w_rain;
    }

    /**
     * HTTPS d'abord. Fire OS 5 (Android 5.1) ne connaît pas toutes les autorités de certificat
     * récentes : si la connexion sécurisée échoue, on retente en HTTP simple (simple météo,
     * rien de personnel n'est envoyé à part les coordonnées de la ville).
     */
    private static JSONObject get(String hostAndPath) throws Exception {
        try {
            return new JSONObject(read("https://" + hostAndPath));
        } catch (javax.net.ssl.SSLException e) {
            return new JSONObject(read("http://" + hostAndPath));
        }
    }

    private static String read(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Nova-FireTV");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
