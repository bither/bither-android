package net.bither;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import net.bither.bitherj.ISetting;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class AndroidImplAbstractAppTest {
    @Test public void onlyRollbackWaitsForDiskAndReportsCommitFailure() {
        List<String> writes = new ArrayList<>();
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class[]{SharedPreferences.class, SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "edit": return proxy;
                        case "getString":
                            assertEquals("verified_headers_v1", args[0]);
                            return "legacy";
                        case "putString":
                            assertEquals("verified_headers_v1", args[0]);
                            writes.add((String) args[1]);
                            return proxy;
                        case "apply": writes.add("apply"); return null;
                        case "commit": writes.add("commit"); return false;
                        default: throw new AssertionError(method);
                    }
                });
        Context previous = BitherApplication.mContext;
        try {
            BitherApplication.mContext = new ContextWrapper(null) {
                @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                    assertEquals("mainnet", name);
                    return prefs;
                }
            };
            ISetting settings = new AndroidImplAbstractApp().initSetting();
            assertEquals("legacy", settings.getMainnetResumeRecord());
            settings.setMainnetResumeRecord("normal");
            assertFalse(settings.commitMainnetResumeRecord("pending"));
            assertEquals(Arrays.asList("normal", "apply", "pending", "commit"), writes);
        } finally {
            BitherApplication.mContext = previous;
        }
    }
}
