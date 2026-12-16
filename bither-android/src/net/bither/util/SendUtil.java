package net.bither.util;

import android.app.Activity;

import net.bither.R;
import net.bither.bitherj.core.PeerManager;
import net.bither.service.BlockchainService;
import net.bither.ui.base.DropdownMessage;

public class SendUtil {

    static public boolean isCanSend(Activity activity, boolean isSyncComplete) {
        if (!NetworkUtil.isConnected()) {
            DropdownMessage.showDropdownMessage(activity, R.string.tip_network_error);
            return false;
        }
        if (!isSyncComplete) {
            DropdownMessage.showDropdownMessage(activity, activity.getString(R.string.no_sync_complete));
            return false;
        }
        PeerManager manager = PeerManager.instance();
        long targetHeight = manager.getVerifiedSyncHeight();
        if (targetHeight < 0) {
            BlockchainService.getInstance().ensurePeerConnection();
            DropdownMessage.showDropdownMessage(activity, manager.isRunning()
                    ? R.string.tip_no_peers_connected_scan : R.string.tip_no_peers_connected);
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
}
