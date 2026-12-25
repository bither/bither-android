package net.bither.util;

import android.app.Activity;

import net.bither.R;
import net.bither.bitherj.core.Address;
import net.bither.bitherj.core.PeerManager;
import net.bither.service.BlockchainService;
import net.bither.ui.base.DropdownMessage;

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
            BlockchainService service = BlockchainService.getInstance();
            int message = pendingPeerMessage(manager.isConnected(), service.isStorageLow());
            return requestPeerCheck(service, () -> DropdownMessage.showDropdownMessage(activity, message));
        }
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

    static int pendingPeerMessage(boolean connected, boolean storageLow) {
        if (connected) return R.string.no_sync_complete;
        return storageLow ? R.string.tip_storage_low : R.string.tip_no_peers_connected;
    }

    static boolean requestPeerCheck(BlockchainService service, Runnable showMessage) {
        showMessage.run();
        // A non-null callback lets repeated taps share startup. Recheck only on the next tap.
        service.ensurePeerConnection(() -> {});
        return false;
    }
}
