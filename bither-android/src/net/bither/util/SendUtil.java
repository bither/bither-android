package net.bither.util;

import android.app.Activity;
import android.os.Build;

import net.bither.R;
import net.bither.bitherj.core.Address;
import net.bither.bitherj.core.PeerManager;
import net.bither.service.BlockchainService;
import net.bither.ui.base.DropdownMessage;

import java.lang.ref.WeakReference;

public class SendUtil {

    static public boolean isCanSend(Activity activity, Address address) {
        if (!NetworkUtil.isConnected()) {
            DropdownMessage.showDropdownMessage(activity, R.string.tip_network_error);
            return false;
        }
        PeerManager manager = PeerManager.instance();
        long targetHeight = manager.getVerifiedSyncHeight();
        // An unsynced address may need this reconnect before it can finish syncing.
        if (targetHeight < 0) {
            WeakReference<Activity> screen = new WeakReference<>(activity);
            BlockchainService service = BlockchainService.getInstance();
            int initialMessage = pendingPeerMessage(manager.isConnected(), service.isStorageLow());
            Runnable onChecked = () -> ThreadUtil.runOnMainThread(() -> {
                Activity current = screen.get();
                if (current == null || current.isFinishing() ||
                        (Build.VERSION.SDK_INT >= 17 && current.isDestroyed())) return;
                // A peer can finish connecting while this callback waits on the main thread.
                long height = manager.getVerifiedSyncHeight();
                int message = peerConnectionMessage(height, manager.isConnected(), service.isStorageLow());
                if (message == 0) checkSync(current, address, manager, height, initialMessage);
                else if (shouldShowMessage(initialMessage, message)) DropdownMessage.showDropdownMessage(current, message);
            });
            return requestPeerCheck(service, () -> DropdownMessage.showDropdownMessage(activity, initialMessage),
                    onChecked);
        }
        return checkSync(activity, address, manager, targetHeight, 0);
    }

    private static boolean checkSync(Activity activity, Address address, PeerManager manager, long targetHeight,
                                     int initialMessage) {
        boolean showSyncWarning = shouldShowMessage(initialMessage, R.string.no_sync_complete);
        if (!address.isSyncComplete()) {
            if (showSyncWarning) DropdownMessage.showDropdownMessage(activity, R.string.no_sync_complete);
            return false;
        }
        long remaining = targetHeight - manager.getLastBlockHeight();
        if (remaining > 0) {
            DropdownMessage.showDropdownMessage(activity, activity.getString(R.string.tip_sync_block_height, remaining));
            return false;
        }
        if (manager.isWaitingForBlocks()) {
            if (showSyncWarning) DropdownMessage.showDropdownMessage(activity, R.string.no_sync_complete);
            return false;
        }
        return true;
    }

    static int pendingPeerMessage(boolean connected, boolean storageLow) {
        if (connected) return R.string.no_sync_complete;
        return storageLow ? R.string.tip_storage_low : R.string.tip_no_peers_connected;
    }

    static boolean requestPeerCheck(BlockchainService service, Runnable showInitialMessage, Runnable onChecked) {
        // Startup can occupy the connection queue. Acknowledge the tap before queuing it.
        showInitialMessage.run();
        service.ensurePeerConnection(onChecked);
        return false;
    }

    static boolean shouldShowMessage(int initialMessage, int message) {
        return message != 0 && message != initialMessage;
    }

    static int peerConnectionMessage(long verifiedHeight, boolean connected, boolean storageLow) {
        if (connected && verifiedHeight >= 0) return 0;
        return pendingPeerMessage(connected, storageLow);
    }
}
