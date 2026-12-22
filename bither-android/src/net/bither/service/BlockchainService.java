/*
 * Copyright 2014 http://Bither.net
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.bither.service;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.PowerManager;
import android.support.annotation.Nullable;

import net.bither.BitherApplication;
import net.bither.BitherSetting;
import net.bither.NotificationAndroidImpl;
import net.bither.bitherj.AbstractApp;
import net.bither.bitherj.BitherjSettings;
import net.bither.bitherj.core.AddressManager;
import net.bither.bitherj.core.Block;
import net.bither.bitherj.core.BlockChain;
import net.bither.bitherj.core.PeerManager;
import net.bither.bitherj.exception.BlockStoreException;
import net.bither.bitherj.utils.BlockUtil;
import net.bither.bitherj.utils.TransactionsUtil;
import net.bither.bitherj.utils.Utils;
import net.bither.preference.AppSharedPreference;
import net.bither.receiver.AutosyncReceiver;
import net.bither.runnable.DownloadSpvRunnable;
import net.bither.util.BitherTimer;
import net.bither.util.BroadcastUtil;
import net.bither.util.LogUtil;
import net.bither.util.NetworkUtil;
import net.bither.util.UpgradeUtil;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import javax.annotation.Nonnull;

public class BlockchainService {

    public static final String ACTION_STORAGE_STATE_CHANGED = "net.bither.STORAGE_STATE_CHANGED";

    private static BlockchainService instance;

    private static final Logger log = LoggerFactory
            .getLogger(BlockchainService.class);
    private PowerManager.WakeLock wakeLock;
    private BitherTimer mBitherTimer;
    private SPVFinishedReceiver spvFinishedReceiver = null;
    private TickReceiver tickReceiver = null;
    private TxReceiver txReceiver = null;

    private boolean connectivityReceivered = false;
    private boolean isRepeatingAlarmSet = false;

    // Do not hold this lock during SPV downloads or wallet synchronization.
    private final Object peerLifecycle = new Object();
    private volatile int peerGeneration;
    private volatile boolean peerCanNotRun = false;
    private Runnable pendingSendCheck;
    private volatile int completedPeerStarts;
    private volatile Context mContext;

    public static BlockchainService getInstance() {
        if (instance == null) {
            instance = new BlockchainService();
        }
        return instance;
    }

    public void onStart() {
        if (AppSharedPreference.getInstance().getAppMode() == BitherjSettings.AppMode.COLD) {
            return;
        }
        if (mContext != null) {
            boolean shouldSchedule = AppSharedPreference.getInstance().getSyncInterval() !=
                    BitherSetting.SyncInterval.OnlyOpenApp && !AddressManager.getInstance().noAddress();
            if (shouldSchedule != isRepeatingAlarmSet) scheduleSync();
            // Returning to an existing process does not guarantee a new connectivity broadcast.
            ensurePeerConnection();
            return;
        }
        mContext = BitherApplication.mContext;
        final String lockName = mContext.getPackageName() + " blockchain sync";
        final PowerManager pm = (PowerManager) mContext.getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, lockName);
        tickReceiver = new TickReceiver(this);
        txReceiver = new TxReceiver(mContext, tickReceiver);
        receiverConnectivity();
        registerReceiver(tickReceiver, new IntentFilter(Intent.ACTION_TIME_TICK));
        registerReceiver(txReceiver, new IntentFilter(NotificationAndroidImpl.ACTION_ADDRESS_BALANCE));
        BroadcastUtil.sendBroadcastStartPeer();
        startMarkTimerTask();
        scheduleSync();
    }

    public void ensurePeerConnection() {
        ensurePeerConnection(null);
    }

    // Run the send check on the same queue as network and storage changes. The
    // caller needs the actual startup result, which a posted broadcast cannot give.
    public void ensurePeerConnection(@Nullable Runnable onChecked) {
        synchronized (peerLifecycle) {
            if (mContext != null && !peerCanNotRun && !PeerManager.instance().isConnected()) {
                Intent intent = new Intent(BroadcastUtil.ACTION_START_PEER_MANAGER);
                if (onChecked == null) {
                    connectivityReceiver.enqueue(intent, null);
                } else {
                    // Repeated taps share one attempt. Report its result to the latest screen.
                    boolean pending = pendingSendCheck != null;
                    pendingSendCheck = onChecked;
                    if (!pending) {
                        int generation = peerGeneration;
                        connectivityReceiver.enqueue(intent, () -> finishSendCheck(generation));
                    }
                }
                return;
            }
        }
        if (onChecked != null) onChecked.run();
    }

    private void finishSendCheck(int generation) {
        Runnable completion;
        synchronized (peerLifecycle) {
            if (generation != peerGeneration) return;
            completion = pendingSendCheck;
            pendingSendCheck = null;
        }
        if (completion != null) completion.run();
    }

    private void stopPeers() {
        Runnable completion;
        synchronized (peerLifecycle) {
            peerGeneration++;
            completion = pendingSendCheck;
            pendingSendCheck = null;
            PeerManager.instance().stop();
        }
        if (completion != null) completion.run();
    }

    private void receiverConnectivity() {
        final IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        intentFilter.addAction(Intent.ACTION_DEVICE_STORAGE_LOW);
        intentFilter.addAction(Intent.ACTION_DEVICE_STORAGE_OK);
        intentFilter.addAction(BroadcastUtil.ACTION_START_PEER_MANAGER);
        registerReceiver(connectivityReceiver, intentFilter);
        connectivityReceivered = true;
        connectivityReceiver.connectivityChecks.execute(connectivityReceiver::refreshStorageState);
    }

    private void registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.TIRAMISU) {
            mContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            mContext.registerReceiver(receiver, filter);
        }
    }

    private void unregisterReceiver(BroadcastReceiver receiver) {
        mContext.unregisterReceiver(receiver);
    }

    public void scheduleSync() {
        BitherSetting.SyncInterval syncInterval = AppSharedPreference.getInstance().getSyncInterval();
        PendingIntent alarmIntent = PendingIntent.getBroadcast(mContext, 0, new Intent(mContext, AutosyncReceiver.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
        AlarmManager alarmManager = (AlarmManager) mContext.getSystemService(Context.ALARM_SERVICE);
        alarmManager.cancel(alarmIntent);
        if (syncInterval == BitherSetting.SyncInterval.OnlyOpenApp || AddressManager.getInstance().noAddress()) {
            isRepeatingAlarmSet = false;
            return;
        }
        long interval = 60 * 1000;
        final long now = System.currentTimeMillis();
        alarmManager.setRepeating(AlarmManager.RTC_WAKEUP, now + interval, interval, alarmIntent);
        isRepeatingAlarmSet = true;
    }

    public void onStop() {
        if (AppSharedPreference.getInstance().getAppMode() != BitherjSettings.AppMode.COLD && mContext != null) {
            stopPeers();
            PeerManager.instance().onDestroy();
            if (mBitherTimer != null) {
                mBitherTimer.stopTimer();
                mBitherTimer = null;
            }
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
                wakeLock = null;
            }
            if (connectivityReceivered) {
                unregisterReceiver(connectivityReceiver);
                connectivityReceivered = false;
            }
            if (tickReceiver != null) {
                unregisterReceiver(tickReceiver);
            }
            if (txReceiver != null) {
                unregisterReceiver(txReceiver);
            }
            BroadcastUtil.removeMarketState();
            mContext = null;
        }
    }

    public void downloadSpvBlock() {
        new Thread(new DownloadSpvRunnable()).start();
    }

    private final ConnectivityReceiver connectivityReceiver = new ConnectivityReceiver();

    public boolean isStorageLow() {
        return !connectivityReceiver.hasStorage;
    }

    private class ConnectivityReceiver extends BroadcastReceiver {
        // Process broadcasts in order so a stale offline check cannot stop a newer connection.
        private final Executor connectivityChecks = Executors.newSingleThreadExecutor();
        private boolean hasConnectivity;
        private volatile boolean hasStorage = true;

        private void setStorageAvailable(boolean available) {
            if (hasStorage == available) return;
            hasStorage = available;
            // A stopped peer manager won't emit a connection change to refresh the UI.
            Context context = mContext;
            if (context != null) {
                try {
                    Intent changed = new Intent(ACTION_STORAGE_STATE_CHANGED);
                    changed.setPackage(context.getPackageName());
                    context.sendBroadcast(changed);
                } catch (RuntimeException e) {
                    log.warn("Could not notify storage state change", e);
                }
            }
        }

        private void refreshStorageState() {
            Context context = mContext;
            if (context == null) return;
            // STORAGE_OK can be missed while unregistered. Only STORAGE_LOW is sticky.
            boolean available;
            try {
                available = context.registerReceiver(null,
                        new IntentFilter(Intent.ACTION_DEVICE_STORAGE_LOW)) == null;
            } catch (RuntimeException e) {
                log.warn("Could not refresh storage state, keeping the last known value", e);
                return;
            }
            setStorageAvailable(available);
        }

        @Override
        public void onReceive(final Context context, final Intent intent) {
            enqueue(intent, null);
        }

        void enqueue(final Intent intent, @Nullable Runnable onChecked) {
            int generation = peerGeneration;
            int previousStarts = completedPeerStarts;
            connectivityChecks.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        // A send queued behind automatic startup shares its result, including
                        // a failed SPV download. Network and storage events must still run.
                        if (onChecked != null && previousStarts != completedPeerStarts) return;
                        onReceive(intent, generation);
                    } catch (BlockStoreException e) {
                        e.printStackTrace();
                    } finally {
                        if (onChecked != null) onChecked.run();
                    }
                }
            });
        }

        private void onReceive(final Intent intent, int generation) throws BlockStoreException {
            final String action = intent.getAction();
            // Storage broadcasts describe the device even when the queued peer work has expired.
            boolean storageLow = Intent.ACTION_DEVICE_STORAGE_LOW.equals(action);
            boolean storageOk = Intent.ACTION_DEVICE_STORAGE_OK.equals(action);
            boolean startRequested = BroadcastUtil.ACTION_START_PEER_MANAGER.equals(action);
            if (storageLow || storageOk) {
                setStorageAvailable(storageOk);
                log.info(storageOk ? "device storage ok" : "device storage low");
            } else if (startRequested) {
                refreshStorageState();
            }
            if (generation != peerGeneration) return;
            if (ConnectivityManager.CONNECTIVITY_ACTION.equals(action)) {
                hasConnectivity = !intent.getBooleanExtra(
                        ConnectivityManager.EXTRA_NO_CONNECTIVITY, false);
                log.info("network is " + (hasConnectivity ? "up" : "down"));
            } else if (storageOk || startRequested) {
                hasConnectivity = NetworkUtil.isConnected();
            } else if (!storageLow) {
                return;
            }
            check(generation);
        }

        @SuppressLint("Wakelock")
        private void check(int generation) throws BlockStoreException {
            BitherjSettings.AppMode mode = AppSharedPreference.getInstance().getAppMode();
            if (generation != peerGeneration || mContext == null || peerCanNotRun || mode == BitherjSettings.AppMode.COLD) {
                return;
            }
            final boolean hasEverything = hasConnectivity && hasStorage;
            NetworkUtil.NetworkType networkType = NetworkUtil.isConnectedType();
            boolean networkIsAvailadble = (!AppSharedPreference.getInstance().getSyncBlockOnlyWifi())
                    || (networkType == NetworkUtil.NetworkType.Wifi);

            if (networkIsAvailadble) {
                if (hasEverything) {
                    log.debug("acquiring wakelock");
                    callWekelock();
                    PeerManager manager = PeerManager.instance();
                    if (!manager.isRunning()) {
                        startPeer(generation);
                    } else if (!manager.isConnected()) {
                        manager.requestReconnectNow();
                    }
                } else {
                    PeerManager.instance().stop();
                }
            } else {
                PeerManager.instance().stop();
            }
        }
    }

    public void stopAndUnregister() {
        peerCanNotRun = true;
        if (connectivityReceivered) {
            unregisterReceiver(connectivityReceiver);
            connectivityReceivered = false;
        }
        stopPeers();
    }

    public void startAndRegister() {
        peerCanNotRun = false;
        int generation = peerGeneration;
        receiverConnectivity();
        // Serialize explicit registration with automatic startup and send checks.
        connectivityReceiver.connectivityChecks.execute(() -> startPeer(generation));
    }

    private void callWekelock() {
        if ((wakeLock != null) && // we have a WakeLock
                !wakeLock.isHeld()) { // but we don't hold it
            try {
                // WakeLock.acquireLocked(PowerManager.java:329) sdk16 nullpoint
                wakeLock.acquire();
            } catch (Exception e) {
                e.printStackTrace();
            }

        }

    }

    private boolean spvFinishedReceivered = false;

    private boolean canStartPeer(int generation) {
        return generation == peerGeneration && !peerCanNotRun && mContext != null
                && connectivityReceiver.hasStorage
                && AppSharedPreference.getInstance().getAppMode() != BitherjSettings.AppMode.COLD
                && NetworkUtil.isConnected()
                && (!AppSharedPreference.getInstance().getSyncBlockOnlyWifi()
                    || NetworkUtil.isConnectedType() == NetworkUtil.NetworkType.Wifi);
    }

    private void startPeer(int generation) {
        boolean attempted = false;
        try {
            if (!canStartPeer(generation) || UpgradeUtil.needUpgrade()) {
                return;
            }
            attempted = true;
            if (!AppSharedPreference.getInstance().getDownloadSpvFinish() || BlockChain.getInstance().getLastBlock() == null) {
                Block block = BlockUtil.dowloadSpvBlock();
                if (block == null) {
                    return;
                }
            }
            PeerManager peerManager = PeerManager.instance();
            String customPeerDnsOrIp = AppSharedPreference.getInstance().getNetworkCustomPeerDnsOrIp();
            if (!Utils.isEmpty(customPeerDnsOrIp)) {
                peerManager.setCustomPeer(customPeerDnsOrIp, AppSharedPreference.getInstance().getNetworkCustomPeerPort());
            }
            if (AppSharedPreference.getInstance().getBitherjDoneSyncFromSpv()) {
                validStartPeerManager(generation);
            } else {
                synchronized (peerLifecycle) {
                    // A stop or a Wi-Fi change can happen during the blocking download.
                    if (!canStartPeer(generation) || peerManager.isConnected()) return;
                    if (!spvFinishedReceivered) {
                        final IntentFilter intentFilter = new IntentFilter();
                        intentFilter.addAction(NotificationAndroidImpl.ACTION_SYNC_FROM_SPV_FINISHED);
                        spvFinishedReceiver = new SPVFinishedReceiver();
                        registerReceiver(spvFinishedReceiver, intentFilter);
                        spvFinishedReceivered = true;
                    }
                    peerManager.start();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            synchronized (peerLifecycle) {
                if (attempted && generation == peerGeneration) completedPeerStarts++;
            }
        }
    }

    private void validStartPeerManager(int generation) {
        if (!canStartPeer(generation)) return;
        if (!AddressManager.getInstance().addressIsSyncComplete()) {
            if (TransactionsUtil.isReloading) {
                return;
            }
            try {
                TransactionsUtil.getMyTxFromBither();
                validStartPeerManager(generation);
            } catch (Exception exception) {
                exception.printStackTrace();
                AbstractApp.notificationService.sendBroadcastAddressTxLoadError();
            }
        } else {
            startPeerManager(generation);
        }
    }

    private void startPeerManager(int generation) {
        if (AddressManager.getInstance().addressIsSyncComplete()
                && AppSharedPreference.getInstance().getBitherjDoneSyncFromSpv()
                && AppSharedPreference.getInstance().getDownloadSpvFinish()) {
            synchronized (peerLifecycle) {
                if (canStartPeer(generation) && !PeerManager.instance().isConnected()) {
                    PeerManager.instance().start();
                }
            }
        }

    }

    public void startMarkTimerTask() {
        if (AppSharedPreference.getInstance().getAppMode() != BitherjSettings.AppMode.COLD) {
            if (mBitherTimer == null) {
                mBitherTimer = new BitherTimer(mContext);
                mBitherTimer.startTimer();
            }
        }
    }


    public class SPVFinishedReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            LogUtil.d("block", "sendBroadcastSyncSPVFinished onReceive");
            int generation = peerGeneration;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    spvFinishedReceiveValidStartPeerManager(generation);
                }
            }).start();
        }
    }

    private void spvFinishedReceiveValidStartPeerManager(int generation) {
        try {
            if (!canStartPeer(generation)) return;
            if (!AddressManager.getInstance().addressIsSyncComplete()) {
                if (TransactionsUtil.isReloading) {
                    return;
                }
                TransactionsUtil.getMyTxFromBither();
                spvFinishedReceiveValidStartPeerManager(generation);
                return;
            }
            startPeerManager(generation);
            if (spvFinishedReceiver != null && spvFinishedReceivered) {
                unregisterReceiver(spvFinishedReceiver);
                spvFinishedReceivered = false;
            }
        } catch (Exception e) {
            e.printStackTrace();
            if (!AddressManager.getInstance().addressIsSyncComplete()) {
                AbstractApp.notificationService.sendBroadcastAddressTxLoadError();
            }
        }
    }

}
