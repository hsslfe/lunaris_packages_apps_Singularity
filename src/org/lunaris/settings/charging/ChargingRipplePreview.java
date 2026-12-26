/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lunaris.settings.charging;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.view.SurfaceControlViewHost;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/** Attach only while the charging stage is visible. Drop late replies after a style change. */
final class ChargingRipplePreview extends SurfaceView
        implements SurfaceHolder.Callback, ServiceConnection {
    private final int mLevel;
    private boolean mBound;
    private int mGeneration;

    ChargingRipplePreview(Context context, int level) {
        super(context);
        mLevel = level;
        // Keep the translucent remote effect above the phone wallpaper.
        setZOrderOnTop(true);
        setCornerRadius(26f * context.getResources().getDisplayMetrics().density);
        getHolder().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        getHolder().addCallback(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        Intent intent = new Intent().setClassName("com.android.systemui",
                "com.android.systemui.charging.ChargingPreviewService");
        try {
            mBound = getContext().bindService(intent, this, Context.BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            android.util.Log.w("ChargingPreview", "SystemUI preview unavailable", e);
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!mBound || getDisplay() == null || getHostToken() == null) return;
        final int generation = ++mGeneration;
        Message request = Message.obtain();
        request.arg1 = getDisplay().getDisplayId();
        request.arg2 = mLevel;
        request.getData().putBinder("host", getHostToken());
        request.replyTo = new Messenger(new Handler(getContext().getMainLooper(), reply -> {
            SurfaceControlViewHost.SurfacePackage surface = reply.getData().getParcelable(
                    "surface", SurfaceControlViewHost.SurfacePackage.class);
            if (surface != null) {
                if (mBound && generation == mGeneration && getHolder().getSurface().isValid()) {
                    setChildSurfacePackage(surface);
                } else {
                    surface.release();
                }
            }
            return true;
        }));
        try {
            new Messenger(binder).send(request);
        } catch (RemoteException e) {
            android.util.Log.w("ChargingPreview", "SystemUI disconnected", e);
        }
    }

    @Override public void onServiceDisconnected(ComponentName name) { mGeneration++; }
    @Override public void surfaceChanged(SurfaceHolder h, int format, int w, int height) {}

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        mGeneration++;
        if (mBound) getContext().unbindService(this);
        mBound = false;
    }
}
