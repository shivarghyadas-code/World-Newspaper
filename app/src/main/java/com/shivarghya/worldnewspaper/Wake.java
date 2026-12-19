package com.shivarghya.worldnewspaper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Daily alarm, phone restart and app update all come here. */
public final class Wake extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Schedule.ACTION_ALARM.equals(a)) {
            Schedule.alarm(c);                       // tomorrow's alarm
            if (!Db.today().equals(new Prefs(c).lastDay())) Schedule.now(c, false);
        } else {
            Schedule.all(c);
            if (Fetcher.dueToday(new Prefs(c))) Schedule.now(c, false);
        }
    }
}
