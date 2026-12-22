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
            service.ensurePeerConnection(() -> ThreadUtil.runOnMainThread(() -> {
                Activity current = screen.get();
                if (current == null || current.isFinishing() ||
                        (Build.VERSION.SDK_INT >= 17 && current.isDestroyed())) return;
                // A peer can finish connecting while this callback waits on the main thread.
                long height = manager.getVerifiedSyncHeight();
                int message = peerConnectionMessage(height, manager.isConnected(), manager.isRunning(),
                        service.isStorageLow());
                if (message != 0) DropdownMessage.showDropdownMessage(current, message);
                else checkSync(current, address, manager, height);
            }));
            return false;
        }
        return checkSync(activity, address, manager, targetHeight);
    }

    private static boolean checkSync(Activity activity, Address address, PeerManager manager, long targetHeight) {
        if (!address.isSyncComplete()) {
            DropdownMessage.showDropdownMessage(activity, R.string.no_sync_complete);
            return false;
        }
        long remaining = targetHeight - manager.getLastBlockHeight();
        if (remaining > 0) {
            DropdownMessage.showDropdownMessage(activity, activity.getString(R.string.tip_sync_block_height, remaining));
            return false;
        }
        if (manager.isWaitingForBlocks()) {
            DropdownMessage.showDropdownMessage(activity, R.string.no_sync_complete);
            return false;
        }
        return true;
    }

    static int peerConnectionMessage(long verifiedHeight, boolean connected, boolean running, boolean storageLow) {
        if (connected) return verifiedHeight < 0 ? R.string.no_sync_complete : 0;
        if (storageLow) return R.string.tip_storage_low;
        return running ? R.string.tip_no_peers_connected_scan : R.string.tip_no_peers_connected;
    }
}
