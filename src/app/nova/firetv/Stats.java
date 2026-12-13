package app.nova.firetv;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

/** Statistiques du Fire TV, lues dans /proc et /sys (aucune permission spéciale). */
final class Stats {
    String temp = "—", cpu = "—", ram = "—", storage = "—", wifi = "—", uptime = "—";
    int tempC = -1;

    private long prevIdle = -1, prevTotal = -1;
    private File thermal;

    /** Repart de zéro (sinon la 1re mesure serait une moyenne sur tout le temps passé ailleurs). */
    void resetCpu() { prevTotal = -1; prevIdle = -1; }

    void refresh(Context c) {
        readTemp();
        readCpu();
        readRam();
        readStorage();
        readWifi(c);
        readUptime();
    }

    private void readTemp() {
        try {
            if (thermal == null) thermal = findThermal();
            if (thermal == null) return;
            long v = Long.parseLong(firstLine(thermal).trim());
            if (v > 1000) v /= 1000; // millidegrés
            tempC = (int) v;
            temp = tempC + " °C";
        } catch (Exception ignored) { }
    }

    /** Capteur du processeur (mtktscpu sur MediaTek), sinon la première zone. */
    private static File findThermal() {
        File[] zones = new File("/sys/class/thermal").listFiles();
        if (zones == null) return null;
        File first = null;
        for (File z : zones) {
            File t = new File(z, "temp");
            if (!z.getName().startsWith("thermal_zone") || !t.canRead()) continue;
            if (first == null) first = t;
            try {
                if (firstLine(new File(z, "type")).contains("cpu")) return t;
            } catch (Exception ignored) { }
        }
        return first;
    }

    private void readCpu() {
        try {
            String[] f = firstLine(new File("/proc/stat")).trim().split("\\s+");
            long total = 0;
            for (int i = 1; i < f.length; i++) total += Long.parseLong(f[i]);
            long idle = Long.parseLong(f[4]) + Long.parseLong(f[5]);
            String pct = "—";
            if (prevTotal > 0 && total > prevTotal) {
                long dt = total - prevTotal, di = idle - prevIdle;
                pct = Math.max(0, Math.min(100, Math.round(100.0 * (dt - di) / dt))) + " %";
            }
            prevTotal = total;
            prevIdle = idle;
            String freq = "";
            try {
                long khz = Long.parseLong(firstLine(new File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")).trim());
                freq = String.format(Locale.FRANCE, " · %.1f GHz", khz / 1_000_000.0);
            } catch (Exception ignored) { }
            cpu = "CPU " + pct + freq;
        } catch (Exception ignored) { }
    }

    private void readRam() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String l;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("MemAvailable:")) {
                    long kb = Long.parseLong(l.replaceAll("[^0-9]", ""));
                    ram = (kb / 1024) + " Mo libres";
                    return;
                }
            }
        } catch (Exception ignored) { }
    }

    private void readStorage() {
        try {
            StatFs s = new StatFs(Environment.getDataDirectory().getPath());
            storage = String.format(Locale.FRANCE, "%.1f Go libres", s.getAvailableBytes() / 1e9);
        } catch (Exception ignored) { }
    }

    private void readWifi(Context c) {
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo wi = wm == null ? null : wm.getConnectionInfo();
            if (wi == null || wi.getNetworkId() == -1) { wifi = "Wi-Fi déconnecté"; return; }
            int rssi = wi.getRssi();
            String q = rssi <= -127 ? "" : rssi >= -55 ? "excellent" : rssi >= -67 ? "bon" : rssi >= -78 ? "moyen" : "faible";
            int mbps = wi.getLinkSpeed();
            wifi = "Wi-Fi " + q + (mbps > 0 ? (q.isEmpty() ? "" : " · ") + mbps + " Mb/s" : "");
        } catch (Exception ignored) { }
    }

    private void readUptime() {
        long m = SystemClock.elapsedRealtime() / 60000;
        long d = m / 1440, h = (m / 60) % 24, mm = m % 60;
        uptime = "Allumé " + (d > 0 ? d + " j " + h + " h" : h > 0 ? h + " h " + String.format(Locale.FRANCE, "%02d", mm) : mm + " min");
    }

    private static String firstLine(File f) throws Exception {
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String l = r.readLine();
            return l == null ? "" : l;
        }
    }
}
