package com.shivarghya.worldnewspaper;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * Runs in the background, with Android's permission: the daily fetch and the phone <-> PC sync.
 * Before the automatic daily fetch it first syncs: if the PC already collected today's news, the phone just takes
 * it (so both show exactly the same stories). A manual refresh always collects, then shares the result.
 */
public final class FetchJob extends JobService {

    @Override
    public boolean onStartJob(JobParameters params) {
        if (Fetcher.running) return false;
        Prefs pr = new Prefs(this);
        boolean manual = params.getExtras() != null && params.getExtras().getBoolean("manual", false);
        if (params.getJobId() == Schedule.JOB_SYNC) {
            // the scheduled background sync (4, 7 or 12 times a day): only sync, never collect
            if (!Sync.configured(pr)) return false;
            new Thread(() -> {
                Sync.run(getApplicationContext());
                jobFinished(params, false);
            }, "sync").start();
            return true;
        }
        boolean backup = params.getJobId() == Schedule.JOB_BACKUP;
        // the 4-hourly check: collect if today's news is missing, or (up to 3 times between 9 am and 10 pm, at least
        // 3 hours apart) refresh, so stories that develop through the day get their new facts
        boolean refresh = backup && !Fetcher.dueToday(pr) && daytimeRefresh(pr);
        if (backup && !Fetcher.dueToday(pr) && !refresh) return false;
        new Thread(() -> {
            if (!manual) Sync.run(getApplicationContext());           // maybe the PC already collected today
            boolean collect = manual || refresh || (backup ? Fetcher.dueToday(pr) : !Db.today().equals(pr.lastDay()));
            if (refresh) pr.addRefresh();
            if (collect) {
                Fetcher.run(getApplicationContext());
                Sync.run(getApplicationContext());                    // share the new stories with the PC
            }
            jobFinished(params, false);
        }, "fetch").start();
        return true;
    }

    private static boolean daytimeRefresh(Prefs pr) {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return Db.today().equals(pr.lastDay()) && h >= 9 && h < 22 && pr.refreshesToday() < 3
                && System.currentTimeMillis() - pr.lastTime() > 3 * 3600_000L;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (params.getJobId() == Schedule.JOB_SYNC) return false;     // the next one comes on schedule
        Fetcher.cancel = true;
        // try again later only if today's news is still missing
        return Fetcher.dueToday(new Prefs(this));
    }
}
