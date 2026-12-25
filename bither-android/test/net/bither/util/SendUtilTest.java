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
import static org.junit.Assert.assertNotNull;

public class SendUtilTest {
    @Test public void unstartedServiceShowsOnlyOneNoPeersMessagePerTap() {
        List<Integer> shown = new ArrayList<>();
        int initial = SendUtil.pendingPeerMessage(false, false);
        // Without a service context the connection check completes during the tap.
        assertFalse(SendUtil.requestPeerCheck(new BlockchainService(), () -> shown.add(initial)));
        assertEquals(Collections.singletonList(R.string.tip_no_peers_connected), shown);
    }

    @Test public void reconnectShowsUpdatedStatusOnlyOnNextTap() {
        List<Integer> shown = new ArrayList<>();
        class Reconnect extends BlockchainService {
            boolean connected;
            int checks;
            Runnable pending;
            @Override public void ensurePeerConnection(Runnable onChecked) {
                checks++;
                assertEquals(checks, shown.size()); // Feedback precedes each check.
                pending = onChecked;
            }
        }
        Reconnect service = new Reconnect();
        Runnable show = () -> shown.add(SendUtil.pendingPeerMessage(service.connected, false));
        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertNotNull(service.pending); // Required for sharing a pending send check.
        service.connected = true;
        service.pending.run();
        assertEquals(Collections.singletonList(R.string.tip_no_peers_connected), shown);

        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertEquals(2, service.checks);
        service.pending.run();
        assertEquals(Arrays.asList(R.string.tip_no_peers_connected, R.string.no_sync_complete), shown);
    }

    @Test public void repeatedTapsEachGiveImmediateFeedback() {
        List<Integer> shown = new ArrayList<>();
        BlockchainService service = new BlockchainService();
        int message = SendUtil.pendingPeerMessage(true, false);
        Runnable show = () -> shown.add(message);
        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertEquals(Collections.singletonList(message), shown);
        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertEquals(Arrays.asList(message, message), shown);
    }

    @Test public void storageChangeDuringCheckIsReportedOnlyOnNextTap() {
        class StorageCheck extends BlockchainService {
            boolean low;
            @Override public boolean isStorageLow() { return low; }
            @Override public void ensurePeerConnection(Runnable onChecked) {
                low = true;
                onChecked.run();
            }
        }
        StorageCheck service = new StorageCheck();
        List<Integer> shown = new ArrayList<>();
        Runnable show = () -> shown.add(SendUtil.pendingPeerMessage(false, service.isStorageLow()));
        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertEquals(Collections.singletonList(R.string.tip_no_peers_connected), shown);
        assertFalse(SendUtil.requestPeerCheck(service, show));
        assertEquals(Arrays.asList(R.string.tip_no_peers_connected, R.string.tip_storage_low), shown);
    }

    @Test public void connectedPeerAwaitingVerificationShowsSyncProgress() {
        assertEquals(R.string.no_sync_complete, SendUtil.pendingPeerMessage(true, false));
        assertEquals(R.string.no_sync_complete, SendUtil.pendingPeerMessage(true, true));
    }
}
