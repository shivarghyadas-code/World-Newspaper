package com.shivarghya.worldnewspaper;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.PersistableBundle;

import java.util.Calendar;

/**
 * When the news is collected:
 *  - an alarm at your chosen time (7:00 AM by default) starts the daily fetch as soon as there is internet;
 *  - a backup check every few hours catches the day if the phone was off or ColorOS stopped the alarm.
 */
final class Schedule {
    private Schedule() {}

    static final int JOB_NOW = 1;
    static final int JOB_BACKUP = 2;
    static final int JOB_SYNC = 3;
    static final String ACTION_ALARM = "com.shivarghya.worldnewspaper.DAILY";

    static void all(Context c) {
        alarm(c);
        backup(c);
        sync(c);
    }

    /** Hours and minutes between background syncs for "n times a day", e.g. 7 -> "3 h 26 min". */
    static String gap(int n) {
        long min = 24 * 60 / n;
        return (min / 60) + " h" + (min % 60 == 0 ? "" : " " + (min % 60) + " min");
    }

    /**
     * Phone <-> PC sync in the background, evenly spread over the day (4, 7 or 12 times), even with the app
     * closed. Android may move each one by a few minutes to save battery; it waits for the internet.
     */
    static void sync(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        Prefs pr = new Prefs(c);
        int n = pr.syncTimes();
        if (n <= 0 || !Sync.configured(pr)) {
            js.cancel(JOB_SYNC);
            return;
        }
        long every = 24 * 3600_000L / n;
        JobInfo cur = js.getPendingJob(JOB_SYNC);
        if (cur != null && cur.getIntervalMillis() == every && cur.isRequireBatteryNotLow()) return;   // already set
        JobInfo job = new JobInfo.Builder(JOB_SYNC, new ComponentName(c, FetchJob.class))
                .setPeriodic(every, Math.min(every / 6, 30 * 60_000L))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true)        // skipped below 15% battery; the next one catches up
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    /** Sets the alarm for the next chosen time. */
    static void alarm(Context c) {
        Prefs pr = new Prefs(c);
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, pr.hour());
        t.set(Calendar.MINUTE, pr.minute());
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 30_000) t.add(Calendar.DAY_OF_YEAR, 1);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), alarmIntent(c));
    }

    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, Wake.class).setAction(ACTION_ALARM);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * Every 4 hours (when online and the battery is not low): fetch if today's news is still missing. On a normal
     * day it finds the news already there and stops at once, without using the internet.
     */
    static void backup(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        JobInfo cur = js.getPendingJob(JOB_BACKUP);
        if (cur != null && cur.isRequireBatteryNotLow()) return;
        JobInfo job = new JobInfo.Builder(JOB_BACKUP, new ComponentName(c, FetchJob.class))
                .setPeriodic(4 * 3600_000L, 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    /** Fetch now (or as soon as the internet is on). */
    static void now(Context c, boolean manual) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("manual", manual);
        JobInfo job = new JobInfo.Builder(JOB_NOW, new ComponentName(c, FetchJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setExtras(extras)
                .build();
        js.schedule(job);
    }

    static boolean waiting(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        return js != null && js.getPendingJob(JOB_NOW) != null;
    }
}
