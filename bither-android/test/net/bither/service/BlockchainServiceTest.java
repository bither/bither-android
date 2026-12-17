package net.bither.service;

import android.content.BroadcastReceiver;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BlockchainServiceTest {
    @Test public void registrationRefreshesStorageAfterAMissedBroadcast() throws Exception {
        BlockchainService service = new BlockchainService();
        BroadcastReceiver receiver = (BroadcastReceiver) field(service, "connectivityReceiver").get(service);
        ExecutorService queue = (ExecutorService) field(receiver, "connectivityChecks").get(receiver);
        Field hasStorage = field(receiver, "hasStorage");
        StorageContext context = new StorageContext();
        field(service, "mContext").set(service, context);
        Method register = BlockchainService.class.getDeclaredMethod("receiverConnectivity");
        register.setAccessible(true);
        try {
            restartBeforeDelivery(service, receiver, queue, Intent.ACTION_DEVICE_STORAGE_LOW);
            assertFalse(hasStorage.getBoolean(receiver));
            // Storage recovered while unregistered. Android does not replay STORAGE_OK.
            register.invoke(service);
            queue.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertTrue(hasStorage.getBoolean(receiver));

            context.low = true;
            register.invoke(service);
            queue.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertFalse(hasStorage.getBoolean(receiver));

            context.low = false;
            context.denyQuery = true;
            register.invoke(service);
            queue.submit(() -> {}).get(5, TimeUnit.SECONDS);
            assertFalse("A failed query must preserve the low-storage warning", hasStorage.getBoolean(receiver));
        } finally {
            queue.shutdownNow();
        }
    }

    private static class StorageContext extends ContextWrapper {
        boolean low;
        boolean denyQuery;

        StorageContext() { super(null); }

        @Override public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
            if (receiver != null) return null;
            if (denyQuery) throw new SecurityException("Storage broadcast unavailable");
            return low ? new Intent(Intent.ACTION_DEVICE_STORAGE_LOW) : null;
        }
    }

    @Test public void queuedStorageBroadcastsSurvivePeerRestarts() throws Exception {
        BlockchainService service = new BlockchainService();
        BroadcastReceiver receiver = (BroadcastReceiver) field(service, "connectivityReceiver").get(service);
        ExecutorService queue = (ExecutorService) field(receiver, "connectivityChecks").get(receiver);
        Field hasStorage = field(receiver, "hasStorage");
        try {
            restartBeforeDelivery(service, receiver, queue, Intent.ACTION_DEVICE_STORAGE_LOW);
            assertFalse(hasStorage.getBoolean(receiver));
            restartBeforeDelivery(service, receiver, queue, Intent.ACTION_DEVICE_STORAGE_OK);
            assertTrue(hasStorage.getBoolean(receiver));
        } finally {
            queue.shutdownNow();
        }
    }

    private void restartBeforeDelivery(BlockchainService service, BroadcastReceiver receiver,
                                       ExecutorService queue, String action) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        queue.submit(() -> release.await(5, TimeUnit.SECONDS));
        try {
            receiver.onReceive(null, new Intent() {
                @Override public String getAction() { return action; }
            });
            // Invalidate queued peer work as stopPeers() would, without opening any sockets.
            Field generation = field(service, "peerGeneration");
            generation.setInt(service, generation.getInt(service) + 1);
        } finally {
            release.countDown();
        }
        queue.submit(() -> {}).get(5, TimeUnit.SECONDS);
    }

    private Field field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
