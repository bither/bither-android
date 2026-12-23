package net.bither;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import net.bither.util.BroadcastUtil;

import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.*;

public class ChooseModeActivityTest {
    private final Screen screen = new Screen();
    private final TestView warm = new TestView();
    private final TestView waiting = new TestView();
    private final TestView error = new TestView();
    private final TestView cold = new TestView();
    private View.OnClickListener retry;

    @Before public void setUp() throws Exception {
        error.setVisibility(View.GONE);
        field("vWarm").set(screen, warm);
        field("llWarmExtraWaiting").set(screen, waiting);
        field("llWarmExtraError").set(screen, error);
        field("btnChangeToCold").set(screen, cold);
        field("canChangeToCold").setBoolean(screen, true);
        retry = (View.OnClickListener) field("warmRetryClick").get(screen);
    }

    @Test public void missingPeerResultOffersRetryAndStillAcceptsLateSuccess() {
        screen.beginWarmWait(true);
        assertEquals(60_000L, warm.delay);
        warm.fire();
        assertEquals(View.VISIBLE, error.visibility);
        assertEquals(View.GONE, waiting.visibility);
        assertEquals(View.GONE, cold.visibility);
        assertEquals(1, screen.downloads);
        assertNotNull(screen.receiver);
        screen.ready = true;
        screen.complete(true);
        assertReady();
        retry.onClick(null);
        assertEquals(1, screen.downloads);
    }

    @Test public void successCancelsTimeoutAndCleanupCancelsPendingNavigation() {
        screen.beginWarmWait(true);
        Runnable timeout = warm.pending;
        screen.ready = true;
        screen.complete(true);
        screen.ready = false;
        timeout.run();
        assertReady();
        screen.stopWarmWait();
        assertNull(warm.pending);
    }

    @Test public void missedSuccessBroadcastUsesSavedCompletionAtTimeout() {
        screen.beginWarmWait(true);
        screen.ready = true;
        warm.fire();
        assertReady();
    }

    @Test public void failureDoesNotWaitForTimeoutAndRetryIgnoresStaleCallbacks() {
        screen.beginWarmWait(true);
        Runnable stale = warm.pending;
        screen.complete(false);
        assertNull(warm.pending);
        assertNull(screen.receiver);
        assertEquals(View.VISIBLE, error.visibility);
        assertEquals(View.VISIBLE, cold.visibility);
        retry.onClick(null);
        assertEquals(2, screen.downloads);
        assertEquals(60_000L, warm.delay);
        stale.run();
        assertEquals(View.GONE, error.visibility);
        warm.fire();
        assertEquals(View.VISIBLE, error.visibility);
    }

    @Test public void retryAfterTimeoutReusesReceiverAndRestartsTimerOnlyOnce() {
        screen.beginWarmWait(true);
        warm.fire();
        retry.onClick(null);
        retry.onClick(null);
        assertEquals(2, screen.downloads);
        assertEquals(0, screen.peerChecks);
        assertEquals(60_000L, warm.delay);
        assertEquals(View.VISIBLE, waiting.visibility);
        warm.fire();
        assertEquals(View.VISIBLE, error.visibility);
        screen.complete(false);
        assertEquals(View.VISIBLE, cold.visibility);
    }

    @Test public void timeoutRetryPreservesVerificationByARunningPeer() {
        screen.beginWarmWait(true);
        screen.peerRunning = true;
        warm.fire();
        BroadcastReceiver original = screen.receiver;
        retry.onClick(null);
        retry.onClick(null);
        assertSame(original, screen.receiver);
        assertEquals(1, screen.downloads);
        assertEquals(1, screen.peerChecks);
        assertEquals(60_000L, warm.delay);
        assertEquals(View.VISIBLE, waiting.visibility);
        screen.ready = true;
        screen.complete(true);
        assertReady();
    }

    @Test public void timeoutRetryUsesCompletionSavedBeforeTheBroadcast() {
        screen.beginWarmWait(true);
        screen.peerRunning = true;
        warm.fire();
        screen.ready = true;
        retry.onClick(null);
        assertEquals(1, screen.downloads);
        assertEquals(0, screen.peerChecks);
        assertReady();
    }

    @Test public void explicitFailureStillRetriesDownloadWithARunningPeer() {
        screen.beginWarmWait(true);
        screen.peerRunning = true;
        screen.complete(false);
        retry.onClick(null);
        assertEquals(2, screen.downloads);
        assertEquals(0, screen.peerChecks);
        assertNotNull(screen.receiver);
        assertEquals(60_000L, warm.delay);
    }

    @Test public void leavingWaitScreenDiscardsQueuedTimeoutAndBroadcast() {
        screen.beginWarmWait(true);
        Runnable timeout = warm.pending;
        BroadcastReceiver receiver = screen.receiver;
        screen.stopWarmWait();
        assertNull(screen.receiver);
        assertNull(warm.pending);
        timeout.run();
        receiver.onReceive(screen, new Intent());
        assertEquals(View.GONE, error.visibility);
        assertNull(warm.pending);
    }

    @Test public void failureAfterTimeoutKeepsModeLockedForAnExistingWallet() throws Exception {
        field("canChangeToCold").setBoolean(screen, false);
        screen.beginWarmWait(true);
        warm.fire();
        screen.complete(false);
        assertEquals(View.VISIBLE, error.visibility);
        assertEquals(View.GONE, cold.visibility);
    }

    @Test public void emptyChainDoesNotUseOldCompletionFlagOrStartPeerTimeout() {
        screen.ready = true;
        screen.beginWarmWait(false);
        assertEquals(1, screen.downloads);
        assertNull(warm.pending);
        screen.ready = false;
        screen.complete(true);
        assertEquals(View.VISIBLE, error.visibility);
        retry.onClick(null);
        assertNull(warm.pending);
        screen.ready = true;
        screen.complete(true);
        assertReady();
    }

    @Test public void timeoutDoesNotMisreportANetworkFailure() {
        assertEquals(R.string.choose_mode_warm_timeout, ChooseModeActivity.warmRetryMessage(true, false));
        assertEquals(R.string.network_or_connection_error, ChooseModeActivity.warmRetryMessage(false, false));
        assertEquals(R.string.tip_storage_low, ChooseModeActivity.warmRetryMessage(true, true));
        assertEquals(R.string.tip_storage_low, ChooseModeActivity.warmRetryMessage(false, true));
    }

    private void assertReady() {
        assertNull(screen.receiver);
        assertEquals(View.GONE, error.visibility);
        assertEquals(View.VISIBLE, waiting.visibility);
        assertNotNull(warm.pending);
        assertEquals(200L, warm.delay);
    }

    private static Field field(String name) throws Exception {
        Field field = ChooseModeActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static class Screen extends ChooseModeActivity {
        BroadcastReceiver receiver;
        int downloads;
        int peerChecks;
        boolean peerRunning;
        boolean ready;

        @Override boolean isSpvReady() { return ready; }
        @Override boolean isPeerRunning() { return peerRunning; }
        @Override void recheckPeerConnection() { peerChecks++; }
        @Override void dowloadSpvBlock() { downloads++; }
        @Override public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
            assertNull(this.receiver);
            this.receiver = receiver;
            return null;
        }
        @Override public void unregisterReceiver(BroadcastReceiver receiver) {
            assertSame(this.receiver, receiver);
            this.receiver = null;
        }
        @SuppressWarnings("unchecked")
        @Override public <T extends View> T findViewById(int id) {
            assertEquals(R.id.tv_warm_extra_error, id);
            return (T) new TextView(this);
        }

        void complete(boolean success) {
            receiver.onReceive(this, new Intent() {
                @Override public boolean getBooleanExtra(String key, boolean defaultValue) {
                    assertEquals(BroadcastUtil.ACTION_DOWLOAD_SPV_BLOCK_STATE, key);
                    return success;
                }
            });
        }
    }

    // Drive the real timeout and retry callbacks without sleeping or starting peers.
    private class TestView extends Button {
        int visibility = VISIBLE;
        Runnable pending;
        long delay;

        TestView() { super(screen); }
        @Override public void setVisibility(int value) { visibility = value; }
        @Override public int getVisibility() { return visibility; }
        @Override public boolean postDelayed(Runnable callback, long delay) {
            assertNull(pending);
            pending = callback;
            this.delay = delay;
            return true;
        }
        @Override public boolean removeCallbacks(Runnable callback) {
            if (pending == callback) pending = null;
            return true;
        }
        void fire() {
            Runnable callback = pending;
            pending = null;
            callback.run();
        }
    }
}
