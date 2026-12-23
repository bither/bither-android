package net.bither.util;

import net.bither.R;
import net.bither.service.BlockchainService;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SendUtilTest {
    @Test public void unstartedServiceShowsOnlyOneNoPeersMessagePerTap() {
        List<Integer> shown = new ArrayList<>();
        int initial = SendUtil.pendingPeerMessage(false, false);
        // Without a service context the connection check completes during the tap.
        assertFalse(SendUtil.requestPeerCheck(new BlockchainService(), () -> shown.add(initial), () -> {
            int result = SendUtil.peerConnectionMessage(-1, false, false);
            if (SendUtil.shouldShowMessage(initial, result)) shown.add(result);
        }));
        assertEquals(Collections.singletonList(R.string.tip_no_peers_connected), shown);
    }

    @Test public void reconnectDuringCheckStillGivesImmediateFeedback() {
        List<Integer> shown = new ArrayList<>();
        int message = SendUtil.pendingPeerMessage(false, false);
        assertEquals(R.string.tip_no_peers_connected, message);
        class Reconnect extends BlockchainService {
            Runnable pending;
            @Override public void ensurePeerConnection(Runnable onChecked) {
                assertEquals(Collections.singletonList(message), shown);
                pending = onChecked;
            }
        }
        Reconnect service = new Reconnect();
        assertFalse(SendUtil.requestPeerCheck(service, () -> shown.add(message), () -> {
            int result = SendUtil.peerConnectionMessage(100, true, false);
            assertEquals(0, result);
            assertFalse(SendUtil.shouldShowMessage(message, result));
        }));
        service.pending.run();
        assertEquals(Collections.singletonList(message), shown);
    }

    @Test public void repeatedTapsEachGiveImmediateFeedback() {
        List<Integer> shown = new ArrayList<>();
        BlockchainService service = new BlockchainService();
        int message = SendUtil.pendingPeerMessage(true, false);
        Runnable show = () -> shown.add(message);
        Runnable recheck = () -> {
            int result = SendUtil.peerConnectionMessage(-1, true, false);
            if (SendUtil.shouldShowMessage(message, result)) shown.add(result);
        };
        assertFalse(SendUtil.requestPeerCheck(service, show, recheck));
        assertEquals(Collections.singletonList(message), shown);
        assertFalse(SendUtil.requestPeerCheck(service, show, recheck));
        assertEquals(Arrays.asList(message, message), shown);
    }

    @Test public void recheckUsesRefreshedStorageState() {
        int noPeers = SendUtil.pendingPeerMessage(false, false);
        int low = SendUtil.pendingPeerMessage(false, true);
        assertEquals(R.string.tip_storage_low, low);
        assertFalse(SendUtil.shouldShowMessage(low, SendUtil.peerConnectionMessage(-1, false, true)));
        assertFalse(SendUtil.shouldShowMessage(noPeers, SendUtil.peerConnectionMessage(-1, false, false)));
        assertTrue(SendUtil.shouldShowMessage(noPeers, SendUtil.peerConnectionMessage(-1, false, true)));
        assertTrue(SendUtil.shouldShowMessage(low, SendUtil.peerConnectionMessage(-1, false, false)));
    }

    @Test public void connectedPeerAwaitingVerificationShowsSyncProgress() {
        assertEquals(R.string.no_sync_complete, SendUtil.pendingPeerMessage(true, false));
        assertEquals(R.string.no_sync_complete, SendUtil.peerConnectionMessage(-1, true, false));
        assertFalse(SendUtil.shouldShowMessage(R.string.no_sync_complete, R.string.no_sync_complete));
        assertTrue(SendUtil.shouldShowMessage(0, R.string.no_sync_complete));
    }

    @Test public void disconnectAfterReadingVerifiedHeightStillReportsNoPeers() {
        assertEquals(R.string.tip_no_peers_connected, SendUtil.peerConnectionMessage(100, false, false));
    }

    @Test public void lowStorageExplainsWhyDisconnectedPeersCannotStart() {
        assertEquals(R.string.tip_storage_low, SendUtil.peerConnectionMessage(-1, false, true));
        assertEquals(0, SendUtil.peerConnectionMessage(100, true, true));
    }
}
