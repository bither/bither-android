package net.bither.activity.hot;

import android.app.Application;
import android.content.Context;
import android.view.View;

import net.bither.BitherApplication;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class HDAccountMonitoredSendActivityTest {
    @Test public void missingAccountFinishesBeforeAccessingViews() {
        Context saved = BitherApplication.mContext;
        try {
            BitherApplication.mContext = new Application();
            MissingAccountActivity activity = new MissingAccountActivity();
            activity.onCreate(null);
            assertTrue(activity.finished);
        } finally {
            BitherApplication.mContext = saved;
        }
    }

    private static class MissingAccountActivity extends HDAccountMonitoredSendActivity {
        boolean finished;

        @Override protected void initAddress() { address = null; }
        @Override public void setContentView(int layout) { }
        @Override public void finish() { finished = true; }
        @Override public <T extends View> T findViewById(int id) {
            throw new AssertionError("The account is missing, so the send form was never initialized");
        }
    }
}
