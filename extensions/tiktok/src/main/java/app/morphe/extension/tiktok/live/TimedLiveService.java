/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.download.LiveRecorder;
import app.morphe.extension.tiktok.download.LiveRecordingSaver;
import app.morphe.extension.tiktok.settings.L10n;

import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.UUID;

/** Bounded stream captures selected while viewing a room. Only the main thread changes slots. */
public final class TimedLiveService extends Service {
    /** The notification channel, and the preferences file the saved windows are kept in. */
    public static final String CHANNEL = "hushfeed_timed_live";
    private static final int NOTICE = 3702;
    private static final Window[] slots = new Window[2];
    private static final Window[] pending = new Window[slots.length];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::check;
    private boolean destroyed;
    private String displayed;

    static final class Window {
        final String account, host;
        final String stop = "stop." + UUID.randomUUID();
        final LiveRecorder.Target target;
        final long start, elapsedStart, duration;
        LiveRecorder recorder;
        TimedLiveService owner;
        boolean stopping;
        boolean publishedPart;
        int slot;

        Window(String account, String host, LiveRecorder.Target target, int delay, int minutes) {
            this.account = account;
            this.host = host;
            this.target = target;
            if (delay < 0 || delay > 30 || minutes < 1 || minutes > 60)
                throw new IllegalArgumentException("Invalid recording window");
            start = System.currentTimeMillis() + delay * 60000L;
            elapsedStart = SystemClock.elapsedRealtime() + delay * 60000L;
            duration = minutes * 60000L;
        }

        boolean matches(String viewer, String owner, String room) {
            return account != null && !account.isEmpty() && !"0".equals(account) && account.equals(viewer)
                    && host != null && !host.isEmpty() && !"0".equals(host) && host.equals(owner)
                    && target.room != null && !target.room.isEmpty() && !"0".equals(target.room)
                    && target.room.equals(room);
        }

        boolean ready(long now, long elapsed) {
            return now >= start && elapsed >= elapsedStart;
        }

        long remaining(long now, long elapsed) {
            return Math.max(0, duration - Math.max(now - start, elapsed - elapsedStart));
        }
    }

    static boolean active(Window job) {
        return job != null && slots[job.slot] == job;
    }

    static boolean notifications(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || (Build.VERSION.SDK_INT >= 24 && !manager.areNotificationsEnabled())) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        return true;
    }

    interface Admission {
        void accept(boolean scheduled);
    }

    static boolean schedule(Context context, Window job, Admission result) {
        if (!LiveRecordChip.enabled() || !job.matches(SignedInUser.id(), job.host, job.target.room)
                || job.target.transport == LiveRecorder.Transport.SCREEN || !notifications(context)) return false;
        int free = -1;
        for (int i = 0; i < slots.length; i++) {
            Window other = slots[i] == null ? pending[i] : slots[i];
            if (other == null) {
                if (free < 0) free = i;
            } else if (other.target.room.equals(job.target.room)) return false;
        }
        if (free < 0) return false;
        job.slot = free;
        pending[free] = job;
        Context app = context.getApplicationContext();
        // Don't start a service or report a scheduled window until the interruption marker is durable.
        if (Utils.runOnBackgroundThread(() -> {
            boolean saved;
            try {
                saved = entry(app, job, Status.INTERRUPTED).commit();
            } catch (RuntimeException unavailable) {
                saved = false;
            }
            boolean ready = saved;
            Utils.runOnMainThread(() -> {
                pending[job.slot] = null;
                result.accept(ready && launch(app, job));
            });
        })) return true;
        pending[free] = null;
        return false;
    }

    private static boolean launch(Context context, Window job) {
        slots[job.slot] = job;
        if (LiveRecordChip.enabled() && job.account.equals(SignedInUser.id()) && notifications(context)) {
            Intent intent = new Intent(context, TimedLiveService.class);
            try {
                if ((Build.VERSION.SDK_INT >= 26 ? context.startForegroundService(intent)
                        : context.startService(intent)) != null) return true;
            } catch (RuntimeException denied) {
                // Foreground startup may be denied if the activity left the screen.
            }
        }
        finish(context, job, Status.FAILED);
        return false;
    }

    private enum Status {
        INTERRUPTED, FAILED, CANCELED, SCHEDULED, SAVING, RECORDING, MISSED, SAVED, PARTIAL, EMPTY;

        String label(Context context) {
            switch (this) {
                case INTERRUPTED: return L10n.t(context, "Interrupted");
                case FAILED: return L10n.t(context, "Start failed");
                case CANCELED: return L10n.t(context, "Canceled");
                case SCHEDULED: return L10n.t(context, "Scheduled");
                case SAVING: return L10n.t(context, "Saving");
                case RECORDING: return L10n.t(context, "Recording");
                case MISSED: return L10n.t(context, "Missed");
                case SAVED: return L10n.t(context, "Saved");
                case PARTIAL: return L10n.t(context, "Saved part of the LIVE");
                case EMPTY: return L10n.t(context, "Nothing saved");
                default: throw new AssertionError(this);
            }
        }
    }

    private static SharedPreferences log(Context context) {
        return context.getSharedPreferences(CHANNEL, MODE_PRIVATE);
    }

    private static SharedPreferences.Editor entry(Context context, Window job, Status state) {
        return log(context).edit().putLong("start" + job.slot, job.start)
                .putString("result" + job.slot, state.name());
    }

    static String history(Context context) {
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        StringBuilder lines = new StringBuilder();
        SharedPreferences prefs = log(context);
        for (int i = 0; i < slots.length; i++) {
            long start = prefs.getLong("start" + i, 0);
            if (start == 0) continue;
            Window current = slots[i];
            Status state = current == null ? Status.valueOf(prefs.getString("result" + i, Status.INTERRUPTED.name()))
                    : current.recorder == null ? Status.SCHEDULED : current.stopping ? Status.SAVING : Status.RECORDING;
            lines.append('\n').append(i + 1).append(". ");
            if (current != null) lines.append('@').append(current.target.creator).append("  ");
            lines.append(format.format(new Date(start)))
                    .append("  ").append(state.label(context));
        }
        return lines.toString();
    }

    private static void finish(Context context, Window job, Status state) {
        if (!active(job)) return;
        slots[job.slot] = null;
        entry(context, job, job.publishedPart && state != Status.SAVED ? Status.PARTIAL : state).apply();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (destroyed) return START_NOT_STICKY;
        if (intent != null && intent.getAction() == null) {
            for (Window job : slots) {
                if (job != null && job.owner == null) job.owner = this;
            }
        } else if (intent != null) {
            for (Window job : slots) {
                if (job != null && job.owner == this && job.stop.equals(intent.getAction())) stop(job, Status.CANCELED);
            }
        }
        check();
        return START_NOT_STICKY;
    }

    private void stop(Window job, Status reason) {
        if (job.recorder == null) {
            finish(this, job, reason);
        } else if (!job.stopping) {
            job.stopping = true;
            job.recorder.stop(LiveRecorder.End.STOPPED);
        }
    }

    private void check() {
        handler.removeCallbacks(tick);
        if (destroyed) return;
        if (slots[0] == null && slots[1] == null) {
            end();
            return;
        }
        try {
            if (!notifications(this)) {
                end();
                return;
            }
            foreground();
        } catch (RuntimeException denied) {
            end();
            return;
        }
        long now = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        String viewer = SignedInUser.id();
        for (Window job : slots) {
            if (job == null || job.owner != this || job.stopping) continue;
            if (!LiveRecordChip.enabled() || !job.account.equals(viewer) || job.remaining(now, elapsed) == 0) {
                stop(job, Status.MISSED);
            } else if (job.recorder == null && job.ready(now, elapsed)) {
                try {
                    job.recorder = LiveRecordingSaver.timedStream(this, job.target,
                            result -> handler.post(() -> completed(job, result)));
                    long wall = System.currentTimeMillis();
                    job.recorder.startUntil(wall + job.remaining(wall, SystemClock.elapsedRealtime()));
                } catch (IOException | RuntimeException unavailable) {
                    finish(this, job, Status.FAILED);
                }
            }
        }
        if (slots[0] == null && slots[1] == null) end();
        else handler.postDelayed(tick, 1000);
    }

    private void completed(Window job, LiveRecorder.Result result) {
        if (!active(job) || destroyed) return;
        if (result.end == LiveRecorder.End.SIZE_LIMIT && result.outcome == LiveRecorder.Outcome.SAVED_PARTIAL
                && !job.stopping && job.remaining(System.currentTimeMillis(), SystemClock.elapsedRealtime()) > 0) {
            job.publishedPart = true;
            entry(this, job, Status.PARTIAL).apply();
            job.recorder = null;
        } else {
            finish(this, job, result.outcome == LiveRecorder.Outcome.SAVED ? Status.SAVED
                    : result.outcome == LiveRecorder.Outcome.SAVED_PARTIAL ? Status.PARTIAL : Status.EMPTY);
        }
        check();
    }

    private void foreground() {
        String key = "";
        for (Window job : slots) if (job != null) key += job.stop + (job.recorder != null) + job.stopping;
        if (key.equals(displayed)) return;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                    CHANNEL, L10n.t(this, "Timed LIVE recording"), NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        for (Window job : slots) {
            if (job == null || job.stopping) continue;
            Intent intent = new Intent(this, TimedLiveService.class).setAction(job.stop);
            PendingIntent stop = PendingIntent.getService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(Icon.createWithResource(this, getApplicationInfo().icon),
                    L10n.t(this, "Stop") + " " + (job.slot + 1), stop).build());
        }
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        String text = history(this).trim();
        Notification notice = builder.setSmallIcon(getApplicationInfo().icon)
                .setContentTitle(L10n.t(this, "Timed LIVE recording")).setContentText(text)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setOngoing(true).setOnlyAlertOnce(true).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(NOTICE, notice);
        displayed = key;
    }

    private void interruptOwned() {
        destroyed = true;
        handler.removeCallbacks(tick);
        for (Window job : slots) {
            if (job == null || job.owner != this) continue;
            if (job.recorder != null) job.recorder.stop(LiveRecorder.End.APP_EXIT);
            finish(this, job, Status.INTERRUPTED);
        }
    }

    private void end() {
        interruptOwned();
        stopSelf();
    }

    @Override public void onTimeout(int startId, int type) { end(); }
    @Override public void onDestroy() {
        interruptOwned();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
