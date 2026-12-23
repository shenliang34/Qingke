package cn.qingke.widget;

import android.app.job.*;
import android.content.*;

public final class WeatherJob extends JobService {
    private static final int ID = 806;
    static void request(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(ID) == null) {
            scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(context, WeatherJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }
    static void cancel(Context context) { context.getSystemService(JobScheduler.class).cancel(ID); }
    @Override public boolean onStartJob(JobParameters params) {
        if (!Weather.prefs(this).contains("coords")) return false;
        Weather.refresh(this, ok -> jobFinished(params, !ok));
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { return true; }
}
