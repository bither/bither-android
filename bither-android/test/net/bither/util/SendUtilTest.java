package net.bither.util;

import net.bither.R;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SendUtilTest {
    @Test public void reconnectBeforeFeedbackSuppressesTheSearchMessage() {
        assertEquals(R.string.tip_no_peers_connected_scan, SendUtil.peerConnectionMessage(-1, false, true, false));
        assertEquals(0, SendUtil.peerConnectionMessage(100, true, true, false));
    }

    @Test public void connectedPeerAwaitingVerificationShowsSyncProgress() {
        assertEquals(R.string.no_sync_complete, SendUtil.peerConnectionMessage(-1, true, true, false));
    }

    @Test public void stoppedManagerStillReportsNoPeers() {
        assertEquals(R.string.tip_no_peers_connected, SendUtil.peerConnectionMessage(-1, false, false, false));
    }

    @Test public void lowStorageExplainsWhyDisconnectedPeersCannotStart() {
        assertEquals(R.string.tip_storage_low, SendUtil.peerConnectionMessage(-1, false, false, true));
        assertEquals(R.string.tip_storage_low, SendUtil.peerConnectionMessage(-1, false, true, true));
        assertEquals(0, SendUtil.peerConnectionMessage(100, true, true, true));
    }
}
