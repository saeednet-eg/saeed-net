package com.saeed.monabbeh;

import com.saeed.monabbeh.data.FireRow;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Sleep numbers the app can honestly produce: when the alarms actually rang.
 * No claim about sleep stages or quality, because the phone cannot measure them.
 */
public class SleepStats {

    public int daysWithData;
    public int totalRings;
    public int lateRings;
    public int avgWakeMin = -1;    // minutes after midnight, circular mean
    public int spreadMin = -1;     // standard deviation of the wake time
    public int[] last7 = new int[7];   // wake minute per day, -1 = no ring
    public String[] last7Labels = new String[7];

    public static SleepStats compute(List<FireRow> fires, long now) {
        SleepStats s = new SleepStats();
        for (int i = 0; i < 7; i++) s.last7[i] = -1;
        if (fires == null || fires.isEmpty()) return s;

        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);

        for (int i = 0; i < 7; i++) {
            Calendar d = (Calendar) day.clone();
            d.add(Calendar.DAY_OF_YEAR, -(6 - i));
            s.last7Labels[i] = String.format(java.util.Locale.US, "%02d/%02d",
                    d.get(Calendar.DAY_OF_MONTH), d.get(Calendar.MONTH) + 1);
        }

        List<Integer> wakes = new ArrayList<Integer>();
        for (int back = 0; back < 14; back++) {
            Calendar from = (Calendar) day.clone();
            from.add(Calendar.DAY_OF_YEAR, -back);
            Calendar to = (Calendar) from.clone();
            to.add(Calendar.DAY_OF_YEAR, 1);
            int earliest = -1;
            for (FireRow f : fires) {
                if (f.at < from.getTimeInMillis() || f.at >= to.getTimeInMillis()) continue;
                Calendar at = Calendar.getInstance();
                at.setTimeInMillis(f.at);
                int min = at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE);
                if (earliest < 0 || min < earliest) earliest = min;
            }
            if (earliest >= 0) {
                wakes.add(earliest);
                if (back < 7) s.last7[6 - back] = earliest;
            }
        }
        s.totalRings = fires.size();
        s.daysWithData = wakes.size();
        if (wakes.isEmpty()) return s;

        double sin = 0, cos = 0;
        for (int m : wakes) {
            double a = m / 1440.0 * 2 * Math.PI;
            sin += Math.sin(a);
            cos += Math.cos(a);
        }
        double mean = Math.atan2(sin / wakes.size(), cos / wakes.size());
        if (mean < 0) mean += 2 * Math.PI;
        s.avgWakeMin = (int) Math.round(mean / (2 * Math.PI) * 1440) % 1440;

        double sum = 0;
        for (int m : wakes) {
            double d = Math.abs(m - s.avgWakeMin);
            if (d > 720) d = 1440 - d;
            sum += d * d;
        }
        s.spreadMin = (int) Math.round(Math.sqrt(sum / wakes.size()));
        return s;
    }

    /** How many rings came late, given the alarms they belong to. */
    public static int countLate(List<FireRow> fires, List<Alarm> alarms, long now) {
        int late = 0;
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        long floor = day.getTimeInMillis() - 14L * 24 * 3600 * 1000;
        for (FireRow f : fires) {
            if (f.at < floor) continue;
            for (Alarm a : alarms) {
                if (a.id != f.alarmId) continue;
                Calendar at = Calendar.getInstance();
                at.setTimeInMillis(f.at);
                int ringMin = at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE);
                int setMin = a.hour * 60 + a.minute;
                int diff = ringMin - setMin;
                if (diff < -720) diff += 1440;
                if (diff > 15) late++;
                break;
            }
        }
        return late;
    }
}
