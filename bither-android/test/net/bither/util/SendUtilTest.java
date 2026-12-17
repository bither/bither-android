package net.bither.util;

import net.bither.R;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SendUtilTest {
    @Test public void reconnectBeforeFeedbackSuppressesTheSearchMessage() {
        assertEquals(R.string.tip_no_peers_connected_scan, SendUtil.peerConnectionMessage(-1, false, true));
        assertEquals(0, SendUtil.peerConnectionMessage(100, true, true));
    }

    @Test public void connectedPeerAwaitingVerificationShowsSyncProgress() {
        assertEquals(R.string.no_sync_complete, SendUtil.peerConnectionMessage(-1, true, true));
    }

    @Test public void stoppedManagerStillReportsNoPeers() {
        assertEquals(R.string.tip_no_peers_connected, SendUtil.peerConnectionMessage(-1, false, false));
    }
}
